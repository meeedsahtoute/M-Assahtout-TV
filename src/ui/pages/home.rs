use crate::api::innertube::{self, EXPLORE};
use crate::api::types::*;
use crate::i18n::{t, tf};
use crate::store;
use crate::ui::app::{Route, navigate};
use crate::ui::cards::*;
use crate::ui::widgets::*;
use crate::ui::*;
use gpui_kit::component::scroll::ScrollbarHandle;
use std::collections::HashSet;

#[derive(Clone, Copy, PartialEq, Eq)]
pub enum HomeBrowseMode {
    Home,
    Music,
    Gaming,
    Explore(usize),
}

impl HomeBrowseMode {
    pub fn from_chip(chip: usize) -> Self {
        match chip {
            0 => Self::Home,
            1 => Self::Music,
            2 => Self::Gaming,
            n => Self::Explore(n - 1),
        }
    }
}

#[derive(Clone, Copy, PartialEq, Eq)]
pub enum NavResult {
    Handled,
    EnterRail,
    EnterTopBar,
}

struct ShelfData {
    key: &'static str,
    title: String,
    square: bool,
    items: Vec<Item>,
    row_scroll: ScrollHandle,
}

#[derive(Default)]
struct HomeFeeds {
    primary: Vec<Item>,
    music: Vec<Item>,
    recent: Vec<Item>,
    subs_or_live: Vec<Item>,
    gaming: Vec<Item>,
    sports_news: Vec<Item>,
}

/// Videos at the top of the last home load so refresh feels fresh.
static LAST_TOP: parking_lot::Mutex<Vec<String>> = parking_lot::Mutex::new(Vec::new());
static STARTED: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);

fn freshen(items: Vec<Item>) -> Vec<Item> {
    use rand::seq::SliceRandom;
    let last: HashSet<String> = LAST_TOP.lock().iter().cloned().collect();
    let id = |i: &Item| if let Item::Video(v) = i { Some(v.id.clone()) } else { None };
    let (mut fresh, mut seen): (Vec<Item>, Vec<Item>) =
        items.into_iter().partition(|i| id(i).map(|x| !last.contains(&x)).unwrap_or(true));
    let mut rng = rand::rng();
    for chunk in fresh.chunks_mut(8) {
        chunk.shuffle(&mut rng);
    }
    seen.shuffle(&mut rng);
    fresh.append(&mut seen);
    *LAST_TOP.lock() = fresh.iter().take(24).filter_map(id).collect();
    fresh
}

fn feed_source() -> &'static str {
    if crate::api::web::connected() {
        "web"
    } else if crate::api::auth::signed_in() {
        "account"
    } else {
        "local"
    }
}

fn cached_home() -> Option<Vec<Item>> {
    let v: serde_json::Value = serde_json::from_str(&store::kv_get("home_cache")?).ok()?;
    if v.get("source")?.as_str()? != feed_source()
        || crate::api::json::now() - v.get("at")?.as_i64()? > 3 * 24 * 3600
    {
        return None;
    }
    let items: Vec<Item> = serde_json::from_value(v.get("items")?.clone()).ok()?;
    (!items.is_empty()).then_some(items)
}

fn save_home(items: &[Item]) {
    let v = serde_json::json!({
        "source": feed_source(),
        "at": crate::api::json::now(),
        "items": items.iter().take(60).collect::<Vec<_>>(),
    });
    store::kv_set("home_cache", &v.to_string());
}

const RECENT_DAYS: i64 = 14;

fn recently_uploaded() -> Vec<Item> {
    let mut videos: Vec<VideoItem> = Vec::new();
    let mut add = |p: anyhow::Result<Page>| {
        if let Ok(p) = p {
            videos.extend(p.items.into_iter().filter_map(|i| match i {
                Item::Video(v) => Some(v),
                _ => None,
            }));
        }
    };
    if crate::api::web::connected() {
        add(crate::api::web::home());
    } else if crate::api::auth::signed_in() {
        add(crate::api::auth::home());
        add(crate::api::auth::subscriptions_feed());
    } else if crate::recommend::available() {
        add(Ok(Page { items: crate::recommend::for_you(), continuation: None }));
    }
    if !store::subscriptions().is_empty() {
        let (feed, _) = crate::feed::cached_feed(None);
        videos.extend(feed.into_iter().take(120));
    }
    let since = crate::api::json::now() - RECENT_DAYS * 86400;
    let mut seen = HashSet::new();
    let mut recent: Vec<(i64, VideoItem)> = videos
        .into_iter()
        .filter(|v| !v.is_short && !v.is_upcoming && !v.is_live)
        .filter_map(|v| {
            let ts = v
                .published_ts
                .or_else(|| v.published_text.as_deref().and_then(crate::api::json::parse_relative_time))?;
            (ts >= since && seen.insert(v.id.clone())).then_some((ts, v))
        })
        .collect();
    recent.sort_by(|a, b| b.0.cmp(&a.0));
    recent
        .into_iter()
        .take(40)
        .map(|(ts, mut v)| {
            v.published_text = Some(crate::api::json::relative_from_ts(ts));
            Item::Video(v)
        })
        .collect()
}

fn fetch_primary_home() -> Vec<Item> {
    if crate::api::web::connected() {
        for _ in 0..2 {
            match crate::api::web::home() {
                Ok(p) if !p.items.is_empty() => return freshen(p.items),
                _ => std::thread::sleep(std::time::Duration::from_millis(250)),
            }
        }
    }
    if crate::api::auth::signed_in() {
        let home = crate::api::auth::home().ok().filter(|p| !p.items.is_empty()).or_else(|| {
            std::thread::sleep(std::time::Duration::from_millis(250));
            crate::api::auth::home().ok()
        });
        if let Some(p) = home {
            if !p.items.is_empty() {
                return freshen(p.items);
            }
        }
    }
    if crate::recommend::available() {
        let mut picks = crate::recommend::for_you();
        if !picks.is_empty() {
            if !store::subscriptions().is_empty() {
                let (feed, _) = crate::feed::cached_feed(None);
                let mut subs = feed.into_iter().take(30).map(Item::Video);
                let mut out = Vec::new();
                for (i, it) in picks.drain(..).enumerate() {
                    out.push(it);
                    if i % 3 == 2 {
                        out.extend(subs.next());
                    }
                }
                picks = out;
            }
            return freshen(picks);
        }
    }
    let subs = store::subscriptions();
    if !subs.is_empty() {
        let (mut feed, oldest) = crate::feed::cached_feed(None);
        let stale = oldest.map(|o| crate::api::json::now() - o > 3600).unwrap_or(true);
        if feed.is_empty() || stale {
            feed = crate::feed::refresh(None, |_, _| {}).0;
        }
        if !feed.is_empty() {
            return freshen(feed.into_iter().take(60).map(Item::Video).collect());
        }
    }
    // Guest fallback: Trending/Sports/News/Music mix
    let lists: Vec<Vec<Item>> = std::thread::scope(|s| {
        let hs: Vec<_> = [2usize, 3, 4]
            .iter()
            .filter_map(|&idx| EXPLORE.get(idx).map(|(_, id)| *id))
            .map(|id| s.spawn(move || innertube::explore(id).map(|p| p.items).unwrap_or_default()))
            .collect();
        hs.into_iter().map(|h| h.join().unwrap_or_default()).collect()
    });
    let mut out = Vec::new();
    let mut iters: Vec<_> = lists
        .into_iter()
        .map(|l| l.into_iter().filter(|i| matches!(i, Item::Video(_))))
        .collect();
    let mut seen = HashSet::new();
    loop {
        let mut any = false;
        for it in iters.iter_mut() {
            if let Some(x) = it.next() {
                any = true;
                if let Item::Video(v) = &x {
                    if seen.insert(v.id.clone()) {
                        out.push(x);
                    }
                }
            }
        }
        if !any {
            break;
        }
    }
    freshen(out)
}

fn stable_item_id(item: &Item) -> String {
    match item {
        Item::Video(v) => format!("v:{}", v.id),
        Item::Playlist(p) => format!("p:{}", p.id),
        Item::Channel(c) => format!("c:{}", c.id),
    }
}

fn route_for_item(item: &Item) -> Route {
    match item {
        Item::Video(v) => {
            if v.is_short && !store::settings_snapshot().shorts_in_player {
                Route::Shorts(Some(v.id.clone()))
            } else {
                Route::Watch { id: v.id.clone(), playlist: None, start: None }
            }
        }
        Item::Playlist(p) => Route::Playlist(p.id.clone()),
        Item::Channel(c) => Route::Channel(c.id.clone()),
    }
}

pub struct HomePage {
    mode: HomeBrowseMode,
    feeds: Load<HomeFeeds>,
    shelves: Vec<ShelfData>,
    scroll: ScrollHandle,
    active_row: usize,
    active_col: Vec<usize>,
    has_focus: bool,
    serial: u64,
}

impl HomePage {
    pub fn new(chip: usize, _window: &mut Window, cx: &mut Context<Self>) -> Self {
        let mut s = Self {
            mode: HomeBrowseMode::from_chip(chip),
            feeds: Load::Loading,
            shelves: Vec::new(),
            scroll: ScrollHandle::new(),
            active_row: 0,
            active_col: Vec::new(),
            has_focus: true,
            serial: 0,
        };
        s.load(cx);
        s
    }

    pub fn set_focused(&mut self, focused: bool, cx: &mut Context<Self>) {
        if self.has_focus != focused {
            self.has_focus = focused;
            cx.notify();
        }
    }

    fn load(&mut self, cx: &mut Context<Self>) {
        self.feeds = Load::Loading;
        self.shelves.clear();
        self.scroll.set_offset(point(px(0.), px(0.)));
        self.active_row = 0;
        self.active_col.clear();
        self.serial += 1;
        let serial = self.serial;
        let mode = self.mode;

        let mut from_cache = false;
        if mode == HomeBrowseMode::Home && !STARTED.swap(true, std::sync::atomic::Ordering::SeqCst) {
            if let Some(items) = cached_home() {
                let feeds = HomeFeeds { primary: items, ..Default::default() };
                self.rebuild_shelves(&feeds, cx);
                self.feeds = Load::Ready(feeds);
                from_cache = true;
            }
        }

        cx.spawn(async move |this, cx| {
            let res = blocking(move || -> anyhow::Result<HomeFeeds> {
                match mode {
                    HomeBrowseMode::Home => {
                        let (primary, featured_raw, recent, subs_or_live, gaming) = std::thread::scope(|s| {
                            let p = s.spawn(fetch_primary_home);
                            let f = s.spawn(|| {
                                let mut items = innertube::explore(EXPLORE[6].1).map(|p| p.items).unwrap_or_default();
                                items.extend(innertube::explore(EXPLORE[3].1).map(|p| p.items).unwrap_or_default());
                                items
                            });
                            let r = s.spawn(recently_uploaded);
                            let sl = s.spawn(|| {
                                if crate::api::auth::signed_in() {
                                    let items = crate::api::auth::subscriptions_feed()
                                        .map(|p| p.items)
                                        .unwrap_or_default();
                                    if !items.is_empty() {
                                        return items;
                                    }
                                }
                                if !store::subscriptions().is_empty() {
                                    let (feed, _) = crate::feed::cached_feed(None);
                                    if !feed.is_empty() {
                                        return feed.into_iter().take(36).map(Item::Video).collect();
                                    }
                                }
                                innertube::explore(EXPLORE[4].1).map(|p| p.items).unwrap_or_default()
                            });
                            let g = s.spawn(|| {
                                innertube::explore(EXPLORE[1].1).map(|p| p.items).unwrap_or_default()
                            });
                            (
                                p.join().unwrap_or_default(),
                                f.join().unwrap_or_default(),
                                r.join().unwrap_or_default(),
                                sl.join().unwrap_or_default(),
                                g.join().unwrap_or_default(),
                            )
                        });

                        let primary_ids: HashSet<String> = primary.iter().map(stable_item_id).collect();
                        let distinct_featured = featured_raw
                            .iter()
                            .filter(|it| {
                                !matches!(it, Item::Video(v) if v.is_short)
                                    && !primary_ids.contains(&stable_item_id(it))
                            })
                            .count();
                        let mut featured = featured_raw;
                        if distinct_featured < 4 {
                            if let Ok(search_res) =
                                innertube::search("documentary science nature 4k", &Default::default())
                            {
                                featured.extend(search_res.items);
                            }
                        }

                        if primary.is_empty() && featured.is_empty() && gaming.is_empty() {
                            anyhow::bail!("{}", t("Couldn't reach YouTube. Check your connection."));
                        }

                        Ok(HomeFeeds {
                            primary,
                            music: featured,
                            recent,
                            subs_or_live,
                            gaming,
                            sports_news: Vec::new(),
                        })
                    }
                    HomeBrowseMode::Music => {
                        let (mut music, live) = std::thread::scope(|s| {
                            let m = s.spawn(|| {
                                innertube::explore(EXPLORE[0].1).map(|p| p.items).unwrap_or_default()
                            });
                            let l = s.spawn(|| {
                                innertube::explore(EXPLORE[4].1).map(|p| p.items).unwrap_or_default()
                            });
                            (m.join().unwrap_or_default(), l.join().unwrap_or_default())
                        });
                        if music.len() < 18 {
                            if let Ok(search_res) =
                                innertube::search("music official video", &Default::default())
                            {
                                music.extend(search_res.items);
                            }
                        }
                        Ok(HomeFeeds {
                            primary: music.clone(),
                            music,
                            subs_or_live: live,
                            ..Default::default()
                        })
                    }
                    HomeBrowseMode::Gaming => {
                        let (gaming, live, sports_news) = std::thread::scope(|s| {
                            let g = s.spawn(|| {
                                innertube::explore(EXPLORE[1].1).map(|p| p.items).unwrap_or_default()
                            });
                            let l = s.spawn(|| {
                                innertube::explore(EXPLORE[4].1).map(|p| p.items).unwrap_or_default()
                            });
                            let sn = s.spawn(|| {
                                let mut combined =
                                    innertube::explore(EXPLORE[3].1).map(|p| p.items).unwrap_or_default();
                                combined.extend(
                                    innertube::explore(EXPLORE[2].1).map(|p| p.items).unwrap_or_default(),
                                );
                                combined
                            });
                            (
                                g.join().unwrap_or_default(),
                                l.join().unwrap_or_default(),
                                sn.join().unwrap_or_default(),
                            )
                        });
                        Ok(HomeFeeds {
                            primary: gaming.clone(),
                            gaming,
                            subs_or_live: live,
                            sports_news,
                            ..Default::default()
                        })
                    }
                    HomeBrowseMode::Explore(idx) => {
                        let cat_id = EXPLORE.get(idx).map(|(_, id)| *id).unwrap_or(EXPLORE[0].1);
                        let p = innertube::explore(cat_id)?;
                        Ok(HomeFeeds { primary: p.items, ..Default::default() })
                    }
                }
            })
            .await;

            let _ = this.update(cx, |this, cx| {
                if this.serial != serial {
                    return;
                }
                crate::perf::mark("home feed fetched");
                match res {
                    Ok(feeds) => {
                        if mode == HomeBrowseMode::Home && !feeds.primary.is_empty() {
                            save_home(&feeds.primary);
                        }
                        this.rebuild_shelves(&feeds, cx);
                        this.feeds = Load::Ready(feeds);
                    }
                    Err(_) if from_cache => {}
                    Err(e) => {
                        this.shelves.clear();
                        this.feeds = Load::Error(e.to_string());
                    }
                }
                cx.notify();
            });
        })
        .detach();
        cx.notify();
    }

    fn rebuild_shelves(&mut self, feeds: &HomeFeeds, cx: &App) {
        let s = store::settings_snapshot();
        let mut used_ids: HashSet<String> = HashSet::with_capacity(64);
        let mut take_unique = |source: &[Item], limit: usize| -> Vec<Item> {
            let mut out = Vec::with_capacity(limit.min(source.len()));
            for item in source {
                if s.family_safe && !store::is_family_safe_item(item) {
                    continue;
                }
                if let Item::Video(v) = item {
                    if v.is_short
                        || store::is_filtered(v, &s)
                        || (s.hide_watched_in_feed && is_watched(&v.id, cx))
                    {
                        continue;
                    }
                }
                let id = stable_item_id(item);
                if used_ids.insert(id) {
                    out.push(item.clone());
                    if out.len() >= limit {
                        break;
                    }
                }
            }
            out
        };

        let prev_scrolls: std::collections::HashMap<&'static str, ScrollHandle> = self
            .shelves
            .drain(..)
            .map(|sh| (sh.key, sh.row_scroll))
            .collect();
        let make_shelf = |key: &'static str, title: String, square: bool, items: Vec<Item>| ShelfData {
            key,
            title,
            square,
            items,
            row_scroll: prev_scrolls.get(key).cloned().unwrap_or_default(),
        };

        let mut built = Vec::new();
        let signed_or_subs =
            crate::api::auth::signed_in() || crate::api::web::connected() || !store::subscriptions().is_empty();

        match self.mode {
            HomeBrowseMode::Home => {
                let rec = take_unique(&feeds.primary, 18);
                if !rec.is_empty() {
                    built.push(make_shelf("home_recommended", t("Recommended videos").into(), false, rec));
                }
                let featured = take_unique(&feeds.music, 18);
                if !featured.is_empty() {
                    built.push(make_shelf("home_featured_square", t("Featured & Trending").into(), true, featured));
                }
                let recent = take_unique(&feeds.recent, 18);
                if !recent.is_empty() {
                    built.push(make_shelf("home_recent", t("Recently uploaded").into(), false, recent));
                }
                let sub_live = take_unique(&feeds.subs_or_live, 18);
                if !sub_live.is_empty() {
                    let title = if signed_or_subs { t("Subscriptions") } else { t("Live & Trending") };
                    built.push(make_shelf("home_subs_or_live", title.into(), false, sub_live));
                }
                let gaming = take_unique(&feeds.gaming, 18);
                if !gaming.is_empty() {
                    built.push(make_shelf("home_gaming", t("Gaming").into(), false, gaming));
                }
            }
            HomeBrowseMode::Music => {
                let top = take_unique(&feeds.primary, 12);
                if !top.is_empty() {
                    built.push(make_shelf("music_videos", t("Music videos").into(), false, top));
                }
                let quick = take_unique(&feeds.music, 18);
                if !quick.is_empty() {
                    built.push(make_shelf("music_quick_picks", t("Quick picks").into(), true, quick));
                }
                let live = take_unique(&feeds.subs_or_live, 18);
                if !live.is_empty() {
                    built.push(make_shelf("music_live", t("Live & Performances").into(), false, live));
                }
            }
            HomeBrowseMode::Gaming => {
                let top = take_unique(&feeds.gaming, 18);
                if !top.is_empty() {
                    built.push(make_shelf("gaming_trending", t("Gaming").into(), false, top));
                }
                let live = take_unique(&feeds.subs_or_live, 18);
                if !live.is_empty() {
                    built.push(make_shelf("gaming_live", t("Live streams").into(), false, live));
                }
                let sn = take_unique(&feeds.sports_news, 18);
                if !sn.is_empty() {
                    built.push(make_shelf("gaming_sports_news", t("Sports & News").into(), false, sn));
                }
            }
            HomeBrowseMode::Explore(idx) => {
                let title = EXPLORE.get(idx).map(|(n, _)| t(n).to_string()).unwrap_or_else(|| t("Explore").into());
                let items = take_unique(&feeds.primary, 24);
                if !items.is_empty() {
                    built.push(make_shelf("explore_main", title, false, items));
                }
            }
        }

        self.shelves = built;
        if self.active_row >= self.shelves.len() {
            self.active_row = 0;
        }
        self.active_col.resize(self.shelves.len(), 0);
        for (i, sh) in self.shelves.iter().enumerate() {
            if sh.items.is_empty() {
                self.active_col[i] = 0;
            } else if self.active_col[i] >= sh.items.len() {
                self.active_col[i] = sh.items.len() - 1;
            }
        }
    }

    fn ensure_focused_visible(&self, row: usize) {
        let Some(shelf) = self.shelves.get(row) else { return };
        let col = self.active_col.get(row).copied().unwrap_or(0);
        let card_w = if shelf.square { 182.0 } else { 302.0 };
        let pitch = card_w + 10.0; // card_w + 10px = exact 16px visual thumb gap
        let left_pad = 20.0;
        let vp_w: f32 = shelf.row_scroll.viewport_bounds().size.width.into();
        let vp_w = if vp_w > 100.0 { vp_w } else { 1100.0 };
        let card_left = col as f32 * pitch;
        let card_right = left_pad + card_left + card_w + 48.0;
        let mut cur_x: f32 = (-f32::from(shelf.row_scroll.offset().x)).max(0.0);
        if card_left < cur_x {
            cur_x = card_left;
        } else if card_right > cur_x + vp_w {
            cur_x = (card_right - vp_w).max(0.0);
        }
        shelf.row_scroll.set_offset(point(px(-cur_x), px(0.)));

        // Keep vertical shelf visible inside the page viewport
        let mut row_top = 8.0_f32;
        for sh in self.shelves.iter().take(row) {
            row_top += if sh.square { 312.0 } else { 302.0 };
        }
        let row_h = if shelf.square { 290.0 } else { 280.0 };
        let vp_h: f32 = self.scroll.viewport_bounds().size.height.into();
        let vp_h = if vp_h > 100.0 { vp_h } else { 640.0 };
        let mut cur_y: f32 = (-f32::from(self.scroll.offset().y)).max(0.0);
        if row_top < cur_y {
            cur_y = (row_top - 8.0).max(0.0);
        } else if row_top + row_h > cur_y + vp_h {
            cur_y = (row_top + row_h - vp_h + 24.0).max(0.0);
        }
        let max_y: f32 = (f32::from(self.scroll.content_size().height) - vp_h).max(0.0);
        if max_y > 0.0 {
            cur_y = cur_y.min(max_y);
        }
        self.scroll.set_offset(point(px(0.), px(-cur_y)));
    }

    pub fn handle_nav_key(&mut self, k: &str, window: &mut Window, cx: &mut Context<Self>) -> NavResult {
        if self.shelves.is_empty() {
            return match k {
                "left" => NavResult::EnterRail,
                "up" => NavResult::EnterTopBar,
                _ => NavResult::Handled,
            };
        }
        let row = self.active_row.min(self.shelves.len() - 1);
        let col = self.active_col.get(row).copied().unwrap_or(0);
        match k {
            "left" => {
                if col > 0 {
                    self.active_col[row] = col - 1;
                    self.ensure_focused_visible(row);
                    cx.notify();
                    NavResult::Handled
                } else {
                    self.has_focus = false;
                    cx.notify();
                    NavResult::EnterRail
                }
            }
            "right" => {
                let len = self.shelves[row].items.len();
                if col + 1 < len {
                    self.active_col[row] = col + 1;
                    self.ensure_focused_visible(row);
                    cx.notify();
                }
                NavResult::Handled
            }
            "up" => {
                if row > 0 {
                    self.active_row = row - 1;
                    self.ensure_focused_visible(self.active_row);
                    cx.notify();
                    NavResult::Handled
                } else {
                    self.has_focus = false;
                    cx.notify();
                    NavResult::EnterTopBar
                }
            }
            "down" => {
                if row + 1 < self.shelves.len() {
                    self.active_row = row + 1;
                    self.ensure_focused_visible(self.active_row);
                    cx.notify();
                }
                NavResult::Handled
            }
            "enter" | "return" => {
                if let Some(item) = self.shelves[row].items.get(col) {
                    let route = route_for_item(item);
                    navigate(route, window, cx);
                }
                NavResult::Handled
            }
            _ => NavResult::Handled,
        }
    }
}

impl Render for HomePage {
    fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let p = pal(cx);
        let body: AnyElement = match &self.feeds {
            Load::Loading => div()
                .size_full()
                .pl(px(20.))
                .pt_6()
                .child(spinner(cx))
                .into_any_element(),
            Load::Error(e) => div()
                .size_full()
                .pl(px(20.))
                .pt_6()
                .child(error_state(e, cx))
                .into_any_element(),
            Load::Ready(_) if self.shelves.is_empty() => div()
                .size_full()
                .pl(px(20.))
                .pt_6()
                .child(empty_state("tv", "Nothing here yet", "", cx))
                .into_any_element(),
            Load::Ready(_) => {
                let scifi = store::settings_snapshot().sci_fi_physics;
                let inertia = if scifi { crate::ui::widgets::scroll_inertia("home-scroll") } else { 0.0 };
                let mut col = div()
                    .flex()
                    .flex_col()
                    .w_full()
                    .pt_2()
                    .pb_24()
                    .gap(px(22. + inertia.abs() * 12.))
                    .child(
                        div()
                            .flex()
                            .items_center()
                            .justify_between()
                            .pl(px(20.))
                            .pr(px(24.))
                            .pb_1()
                            .child(
                                div()
                                    .text_xs()
                                    .font_weight(FontWeight::SEMIBOLD)
                                    .text_color(p.text2)
                                    .child(t("Home Feed")),
                            )
                            .child(sci_fi_physics_pill("home-scifi-physics", cx)),
                    );

                for (r_idx, shelf) in self.shelves.iter().enumerate() {
                    let active_c = self.active_col.get(r_idx).copied().unwrap_or(0);
                    let row_focused = self.has_focus && r_idx == self.active_row;

                    let cards: Vec<AnyElement> = shelf
                        .items
                        .iter()
                        .enumerate()
                        .map(|(c_idx, item)| {
                            let is_focused = row_focused && c_idx == active_c;
                            let prefix = format!("{}-r{}-c{}", shelf.key, r_idx, c_idx);
                            cobalt_shelf_card(&prefix, item, shelf.square, is_focused, cx)
                        })
                        .collect();

                    col = col.child(
                        div()
                            .flex()
                            .flex_col()
                            .w_full()
                            .gap(px(8.))
                            .child(
                                div()
                                    .pl(px(20.))
                                    .text_lg()
                                    .font_weight(FontWeight::BOLD)
                                    .text_color(rgb(0xffffff))
                                    .child(shelf.title.clone()),
                            )
                            .child(
                                div()
                                    .id(SharedString::from(format!("shelf-row-{}", r_idx)))
                                    .w_full()
                                    .overflow_x_scroll()
                                    .track_scroll(&shelf.row_scroll)
                                    .flex()
                                    .items_start()
                                    .gap(px(10.))
                                    .pl(px(17.))
                                    .pr(px(56.))
                                    .py(px(4.))
                                    .children(cards),
                            ),
                    );
                }

                page_scroll("home-scroll", &self.scroll)
                    .child(col)
                    .into_any_element()
            }
        };

        div().size_full().bg(p.bg).child(body)
    }
}
