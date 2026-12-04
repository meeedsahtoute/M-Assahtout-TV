//! Biometric Mind-Reader Auto-Director backend: real Windows Media Foundation
//! webcam capture via `nokhwa`, Linux V4L2 / `ffmpeg` capture, local low-res
//! face/presence estimation, and lightweight PNG snapshot encoding.
//!
//! Hardware dependencies stay strictly platform-gated (`nokhwa` MSMF under
//! Windows only) so Linux and Android CI builds remain unaffected.

use base64::Engine;
use image::ImageEncoder;
use std::io::Read;
use std::process::{Child, Command, Stdio};
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};

/// Low-resolution RGB24 webcam sample captured for local presence & mood checks.
#[derive(Clone, Debug)]
pub struct WebcamFrame {
    pub width: u32,
    pub height: u32,
    pub rgb: Vec<u8>,
}

/// Live state of the optional Mind-Reader webcam stream.
#[derive(Clone, Debug, PartialEq, Eq)]
pub enum CameraStatus {
    Off,
    Starting,
    Live,
    Error(String),
}

/// Converts one RGB24 pixel to BT.601 `(y, cb, cr)` bytes.
#[inline]
fn rgb_to_ycbcr(r: u8, g: u8, b: u8) -> (u8, u8, u8) {
    let rf = r as f32;
    let gf = g as f32;
    let bf = b as f32;
    let y = (0.299 * rf + 0.587 * gf + 0.114 * bf).clamp(0.0, 255.0) as u8;
    let cb = (128.0 - 0.168_736 * rf - 0.331_264 * gf + 0.5 * bf).clamp(0.0, 255.0) as u8;
    let cr = (128.0 + 0.5 * rf - 0.418_688 * gf - 0.081_312 * bf).clamp(0.0, 255.0) as u8;
    (y, cb, cr)
}

/// Downsamples an RGB24 buffer using nearest-neighbor sampling up to `(max_w, max_h)`.
fn downsample_rgb(rgb: &[u8], sw: u32, sh: u32, max_w: u32, max_h: u32) -> (u32, u32, Vec<u8>) {
    let sw_u = sw as usize;
    let sh_u = sh as usize;
    if sw <= max_w && sh <= max_h {
        let len = sw_u.saturating_mul(sh_u).saturating_mul(3).min(rgb.len());
        return (sw, sh, rgb[..len].to_vec());
    }
    let scale_w = max_w as f32 / sw.max(1) as f32;
    let scale_h = max_h as f32 / sh.max(1) as f32;
    let scale = scale_w.min(scale_h);
    let tw = ((sw as f32 * scale).round() as usize).max(1);
    let th = ((sh as f32 * scale).round() as usize).max(1);
    let mut out = Vec::with_capacity(tw * th * 3);
    for dy in 0..th {
        let sy = (dy * sh_u) / th;
        for dx in 0..tw {
            let sx = (dx * sw_u) / tw;
            let idx = (sy * sw_u + sx) * 3;
            if idx + 3 <= rgb.len() {
                out.extend_from_slice(&rgb[idx..idx + 3]);
            }
        }
    }
    (tw as u32, th as u32, out)
}

/// Lightweight local face/viewer presence detector (~2-4 FPS friendly).
///
/// Checks that the lens isn't covered and looks for structured skin-tone + facial
/// luminance variation inside the central viewing cone so flat walls or an empty
/// chair read as away while a seated viewer reads as present.
pub fn detect_viewer_presence(frame: &WebcamFrame) -> bool {
    let w = frame.width as usize;
    let h = frame.height as usize;
    if w < 8 || h < 8 || frame.rgb.len() < w.saturating_mul(h).saturating_mul(3) {
        return false;
    }

    let x0 = w / 7;
    let x1 = (w * 6) / 7;
    let y0 = h / 10;
    let y1 = (h * 9) / 10;
    if x1 <= x0 + 2 || y1 <= y0 + 2 {
        return false;
    }

    let mut samples = 0usize;
    let mut skin_hits = 0usize;
    let mut luma_sum = 0u64;
    let mut edge_sum = 0u64;
    let mut min_y = 255u8;
    let mut max_y = 0u8;

    let step_x = (w / 64).max(1);
    let step_y = (h / 48).max(1);

    let mut y = y0;
    while y < y1 {
        let mut x = x0;
        while x < x1 {
            let idx = (y * w + x) * 3;
            let (luma, cb, cr) = rgb_to_ycbcr(frame.rgb[idx], frame.rgb[idx + 1], frame.rgb[idx + 2]);
            samples += 1;
            luma_sum += luma as u64;
            min_y = min_y.min(luma);
            max_y = max_y.max(luma);

            if luma > 30 && (70..=140).contains(&cb) && (128..=182).contains(&cr) {
                skin_hits += 1;
            }
            if x + step_x < x1 {
                let nidx = (y * w + x + step_x) * 3;
                let (ny, _, _) = rgb_to_ycbcr(frame.rgb[nidx], frame.rgb[nidx + 1], frame.rgb[nidx + 2]);
                edge_sum += luma.abs_diff(ny) as u64;
            }
            x += step_x;
        }
        y += step_y;
    }

    if samples == 0 {
        return false;
    }
    let mean_y = luma_sum as f32 / samples as f32;
    if mean_y < 10.0 {
        return false;
    }
    let dynamic_range = max_y.saturating_sub(min_y);
    let skin_ratio = skin_hits as f32 / samples as f32;
    let mean_edge = edge_sum as f32 / samples as f32;

    skin_ratio >= 0.022 && dynamic_range >= 24 && mean_edge >= 2.5
}

fn encode_rgb_png_base64(rgb: &[u8], width: u32, height: u32, max_w: u32, max_h: u32) -> Option<String> {
    let sw = width as usize;
    let sh = height as usize;
    if sw == 0 || sh == 0 || rgb.len() < sw.saturating_mul(sh).saturating_mul(3) {
        return None;
    }
    let (tw, th, bytes) = downsample_rgb(rgb, width, height, max_w, max_h);
    let mut png_bytes = Vec::with_capacity(16 * 1024);
    let encoder = image::codecs::png::PngEncoder::new(&mut png_bytes);
    encoder
        .write_image(&bytes, tw, th, image::ExtendedColorType::Rgb8)
        .ok()?;
    Some(base64::engine::general_purpose::STANDARD.encode(&png_bytes))
}

/// Resizes an RGB24 frame down to at most `160x120` and encodes it as PNG base64
/// for Gemini Vision mood checks.
pub fn encode_png_base64(frame: &WebcamFrame) -> Option<String> {
    encode_rgb_png_base64(&frame.rgb, frame.width, frame.height, 160, 120)
}

/// Converts a `libmpv` BGRA frame buffer down to `<= (max_w, max_h)` and encodes as
/// PNG base64 for Gemini Laser X-Ray frame scanning.
pub fn encode_bgra_png_base64(bgra: &[u8], width: u32, height: u32, max_w: u32, max_h: u32) -> Option<String> {
    let w = width as usize;
    let h = height as usize;
    let needed = w.checked_mul(h)?.checked_mul(4)?;
    if w == 0 || h == 0 || bgra.len() < needed {
        return None;
    }
    let mut rgb = Vec::with_capacity(w * h * 3);
    for px in bgra[..needed].chunks_exact(4) {
        rgb.push(px[2]);
        rgb.push(px[1]);
        rgb.push(px[0]);
    }
    encode_rgb_png_base64(&rgb, width, height, max_w, max_h)
}

/// Decodes YUYV (4:2:2) into tightly packed RGB24.
#[cfg(target_os = "linux")]
fn yuyv_to_rgb(src: &[u8], width: u32, height: u32) -> Option<Vec<u8>> {
    let w = width as usize;
    let h = height as usize;
    let expected = w.checked_mul(h)?.checked_mul(2)?;
    if w < 2 || h == 0 || src.len() < expected {
        return None;
    }
    let mut rgb = Vec::with_capacity(w * h * 3);
    let clip = |v: i32| v.clamp(0, 255) as u8;
    for chunk in src[..expected].chunks_exact(4) {
        let y0 = chunk[0] as i32 - 16;
        let u = chunk[1] as i32 - 128;
        let y1 = chunk[2] as i32 - 16;
        let v = chunk[3] as i32 - 128;

        for y in [y0, y1] {
            let c = y.max(0);
            let r = clip((298 * c + 409 * v + 128) >> 8);
            let g = clip((298 * c - 100 * u - 208 * v + 128) >> 8);
            let b = clip((298 * c + 516 * u + 128) >> 8);
            rgb.push(r);
            rgb.push(g);
            rgb.push(b);
        }
    }
    Some(rgb)
}

/// Spawns a ~3 FPS background webcam sampler until `stop` becomes true.
pub fn spawn_webcam_worker(
    stop: Arc<AtomicBool>,
    on_status: impl Fn(CameraStatus) + Send + Sync + 'static,
    on_frame: impl Fn(WebcamFrame) + Send + 'static,
) -> std::thread::JoinHandle<()> {
    let on_status = Arc::new(on_status);
    std::thread::spawn(move || {
        on_status(CameraStatus::Starting);
        let native_res = run_native_loop(&stop, &*on_status, &on_frame);
        match native_res {
            Ok(()) => {
                on_status(CameraStatus::Off);
                return;
            }
            Err(native_err) => {
                if stop.load(Ordering::Relaxed) {
                    on_status(CameraStatus::Off);
                    return;
                }
                if run_ffmpeg_loop(&stop, &*on_status, &on_frame) {
                    on_status(CameraStatus::Off);
                    return;
                }
                if stop.load(Ordering::Relaxed) {
                    on_status(CameraStatus::Off);
                } else {
                    on_status(CameraStatus::Error(native_err));
                }
            }
        }
    })
}

fn spawn_hidden_command(program: &str) -> Command {
    let mut cmd = Command::new(program);
    #[cfg(target_os = "windows")]
    {
        use std::os::windows::process::CommandExt;
        cmd.creation_flags(0x0800_0000);
    }
    cmd
}

/// Fallback webcam reader using the user's `ffmpeg` binary if present in PATH.
fn run_ffmpeg_loop(
    stop: &AtomicBool,
    on_status: &dyn Fn(CameraStatus),
    on_frame: &dyn Fn(WebcamFrame),
) -> bool {
    const W: u32 = 160;
    const H: u32 = 120;
    const FRAME_BYTES: usize = (W * H * 3) as usize;

    let inputs: &[(&str, &str)] = {
        #[cfg(target_os = "windows")]
        {
            &[("dshow", "video=Integrated Camera"), ("dshow", "video=USB2.0 HD UVC WebCam")]
        }
        #[cfg(target_os = "linux")]
        {
            &[("v4l2", "/dev/video0"), ("v4l2", "/dev/video1")]
        }
        #[cfg(target_os = "macos")]
        {
            &[("avfoundation", "0")]
        }
        #[cfg(not(any(target_os = "windows", target_os = "linux", target_os = "macos")))]
        {
            &[]
        }
    };

    for &(fmt, input) in inputs {
        if stop.load(Ordering::Relaxed) {
            return true;
        }
        let Ok(mut child) = spawn_hidden_command("ffmpeg")
            .args([
                "-hide_banner",
                "-loglevel",
                "error",
                "-f",
                fmt,
                "-framerate",
                "3",
                "-video_size",
                "160x120",
                "-i",
                input,
                "-pix_fmt",
                "rgb24",
                "-f",
                "rawvideo",
                "pipe:1",
            ])
            .stdin(Stdio::null())
            .stdout(Stdio::piped())
            .stderr(Stdio::null())
            .spawn()
        else {
            return false;
        };

        let ok = read_ffmpeg_frames(&mut child, stop, W, H, FRAME_BYTES, on_status, on_frame);
        let _ = child.kill();
        let _ = child.wait();
        if ok || stop.load(Ordering::Relaxed) {
            return true;
        }
    }
    false
}

fn read_ffmpeg_frames(
    child: &mut Child,
    stop: &AtomicBool,
    width: u32,
    height: u32,
    frame_bytes: usize,
    on_status: &dyn Fn(CameraStatus),
    on_frame: &dyn Fn(WebcamFrame),
) -> bool {
    let Some(mut stdout) = child.stdout.take() else {
        return false;
    };
    let mut buf = vec![0u8; frame_bytes];
    let mut got_any = false;
    while !stop.load(Ordering::Relaxed) {
        if stdout.read_exact(&mut buf).is_err() {
            break;
        }
        if !got_any {
            got_any = true;
            on_status(CameraStatus::Live);
        }
        on_frame(WebcamFrame {
            width,
            height,
            rgb: buf.clone(),
        });
    }
    got_any
}

#[cfg(target_os = "windows")]
fn run_native_loop(
    stop: &AtomicBool,
    on_status: &dyn Fn(CameraStatus),
    on_frame: &dyn Fn(WebcamFrame),
) -> Result<(), String> {
    win_cap::run(stop, on_status, on_frame)
}

#[cfg(target_os = "linux")]
fn run_native_loop(
    stop: &AtomicBool,
    on_status: &dyn Fn(CameraStatus),
    on_frame: &dyn Fn(WebcamFrame),
) -> Result<(), String> {
    linux_cap::run(stop, on_status, on_frame)
}

#[cfg(not(any(target_os = "windows", target_os = "linux")))]
fn run_native_loop(
    _stop: &AtomicBool,
    _on_status: &dyn Fn(CameraStatus),
    _on_frame: &dyn Fn(WebcamFrame),
) -> Result<(), String> {
    Err("Native webcam capture unavailable on this OS".to_string())
}

#[cfg(target_os = "windows")]
mod win_cap {
    use super::{CameraStatus, WebcamFrame, downsample_rgb};
    use nokhwa::Camera;
    use nokhwa::pixel_format::RgbFormat;
    use nokhwa::utils::{ApiBackend, RequestedFormat, RequestedFormatType};
    use std::sync::atomic::{AtomicBool, Ordering};
    use std::time::{Duration, Instant};

    pub(super) fn run(
        stop: &AtomicBool,
        on_status: &dyn Fn(CameraStatus),
        on_frame: &dyn Fn(WebcamFrame),
    ) -> Result<(), String> {
        nokhwa::nokhwa_initialize(|_| {});

        let cameras = nokhwa::query(ApiBackend::MediaFoundation)
            .map_err(|e| format!("Windows Media Foundation query failed: {e}"))?;
        let index = cameras
            .first()
            .map(|c| c.index().clone())
            .ok_or_else(|| "No Windows webcam detected".to_string())?;

        let mut camera = Camera::new(
            index.clone(),
            RequestedFormat::new::<RgbFormat>(RequestedFormatType::AbsoluteHighestFrameRate),
        )
        .or_else(|_| {
            Camera::new(
                index,
                RequestedFormat::new::<RgbFormat>(RequestedFormatType::AbsoluteHighestResolution),
            )
        })
        .map_err(|e| format!("Failed to initialize camera: {e}"))?;

        camera
            .open_stream()
            .map_err(|e| format!("Failed to open webcam stream (close other camera apps): {e}"))?;

        let mut got_any = false;
        let mut decode_errors = 0u32;

        while !stop.load(Ordering::Relaxed) {
            let tick_start = Instant::now();
            match camera.frame() {
                Ok(buf) => match buf.decode_image::<RgbFormat>() {
                    Ok(img) => {
                        let (w, h, raw) = (img.width(), img.height(), img.into_raw());
                        let (dw, dh, small) = downsample_rgb(&raw, w, h, 320, 240);
                        if !got_any {
                            got_any = true;
                            on_status(CameraStatus::Live);
                        }
                        decode_errors = 0;
                        on_frame(WebcamFrame {
                            width: dw,
                            height: dh,
                            rgb: small,
                        });
                    }
                    Err(e) => {
                        decode_errors += 1;
                        if (!got_any && decode_errors >= 5) || decode_errors >= 15 {
                            let _ = camera.stop_stream();
                            return Err(format!("Unsupported webcam frame format: {e}"));
                        }
                    }
                },
                Err(e) => {
                    decode_errors += 1;
                    if (!got_any && decode_errors >= 5) || decode_errors >= 15 {
                        let _ = camera.stop_stream();
                        return Err(format!("Webcam read error: {e}"));
                    }
                }
            }

            // Sample at ~3 FPS while remaining responsive to stop requests.
            while !stop.load(Ordering::Relaxed) && tick_start.elapsed() < Duration::from_millis(330) {
                std::thread::sleep(Duration::from_millis(40));
            }
        }

        let _ = camera.stop_stream();
        Ok(())
    }
}

#[cfg(target_os = "linux")]
mod linux_cap {
    use super::{CameraStatus, WebcamFrame, yuyv_to_rgb};
    use std::ffi::{c_int, c_ulong};
    use std::fs::OpenOptions;
    use std::io::Read;
    use std::os::fd::AsRawFd;
    use std::sync::atomic::{AtomicBool, Ordering};
    use std::time::{Duration, Instant};

    unsafe extern "C" {
        fn ioctl(fd: c_int, request: c_ulong, ...) -> c_int;
    }

    const V4L2_BUF_TYPE_VIDEO_CAPTURE: u32 = 1;
    // _IOWR('V', 5, struct v4l2_format) on 64-bit Linux (sizeof(v4l2_format) == 208).
    const VIDIOC_S_FMT: c_ulong = 0xC0D0_5605;

    #[repr(C)]
    struct V4l2PixFormat {
        width: u32,
        height: u32,
        pixelformat: u32,
        field: u32,
        bytesperline: u32,
        sizeimage: u32,
        colorspace: u32,
        priv_field: u32,
        flags: u32,
        encoding: u32,
        quantization: u32,
        xfer_func: u32,
    }

    #[repr(C)]
    struct V4l2Format {
        type_: u32,
        _pad: u32,
        pix: V4l2PixFormat,
        _rest: [u8; 152],
    }

    pub(super) fn run(
        stop: &AtomicBool,
        on_status: &dyn Fn(CameraStatus),
        on_frame: &dyn Fn(WebcamFrame),
    ) -> Result<(), String> {
        let yuyv = u32::from_le_bytes(*b"YUYV");
        for dev in ["/dev/video0", "/dev/video1", "/dev/video2"] {
            if stop.load(Ordering::Relaxed) {
                return Ok(());
            }
            let Ok(mut file) = OpenOptions::new().read(true).write(true).open(dev) else {
                continue;
            };
            let mut fmt: V4l2Format = unsafe { std::mem::zeroed() };
            fmt.type_ = V4L2_BUF_TYPE_VIDEO_CAPTURE;
            fmt.pix.width = 160;
            fmt.pix.height = 120;
            fmt.pix.pixelformat = yuyv;
            fmt.pix.field = 1;

            if unsafe { ioctl(file.as_raw_fd(), VIDIOC_S_FMT, &mut fmt) } != 0 {
                continue;
            }
            if fmt.pix.pixelformat != yuyv || fmt.pix.width == 0 || fmt.pix.height == 0 {
                continue;
            }
            let needed = (fmt.pix.width as usize)
                .saturating_mul(fmt.pix.height as usize)
                .saturating_mul(2);
            let mut buf = vec![0u8; needed.max(fmt.pix.sizeimage as usize)];
            let mut got_any = false;

            while !stop.load(Ordering::Relaxed) {
                let tick_start = Instant::now();
                let Ok(n) = file.read(&mut buf) else {
                    break;
                };
                if n < needed {
                    break;
                }
                if let Some(rgb) = yuyv_to_rgb(&buf[..n], fmt.pix.width, fmt.pix.height) {
                    if !got_any {
                        got_any = true;
                        on_status(CameraStatus::Live);
                    }
                    on_frame(WebcamFrame {
                        width: fmt.pix.width,
                        height: fmt.pix.height,
                        rgb,
                    });
                }
                while !stop.load(Ordering::Relaxed) && tick_start.elapsed() < Duration::from_millis(330) {
                    std::thread::sleep(Duration::from_millis(40));
                }
            }
            if got_any || stop.load(Ordering::Relaxed) {
                return Ok(());
            }
        }
        Err("No accessible V4L2 webcam found".to_string())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn covered_black_frame_reports_absent() {
        let frame = WebcamFrame {
            width: 64,
            height: 48,
            rgb: vec![4; 64 * 48 * 3],
        };
        assert!(!detect_viewer_presence(&frame));
    }

    #[test]
    fn uniform_wall_reports_absent() {
        let mut rgb = Vec::with_capacity(64 * 48 * 3);
        for _ in 0..(64 * 48) {
            rgb.extend_from_slice(&[205, 198, 190]);
        }
        let frame = WebcamFrame { width: 64, height: 48, rgb };
        assert!(!detect_viewer_presence(&frame));
    }

    #[test]
    fn centered_face_cluster_reports_present() {
        let w = 64usize;
        let h = 48usize;
        let mut rgb = vec![32u8; w * h * 3];
        for y in 12..34 {
            for x in 20..44 {
                let idx = (y * w + x) * 3;
                if (y == 19 || y == 20) && ((25..29).contains(&x) || (35..39).contains(&x)) {
                    rgb[idx..idx + 3].copy_from_slice(&[30, 24, 22]);
                } else {
                    rgb[idx..idx + 3].copy_from_slice(&[205, 154, 126]);
                }
            }
        }
        let frame = WebcamFrame {
            width: w as u32,
            height: h as u32,
            rgb,
        };
        assert!(detect_viewer_presence(&frame));
    }

    #[test]
    fn png_encoder_produces_valid_base64_png() {
        let frame = WebcamFrame {
            width: 24,
            height: 18,
            rgb: vec![120; 24 * 18 * 3],
        };
        let b64 = encode_png_base64(&frame).expect("png encoding succeeds");
        let decoded = base64::engine::general_purpose::STANDARD.decode(b64).expect("valid base64");
        assert!(decoded.starts_with(&[0x89, b'P', b'N', b'G']));
    }
}
