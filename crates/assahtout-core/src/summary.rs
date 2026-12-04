//! AI video summaries through the Google Gemini REST API.
//!
//! One entry point, [summarize_video], shared by the desktop app and the Android
//! TV JNI bridge. Results are cached in SQLite per (video, language), so opening
//! the same summary again costs no API quota.

use crate::api::{http, innertube, streams};
use crate::store;
use crate::transcript;
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};
use std::time::Duration;

/// Every language the summary can be written in.
pub const LANGUAGES: [&str; 4] = ["Darija", "Arabic", "English", "French"];

const API_ROOT: &str = "https://generativelanguage.googleapis.com/v1beta/models";
const MODELS: [&str; 4] = [
    "gemini-3.5-flash-lite",
    "gemini-3.8-flash",
    "gemini-3.5-flash",
    "gemini-2.5-flash-lite",
];
/// Gemini answers well inside 25s; anything slower is treated as a network fault.
const REQUEST_TIMEOUT: Duration = Duration::from_secs(25);
/// Long videos get their opening, middle and conclusion kept, up to this budget.
const MAX_INPUT_CHARS: usize = 18_000;

/// Maps a stored setting onto one of [LANGUAGES], falling back to Darija.
pub fn normalize_language(raw: &str) -> &'static str {
    let lowered = raw.trim().to_ascii_lowercase();
    match lowered.as_str() {
        "darija" | "moroccan" | "ma" => "Darija",
        "arabic" | "ar" | "msa" => "Arabic",
        "english" | "en" => "English",
        "french" | "fr" => "French",
        _ => "Darija",
    }
}

/// True when the summary is written in Arabic script (right-to-left).
pub fn is_rtl_language(language: &str) -> bool {
    matches!(normalize_language(language), "Darija" | "Arabic")
}

fn language_instruction(language: &str) -> &'static str {
    match normalize_language(language) {
        "Arabic" => "Write in clear Modern Standard Arabic. Keep product or technical names in Latin script.",
        "English" => "Write in plain, natural English.",
        "French" => "Write in natural French.",
        _ => "Write in clear, natural Moroccan Darija using Arabic script (الدارجة المغربية), the way Moroccans explain a video to a friend. Keep technical names in Latin script and never switch to Modern Standard Arabic or French.",
    }
}

fn fmt_ts(ms: u64) -> String {
    let total = ms / 1000;
    let (h, m, s) = (total / 3600, (total % 3600) / 60, total % 60);
    if h > 0 {
        format!("{h}:{m:02}:{s:02}")
    } else {
        format!("{m}:{s:02}")
    }
}

/// Keeps the opening, a slice of the middle and the closing part of a long text.
///
/// A one- to two-hour transcript is mostly filler; the conclusion is where the
/// answer usually lives, so the tail gets the largest share of the budget.
pub fn smart_truncate(text: &str, max_chars: usize) -> String {
    let trimmed = text.trim();
    if trimmed.chars().count() <= max_chars {
        return trimmed.to_string();
    }
    const MARKER: &str = "\n…\n";
    let budget = max_chars.saturating_sub(MARKER.len() * 2);
    let head_len = budget * 40 / 100;
    let mid_len = budget * 25 / 100;
    let tail_len = budget.saturating_sub(head_len + mid_len);

    let chars: Vec<char> = trimmed.chars().collect();
    let head: String = chars.iter().take(head_len).collect();
    let tail_start = chars.len().saturating_sub(tail_len);
    let mid_center = chars.len() / 2;
    let mid_start = mid_center.saturating_sub(mid_len / 2).max(head_len);
    let mid_end = (mid_start + mid_len).min(tail_start);
    let middle: String = if mid_start < mid_end {
        chars[mid_start..mid_end].iter().collect()
    } else {
        String::new()
    };
    let tail: String = chars[tail_start..].iter().collect();

    let mut out = String::with_capacity(max_chars + MARKER.len() * 2);
    out.push_str(head.trim_end());
    if !middle.is_empty() {
        out.push_str(MARKER);
        out.push_str(middle.trim());
    }
    out.push_str(MARKER);
    out.push_str(tail.trim_start());
    out
}

/// Instructions sent to Gemini; the material is appended by [build_prompt].
fn prompt_for(title: &str, language: &str, material: &str) -> String {
    format!(
        "You are summarising a YouTube video for someone deciding whether to watch it.\n\
         Video title: {title}\n\n\
         Source material (transcript excerpt and/or description, may be truncated):\n{material}\n\n\
         Answer with exactly this shape and nothing else — no preamble, no headings, no markdown symbols:\n\
         Verdict: one short sentence saying whether it is worth watching and whether the title is clickbait.\n\
         - 4 to 5 concise, high-signal bullet points. When the source contains timestamps, start the relevant bullets with them (m:ss).\n\n\
         {}",
        language_instruction(language)
    )
}

/// Pulls the model's answer text out of a Gemini response body.
fn response_text(body: &Value) -> Option<String> {
    let parts = body.pointer("/candidates/0/content/parts")?.as_array()?;
    let mut out = String::new();
    for part in parts {
        if let Some(text) = part.get("text").and_then(Value::as_str) {
            out.push_str(text);
        }
    }
    let trimmed = out.trim().to_string();
    (!trimmed.is_empty()).then_some(trimmed)
}

/// Short human-readable reason from a Gemini error body.
fn api_error(status: u16, body: &Value) -> String {
    let detail = body
        .pointer("/error/message")
        .and_then(Value::as_str)
        .unwrap_or("")
        .trim()
        .to_string();
    match status {
        401 | 403 => "Gemini rejected the API key. Check the key in Settings (or the Companion page) and make sure the Generative Language API is enabled for it.".to_string(),
        429 => "Gemini rate limit or daily quota reached. Wait a minute, or add a fresh key from another Google project.".to_string(),
        400 if detail.to_ascii_lowercase().contains("api key") => {
            "Gemini says the API key is invalid. Paste a valid key from aistudio.google.com/apikey.".to_string()
        }
        _ if detail.is_empty() => format!("Gemini returned HTTP {status}."),
        _ => format!("Gemini returned HTTP {status}: {detail}"),
    }
}

fn post_model_body(model: &str, key: &str, body: &Value) -> Result<(u16, Value), String> {
    let url = format!("{API_ROOT}/{model}:generateContent");
    http::post_json_timeout(&url, body, &[("x-goog-api-key", key)], REQUEST_TIMEOUT)
        .map_err(|e| format!("Could not reach Google Gemini: {e:#}. Check the connection or the proxy setting."))
}

/// Picks a text-generation model ID from `GET /v1beta/models`, preferring `flash`
/// and excluding embedding/image/video-generation models.
fn select_discovered_model(body: &Value) -> Option<String> {
    let models = body.get("models")?.as_array()?;
    let mut fallback: Option<String> = None;
    for entry in models {
        let supports_generate = entry
            .get("supportedGenerationMethods")
            .and_then(Value::as_array)
            .is_some_and(|methods| {
                methods.iter().any(|m| m.as_str() == Some("generateContent"))
            });
        if !supports_generate {
            continue;
        }
        let Some(raw_name) = entry.get("name").and_then(Value::as_str) else {
            continue;
        };
        let id = raw_name.strip_prefix("models/").unwrap_or(raw_name).trim();
        if id.is_empty() {
            continue;
        }
        let lower = id.to_ascii_lowercase();
        if lower.contains("embedding") || lower.contains("imagen") || lower.contains("veo") {
            continue;
        }
        if lower.contains("flash") {
            return Some(id.to_string());
        }
        if fallback.is_none() {
            fallback = Some(id.to_string());
        }
    }
    fallback
}

/// Queries Gemini `/v1beta/models` for an available text-generation model.
fn discover_model(key: &str) -> Result<Option<String>, String> {
    let list_url = url::Url::parse_with_params(API_ROOT, &[("key", key)])
        .map_err(|e| format!("Invalid Gemini models URL: {e}"))?;
    let (status, body) =
        http::get_json_timeout(list_url.as_str(), &[("Accept", "application/json")], REQUEST_TIMEOUT)
            .map_err(|e| {
                format!(
                    "Could not reach Google Gemini: {e:#}. Check the connection or the proxy setting."
                )
            })?;
    if !(200..300).contains(&status) {
        return Err(api_error(status, &body));
    }
    Ok(select_discovered_model(&body))
}

/// Tries each configured Gemini model in order, falling back on HTTP 404/503,
/// and discovers a live model via `/v1beta/models` if all candidates return 404.
fn call_gemini_body(key: &str, payload: &Value) -> Result<(u16, Value), String> {
    let mut last: Option<(u16, Value)> = None;
    for model in MODELS {
        let (status, body) = post_model_body(model, key, payload)?;
        let try_next = status == 404 || status == 503;
        last = Some((status, body));
        if !try_next {
            break;
        }
    }
    if matches!(&last, Some((404, _))) {
        if let Some(discovered) = discover_model(key)? {
            if !MODELS.contains(&discovered.as_str()) {
                return post_model_body(&discovered, key, payload);
            }
        }
    }
    last.ok_or_else(|| "No Gemini models are configured.".to_string())
}

fn call_gemini(key: &str, prompt: &str) -> Result<(u16, Value), String> {
    let payload = json!({
        "contents": [{ "role": "user", "parts": [{ "text": prompt }] }],
        "generationConfig": { "temperature": 0.4, "maxOutputTokens": 900 }
    });
    call_gemini_body(key, &payload)
}

/// Runs summarisation with the cache consulted first unless forced.
fn resolve_cached(
    cached: Option<String>,
    force_refresh: bool,
    fetch: impl FnOnce() -> Result<String, String>,
) -> Result<String, String> {
    match cached {
        Some(summary) if !force_refresh && !summary.trim().is_empty() => Ok(summary),
        _ => fetch(),
    }
}

/// Gathers transcript timestamps, description and chapter list as model input.
fn gather_material(video_id: &str, title: &str, preferred_lang: &str) -> String {
    let info = streams::get_streams(video_id).ok();
    let mut out = String::new();

    if let Some(info) = info.as_ref() {
        if let Ok(index) = transcript::fetch_transcript(&info.captions, preferred_lang) {
            for segment in index.segments.iter().take(4_000) {
                if segment.text.trim().is_empty() {
                    continue;
                }
                out.push('[');
                out.push_str(&fmt_ts(segment.start_ms));
                out.push_str("] ");
                out.push_str(segment.text.trim());
                out.push('\n');
            }
        }
    }

    if out.trim().is_empty() {
        // No captions: fall back to what the page itself tells us.
        out.push_str("(no transcript available; use the title, chapters and description below)\n");
    }

    let description = info.as_ref().map(|i| i.description.clone()).unwrap_or_default();
    if !description.trim().is_empty() {
        let chapters = innertube::chapters_from_description(&description);
        if !chapters.is_empty() {
            out.push_str("\nChapters:\n");
            for chapter in chapters {
                out.push_str(&fmt_ts((chapter.start * 1000.0) as u64));
                out.push_str(" - ");
                out.push_str(&chapter.title);
                out.push('\n');
            }
        }
        out.push_str("\nDescription:\n");
        out.push_str(description.trim());
        out.push('\n');
    }

    if out.trim().is_empty() {
        out.push_str("(only the title is available)\n");
    }
    out.push_str("\nVideo title: ");
    out.push_str(title);
    out
}

/// Returns a cached-or-fresh AI summary in the configured summary language.
///
/// Errors are already user-facing sentences: missing key, rejected key, quota,
/// or network failure.
pub fn summarize_video(video_id: &str, title: &str, force_refresh: bool) -> Result<String, String> {
    let id = video_id.trim();
    if id.is_empty() {
        return Err("No video is open, so there is nothing to summarise.".to_string());
    }
    let settings = store::settings_snapshot();
    let language = normalize_language(&settings.summary_language);
    let cached = store::summary_cache_get(id, language);

    let key = settings.gemini_api_key.trim().to_string();
    if key.is_empty() && !(cached.is_some() && !force_refresh) {
        return Err("No Gemini API key yet. Open Settings → AI Summary, or scan the Companion QR code and paste the key from your phone.".to_string());
    }

    let outcome = resolve_cached(cached, force_refresh, || {
        let video_title = if title.trim().is_empty() { "Untitled video" } else { title.trim() };
        let preferred = if settings.language.trim().is_empty() { "en" } else { settings.language.as_str() };
        let material = gather_material(id, video_title, preferred);
        let prompt = prompt_for(video_title, language, &smart_truncate(&material, MAX_INPUT_CHARS));

        let (status, body) = call_gemini(&key, &prompt)?;
        if !(200..300).contains(&status) {
            return Err(api_error(status, &body));
        }
        response_text(&body).ok_or_else(|| "Gemini returned an empty summary. Try Regenerate.".to_string())
    })?;

    let summary = outcome.trim().to_string();
    if summary.is_empty() {
        return Err("Gemini returned an empty summary. Try Regenerate.".to_string());
    }
    store::summary_cache_put(id, language, &summary);
    Ok(summary)
}

/// Viewer facial expression classified by Gemini Vision from a webcam sample.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum ViewerMood {
    Focused,
    Confused,
    Laughing,
    Away,
}

/// Parses a one-word mood token returned by Gemini Vision.
pub fn parse_viewer_mood(raw: &str) -> Option<ViewerMood> {
    let upper = raw.trim().to_ascii_uppercase();
    if upper.is_empty() {
        return None;
    }
    if upper.contains("CONFUS") || upper.contains("PUZZL") || upper.contains("FROWN") {
        Some(ViewerMood::Confused)
    } else if upper.contains("LAUGH") || upper.contains("SMIL") || upper.contains("DELIGHT") {
        Some(ViewerMood::Laughing)
    } else if upper.contains("AWAY") || upper.contains("ABSENT") || upper.contains("NOBODY") {
        Some(ViewerMood::Away)
    } else if upper.contains("FOCUS") || upper.contains("NEUTRAL") || upper.contains("WATCH") {
        Some(ViewerMood::Focused)
    } else {
        None
    }
}

/// Classifies a single low-res PNG webcam snapshot (`base64` encoded) using Gemini Vision.
pub fn analyze_viewer_mood(png_base64: &str) -> Result<ViewerMood, String> {
    let key = store::settings_snapshot().gemini_api_key.trim().to_string();
    if key.is_empty() {
        return Err("No Gemini API key configured.".to_string());
    }
    if png_base64.trim().is_empty() {
        return Err("Empty webcam snapshot.".to_string());
    }
    let payload = json!({
        "contents": [{
            "role": "user",
            "parts": [
                {
                    "text": "Classify the viewer's face expression in this webcam frame as exactly ONE word from: FOCUSED, CONFUSED, LAUGHING, AWAY. \
                             Use AWAY if no face is visible or they turned completely away. \
                             Use CONFUSED only if they look visibly puzzled, squinting, or frowning in confusion. \
                             Use LAUGHING only if they have a clear wide smile or laugh. Otherwise FOCUSED."
                },
                {
                    "inlineData": {
                        "mimeType": "image/png",
                        "data": png_base64
                    }
                }
            ]
        }],
        "generationConfig": { "temperature": 0.1, "maxOutputTokens": 16 }
    });
    let (status, body) = call_gemini_body(&key, &payload)?;
    if !(200..300).contains(&status) {
        return Err(api_error(status, &body));
    }
    let text = response_text(&body).unwrap_or_default();
    Ok(parse_viewer_mood(&text).unwrap_or(ViewerMood::Focused))
}

/// Extracts timed transcript lines inside `[pos_sec - window_sec, pos_sec + 2.0]`.
pub fn transcript_window(
    segments: &[transcript::TranscriptSegment],
    pos_sec: f64,
    window_sec: f64,
) -> String {
    if segments.is_empty() {
        return String::new();
    }
    let pos_ms = (pos_sec.max(0.0) * 1000.0) as u64;
    let win_ms = (window_sec.max(1.0) * 1000.0) as u64;
    let start_ms = pos_ms.saturating_sub(win_ms);
    let end_ms = pos_ms.saturating_add(2_000);
    let mut out = String::new();
    for seg in segments {
        let seg_end = seg.start_ms.saturating_add(seg.duration_ms);
        if seg_end < start_ms {
            continue;
        }
        if seg.start_ms > end_ms {
            break;
        }
        let line = seg.text.trim();
        if line.is_empty() {
            continue;
        }
        if !out.is_empty() {
            out.push('\n');
        }
        out.push('[');
        out.push_str(&fmt_ts(seg.start_ms));
        out.push_str("] ");
        out.push_str(line);
    }
    smart_truncate(&out, 2_200)
}

/// Explains the last ~15 seconds of a video in simple Moroccan Darija (RTL Arabic script).
/// Uses loaded transcript cues when provided, otherwise falls back to stream captions, and
/// returns an offline Darija assist card when no Gemini API key is configured.
pub fn explain_moment_darija(
    video_id: &str,
    title: &str,
    pos_sec: f64,
    transcript_snippet: &str,
) -> String {
    let settings = store::settings_snapshot();
    let video_title = if title.trim().is_empty() {
        "Untitled video"
    } else {
        title.trim()
    };
    let mut snippet = transcript_snippet.trim().to_string();
    if snippet.is_empty() && !video_id.trim().is_empty() {
        let pref = if settings.language.trim().is_empty() {
            "en"
        } else {
            settings.language.as_str()
        };
        if let Ok(info) = streams::get_streams(video_id.trim()) {
            if let Ok(index) = transcript::fetch_transcript(&info.captions, pref) {
                snippet = transcript_window(&index.segments, pos_sec, 18.0);
            }
        }
    }

    let key = settings.gemini_api_key.trim();
    let mut gemini_err: Option<String> = None;
    if !key.is_empty() {
        let context = if snippet.is_empty() {
            format!("(لا يوجد نص مكتوب، عنوان الفيديو: {video_title})")
        } else {
            snippet.clone()
        };
        let ts = fmt_ts((pos_sec.max(0.0) * 1000.0) as u64);
        let prompt = format!(
            "The viewer paused/rewound in confusion around {ts} while watching \"{video_title}\".\n\
             Recent ~15s transcript:\n{context}\n\n\
             Explain what was just said in very simple, crystal-clear Moroccan Darija using Arabic script (الدارجة المغربية).\n\
             Keep it super short: 2 to 3 concise sentences or bullet points. Keep technical terms in Latin script. No markdown headings."
        );
        let payload = json!({
            "contents": [{ "role": "user", "parts": [{ "text": prompt }] }],
            "generationConfig": { "temperature": 0.35, "maxOutputTokens": 280 }
        });
        match call_gemini_body(key, &payload) {
            Ok((status, body)) if (200..300).contains(&status) => {
                if let Some(answer) = response_text(&body) {
                    return answer;
                }
                gemini_err = Some("Gemini returned an empty response.".to_string());
            }
            Ok((status, body)) => {
                gemini_err = Some(api_error(status, &body));
            }
            Err(err) => {
                gemini_err = Some(err);
            }
        }
    }

    let suffix = match gemini_err {
        Some(err) => format!("\n\n⚠️ {err}"),
        None => "\n(زيد مفتاح Gemini فالإعدادات باش نشرح ليك بالدارجة أوتوماتيكياً)".to_string(),
    };
    if snippet.is_empty() {
        format!("رجعنا ليك 15 ثانية اللور ونقصنا السرعة لـ 0.85x باش تعاود تسمع هاد اللقطة بشوية.{suffix}")
    } else {
        let compact = smart_truncate(&snippet, 420);
        format!(
            "رجعنا ليك 15 ثانية اللور ونقصنا السرعة لـ 0.85x باش تركز مزيان.\n\nآخر ما تقال فهاد اللحظة:\n{compact}{suffix}"
        )
    }
}

/// Structured output returned by the Laser X-Ray Vision frame scanner.
#[derive(Clone, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct XRayScanResult {
    pub summary: String,
    pub code_blocks: Vec<String>,
    pub objects: Vec<String>,
}

/// Parses a Gemini X-Ray scan response (JSON or fenced fallback) into [XRayScanResult].
pub fn parse_xray_response(raw: &str) -> XRayScanResult {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return XRayScanResult::default();
    }
    let json_candidate = trimmed
        .strip_prefix("```json")
        .or_else(|| trimmed.strip_prefix("```"))
        .map(str::trim)
        .and_then(|s| s.strip_suffix("```"))
        .map(str::trim)
        .unwrap_or(trimmed);

    if let Ok(v) = serde_json::from_str::<Value>(json_candidate) {
        let summary = v
            .get("summary")
            .and_then(Value::as_str)
            .unwrap_or("")
            .trim()
            .to_string();
        let code_blocks = v
            .get("code_blocks")
            .and_then(Value::as_array)
            .map(|arr| {
                arr.iter()
                    .filter_map(Value::as_str)
                    .map(|s| s.trim().to_string())
                    .filter(|s| !s.is_empty())
                    .take(6)
                    .collect()
            })
            .unwrap_or_default();
        let objects = v
            .get("objects")
            .and_then(Value::as_array)
            .map(|arr| {
                arr.iter()
                    .filter_map(Value::as_str)
                    .map(|s| s.trim().to_string())
                    .filter(|s| !s.is_empty())
                    .take(10)
                    .collect()
            })
            .unwrap_or_default();
        return XRayScanResult {
            summary,
            code_blocks,
            objects,
        };
    }

    // Fallback: extract any fenced code blocks and treat remaining prose as summary.
    let mut code_blocks = Vec::new();
    let mut prose = String::new();
    let mut rest = trimmed;
    while let Some(start) = rest.find("```") {
        prose.push_str(&rest[..start]);
        let after_open = &rest[start + 3..];
        let body_start = after_open.find('\n').map(|n| n + 1).unwrap_or(0);
        let after_lang = &after_open[body_start..];
        if let Some(end) = after_lang.find("```") {
            let snippet = after_lang[..end].trim();
            if !snippet.is_empty() && code_blocks.len() < 6 {
                code_blocks.push(snippet.to_string());
            }
            rest = &after_lang[end + 3..];
        } else {
            rest = "";
            break;
        }
    }
    prose.push_str(rest);
    XRayScanResult {
        summary: prose.trim().to_string(),
        code_blocks,
        objects: Vec::new(),
    }
}

/// Scans the active video frame and/or transcript context with Gemini to extract
/// visible code snippets, on-screen text, and identified objects/concepts.
pub fn scan_frame_xray(
    png_base64: Option<&str>,
    title: &str,
    pos_sec: f64,
    transcript_snippet: &str,
) -> Result<XRayScanResult, String> {
    let key = store::settings_snapshot().gemini_api_key.trim().to_string();
    if key.is_empty() {
        return Err(
            "No Gemini API key configured. Open Settings -> AI Summary (or scan the Companion QR) to enable Laser X-Ray scanning."
                .to_string(),
        );
    }
    let video_title = if title.trim().is_empty() {
        "Untitled video"
    } else {
        title.trim()
    };
    let ts = fmt_ts((pos_sec.max(0.0) * 1000.0) as u64);
    let snippet_note = if transcript_snippet.trim().is_empty() {
        "(none)".to_string()
    } else {
        smart_truncate(transcript_snippet, 800)
    };
    let prompt = format!(
        "Perform a precision Laser X-Ray scan on this video moment ({ts}) from \"{video_title}\".\n\
         Recent transcript context:\n{snippet_note}\n\n\
         Respond with valid JSON ONLY (no markdown fences around the outer object) matching:\n\
         {{\"summary\":\"1 concise sentence describing what is shown or happening right now\",\
         \"code_blocks\":[\"exact code, terminal command, URL, or key on-screen text visible in the frame (empty array if none)\"],\
         \"objects\":[\"up to 8 distinct tools, languages, UI items, objects, or technical concepts visible\"]}}"
    );

    let mut parts = vec![json!({ "text": prompt })];
    if let Some(b64) = png_base64.map(str::trim).filter(|s| !s.is_empty()) {
        parts.push(json!({
            "inlineData": {
                "mimeType": "image/png",
                "data": b64
            }
        }));
    }
    let payload = json!({
        "contents": [{ "role": "user", "parts": parts }],
        "generationConfig": { "temperature": 0.2, "maxOutputTokens": 700 }
    });
    let (status, body) = call_gemini_body(&key, &payload)?;
    if !(200..300).contains(&status) {
        return Err(api_error(status, &body));
    }
    let text = response_text(&body)
        .ok_or_else(|| "Gemini returned an empty X-Ray scan. Try again.".to_string())?;
    Ok(parse_xray_response(&text))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::cell::Cell;

    #[test]
    fn short_text_passes_through_unchanged() {
        let text = "Verdict: worth it.\n- one point";
        assert_eq!(smart_truncate(text, 1000), text);
        assert_eq!(smart_truncate("  padded  ", 100), "padded");
    }

    #[test]
    fn long_text_keeps_opening_middle_and_conclusion() {
        let head = "OPENING ".repeat(400);
        let middle = "MIDDLE ".repeat(400);
        let tail = "CONCLUSION ".repeat(400);
        let text = format!("{head}{middle}{tail}");
        let out = smart_truncate(&text, 5_000);
        assert!(out.chars().count() <= 5_000, "kept {} chars", out.chars().count());
        assert!(out.starts_with("OPENING"), "opening must survive");
        assert!(out.contains("MIDDLE"), "middle must survive");
        assert!(out.ends_with("CONCLUSION"), "the conclusion must survive");
        assert!(out.matches('\u{2026}').count() >= 1, "truncation is marked");
    }

    #[test]
    fn languages_normalise_and_report_direction() {
        assert_eq!(normalize_language("darija"), "Darija");
        assert_eq!(normalize_language("Français"), "Darija");
        assert_eq!(normalize_language("french"), "French");
        assert_eq!(normalize_language("ARABIC"), "Arabic");
        assert_eq!(normalize_language(""), "Darija");
        assert!(is_rtl_language("Darija"));
        assert!(is_rtl_language("Arabic"));
        assert!(!is_rtl_language("English"));
    }

    #[test]
    fn cache_hit_returns_without_fetching() {
        let fetched = Cell::new(false);
        let out = resolve_cached(Some("cached summary".into()), false, || {
            fetched.set(true);
            Ok("fresh".to_string())
        });
        assert_eq!(out.as_deref(), Ok("cached summary"));
        assert!(!fetched.get(), "a cache hit must not spend quota");
    }

    #[test]
    fn cache_miss_fetches_and_force_refresh_ignores_the_cache() {
        let fetched = Cell::new(0);
        let miss = resolve_cached(None, false, || {
            fetched.set(fetched.get() + 1);
            Ok("fresh".to_string())
        });
        assert_eq!(miss.as_deref(), Ok("fresh"));

        let forced = resolve_cached(Some("stale".into()), true, || {
            fetched.set(fetched.get() + 1);
            Ok("regenerated".to_string())
        });
        assert_eq!(forced.as_deref(), Ok("regenerated"));
        assert_eq!(fetched.get(), 2);

        let empty_cache = resolve_cached(Some("   ".into()), false, || Ok("fresh".to_string()));
        assert_eq!(empty_cache.as_deref(), Ok("fresh"));
    }

    #[test]
    fn fetch_errors_survive_resolution() {
        let out = resolve_cached(None, false, || Err("No Gemini API key yet.".to_string()));
        assert_eq!(out, Err("No Gemini API key yet.".to_string()));
    }

    #[test]
    fn gemini_text_is_extracted_and_statuses_mapped() {
        let body = json!({ "candidates": [{ "content": { "parts": [{ "text": "Verdict: " }, { "text": "worth it" }] } }] });
        assert_eq!(response_text(&body).as_deref(), Some("Verdict: worth it"));
        assert!(response_text(&json!({})).is_none());
        assert!(api_error(429, &json!({})).contains("quota"));
        assert!(api_error(403, &json!({})).contains("API key"));
        assert!(api_error(500, &json!({ "error": { "message": "boom" } })).contains("boom"));
    }

    #[test]
    fn discovers_flash_model_excluding_media_and_embeddings() {
        let body = json!({
            "models": [
                { "name": "models/text-embedding-004", "supportedGenerationMethods": ["embedContent"] },
                { "name": "models/gemini-flash-embedding", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/imagen-3.0-generate-002", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/veo-2.0-generate-001", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/gemini-2.5-pro", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/gemini-2.5-flash-preview", "supportedGenerationMethods": ["generateContent"] }
            ]
        });
        assert_eq!(
            select_discovered_model(&body).as_deref(),
            Some("gemini-2.5-flash-preview")
        );
    }

    #[test]
    fn parses_viewer_mood_tokens() {
        assert_eq!(parse_viewer_mood("CONFUSED"), Some(ViewerMood::Confused));
        assert_eq!(parse_viewer_mood("smiling / laughing."), Some(ViewerMood::Laughing));
        assert_eq!(parse_viewer_mood("away (nobody)"), Some(ViewerMood::Away));
        assert_eq!(parse_viewer_mood("Focused"), Some(ViewerMood::Focused));
        assert_eq!(parse_viewer_mood(""), None);
    }

    #[test]
    fn extracts_transcript_window_around_position() {
        let segs = vec![
            transcript::TranscriptSegment { start_ms: 5_000, duration_ms: 3_000, text: "too early".into() },
            transcript::TranscriptSegment { start_ms: 28_000, duration_ms: 4_000, text: "right here".into() },
            transcript::TranscriptSegment { start_ms: 35_000, duration_ms: 4_000, text: "just now".into() },
            transcript::TranscriptSegment { start_ms: 50_000, duration_ms: 4_000, text: "future".into() },
        ];
        let win = transcript_window(&segs, 36.0, 15.0);
        assert!(!win.contains("too early"));
        assert!(win.contains("[0:28] right here"));
        assert!(win.contains("[0:35] just now"));
        assert!(!win.contains("future"));
    }

    #[test]
    fn parses_xray_json_and_fenced_fallback() {
        let fenced = "```json\n{\"summary\":\"Rust terminal\",\"code_blocks\":[\"cargo build --release\"],\"objects\":[\"Rust\",\"VS Code\"]}\n```";
        let out = parse_xray_response(fenced);
        assert_eq!(out.summary, "Rust terminal");
        assert_eq!(out.code_blocks, vec!["cargo build --release"]);
        assert_eq!(out.objects, vec!["Rust", "VS Code"]);

        let plain = "Looking at main.rs:\n```rust\nfn main() {}\n```";
        let fb = parse_xray_response(plain);
        assert_eq!(fb.summary, "Looking at main.rs:");
        assert_eq!(fb.code_blocks, vec!["fn main() {}"]);
    }
}
