//! Biometric Mind-Reader Auto-Director backend: CI-safe webcam capture,
//! local low-res face/presence estimation, and lightweight PNG snapshot encoding.
//!
//! Uses runtime-loaded OS capture APIs (Windows VFW via `libloading`, Linux raw
//! V4L2 ioctl + `read()`, and optional `ffmpeg` CLI fallback) so CI runners on
//! Windows and Ubuntu build cleanly with zero native C++/OpenCV dependencies.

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
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum CameraStatus {
    Off,
    Starting,
    Live,
    Unavailable,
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

/// Lightweight local face/viewer presence detector (~2 FPS friendly).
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

    let x0 = w / 6;
    let x1 = (w * 5) / 6;
    let y0 = h / 8;
    let y1 = (h * 7) / 8;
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

            if luma > 38 && (75..=135).contains(&cb) && (132..=178).contains(&cr) {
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
    if mean_y < 14.0 {
        return false;
    }
    let dynamic_range = max_y.saturating_sub(min_y);
    let skin_ratio = skin_hits as f32 / samples as f32;
    let mean_edge = edge_sum as f32 / samples as f32;

    // A seated viewer creates both structured contrast and a measurable skin cluster.
    skin_ratio >= 0.025 && (dynamic_range >= 28 || mean_edge >= 3.0)
}

/// Resizes an RGB24 frame down to at most `160x120` and encodes it as PNG base64
/// for Gemini Vision mood checks.
pub fn encode_png_base64(frame: &WebcamFrame) -> Option<String> {
    let sw = frame.width as usize;
    let sh = frame.height as usize;
    if sw == 0 || sh == 0 || frame.rgb.len() < sw.saturating_mul(sh).saturating_mul(3) {
        return None;
    }

    let (tw, th, bytes): (u32, u32, Vec<u8>) = if sw <= 160 && sh <= 120 {
        (frame.width, frame.height, frame.rgb[..sw * sh * 3].to_vec())
    } else {
        let tw = 160usize;
        let th = ((sh * tw) / sw).clamp(1, 120);
        let mut out = Vec::with_capacity(tw * th * 3);
        for dy in 0..th {
            let sy = (dy * sh) / th;
            for dx in 0..tw {
                let sx = (dx * sw) / tw;
                let idx = (sy * sw + sx) * 3;
                out.extend_from_slice(&frame.rgb[idx..idx + 3]);
            }
        }
        (tw as u32, th as u32, out)
    };

    let mut png_bytes = Vec::with_capacity(12 * 1024);
    let encoder = image::codecs::png::PngEncoder::new(&mut png_bytes);
    encoder
        .write_image(&bytes, tw, th, image::ExtendedColorType::Rgb8)
        .ok()?;
    Some(base64::engine::general_purpose::STANDARD.encode(&png_bytes))
}

/// Decodes YUYV (4:2:2) into tightly packed RGB24.
#[cfg(any(target_os = "windows", target_os = "linux"))]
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

/// Spawns a ~2 FPS background webcam sampler until `stop` becomes true.
pub fn spawn_webcam_worker(
    stop: Arc<AtomicBool>,
    on_status: impl Fn(CameraStatus) + Send + Sync + 'static,
    on_frame: impl Fn(WebcamFrame) + Send + 'static,
) -> std::thread::JoinHandle<()> {
    let on_status = Arc::new(on_status);
    std::thread::spawn(move || {
        on_status(CameraStatus::Starting);
        if run_native_loop(&stop, &*on_status, &on_frame) {
            on_status(CameraStatus::Off);
            return;
        }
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
            on_status(CameraStatus::Unavailable);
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
                "2",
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
) -> bool {
    win_cap::run(stop, on_status, on_frame)
}

#[cfg(target_os = "linux")]
fn run_native_loop(
    stop: &AtomicBool,
    on_status: &dyn Fn(CameraStatus),
    on_frame: &dyn Fn(WebcamFrame),
) -> bool {
    linux_cap::run(stop, on_status, on_frame)
}

#[cfg(not(any(target_os = "windows", target_os = "linux")))]
fn run_native_loop(
    _stop: &AtomicBool,
    _on_status: &dyn Fn(CameraStatus),
    _on_frame: &dyn Fn(WebcamFrame),
) -> bool {
    false
}

#[cfg(target_os = "windows")]
mod win_cap {
    use super::{CameraStatus, WebcamFrame, yuyv_to_rgb};
    use libloading::Library;
    use parking_lot::Mutex;
    use std::ffi::c_void;
    use std::sync::atomic::{AtomicBool, Ordering};
    use std::time::{Duration, Instant};

    type Hwnd = *mut c_void;

    #[repr(C)]
    struct Msg {
        hwnd: Hwnd,
        message: u32,
        w_param: usize,
        l_param: isize,
        time: u32,
        pt_x: i32,
        pt_y: i32,
        l_private: u32,
    }

    #[repr(C)]
    struct VideoHdr {
        lp_data: *mut u8,
        dw_buffer_length: u32,
        dw_bytes_used: u32,
        dw_time_captured: u32,
        dw_user: usize,
        dw_flags: u32,
        dw_reserved: [usize; 4],
    }

    #[repr(C)]
    #[derive(Clone, Copy)]
    struct BitmapInfoHeader {
        bi_size: u32,
        bi_width: i32,
        bi_height: i32,
        bi_planes: u16,
        bi_bit_count: u16,
        bi_compression: u32,
        bi_size_image: u32,
        bi_x_pels_per_meter: i32,
        bi_y_pels_per_meter: i32,
        bi_clr_used: u32,
        bi_clr_important: u32,
    }

    const WM_CAP_START: u32 = 0x0400;
    const WM_CAP_SET_CALLBACK_FRAME: u32 = WM_CAP_START + 5;
    const WM_CAP_DRIVER_CONNECT: u32 = WM_CAP_START + 10;
    const WM_CAP_DRIVER_DISCONNECT: u32 = WM_CAP_START + 11;
    const WM_CAP_GET_VIDEOFORMAT: u32 = WM_CAP_START + 44;
    const WM_CAP_SET_VIDEOFORMAT: u32 = WM_CAP_START + 45;
    const WM_CAP_GRAB_FRAME_NOSTOP: u32 = WM_CAP_START + 61;

    static LATEST_RAW: Mutex<Option<Vec<u8>>> = Mutex::new(None);

    unsafe extern "system" fn frame_callback(_hwnd: Hwnd, hdr: *mut VideoHdr) -> isize {
        if hdr.is_null() {
            return 1;
        }
        let (ptr, len) = unsafe {
            let h = &*hdr;
            let len = (h.dw_bytes_used as usize).min(h.dw_buffer_length as usize);
            (h.lp_data, len)
        };
        if !ptr.is_null() && len > 0 && len <= 8 * 1024 * 1024 {
            let slice = unsafe { std::slice::from_raw_parts(ptr, len) };
            *LATEST_RAW.lock() = Some(slice.to_vec());
        }
        1
    }

    fn decode_vfw(raw: &[u8], hdr: &BitmapInfoHeader) -> Option<WebcamFrame> {
        let w = u32::try_from(hdr.bi_width).ok()?;
        let abs_h = hdr.bi_height.unsigned_abs();
        if w == 0 || abs_h == 0 {
            return None;
        }
        let top_down = hdr.bi_height < 0;
        let wi = w as usize;
        let hi = abs_h as usize;

        match hdr.bi_compression {
            0 if hdr.bi_bit_count == 24 => {
                let stride = (wi * 3 + 3) & !3;
                if raw.len() < stride.saturating_mul(hi) {
                    return None;
                }
                let mut rgb = Vec::with_capacity(wi * hi * 3);
                for dy in 0..hi {
                    let sy = if top_down { dy } else { hi - 1 - dy };
                    let row = &raw[sy * stride..sy * stride + wi * 3];
                    for bgr in row.chunks_exact(3) {
                        rgb.push(bgr[2]);
                        rgb.push(bgr[1]);
                        rgb.push(bgr[0]);
                    }
                }
                Some(WebcamFrame { width: w, height: abs_h, rgb })
            }
            0 if hdr.bi_bit_count == 32 => {
                let stride = wi * 4;
                if raw.len() < stride.saturating_mul(hi) {
                    return None;
                }
                let mut rgb = Vec::with_capacity(wi * hi * 3);
                for dy in 0..hi {
                    let sy = if top_down { dy } else { hi - 1 - dy };
                    let row = &raw[sy * stride..sy * stride + stride];
                    for bgra in row.chunks_exact(4) {
                        rgb.push(bgra[2]);
                        rgb.push(bgra[1]);
                        rgb.push(bgra[0]);
                    }
                }
                Some(WebcamFrame { width: w, height: abs_h, rgb })
            }
            // YUY2 fourcc
            0x3259_5559 => {
                let rgb = yuyv_to_rgb(raw, w, abs_h)?;
                Some(WebcamFrame { width: w, height: abs_h, rgb })
            }
            _ => None,
        }
    }

    pub(super) fn run(
        stop: &AtomicBool,
        on_status: &dyn Fn(CameraStatus),
        on_frame: &dyn Fn(WebcamFrame),
    ) -> bool {
        unsafe {
            let Ok(avicap) = Library::new("avicap32.dll") else {
                return false;
            };
            let Ok(user32) = Library::new("user32.dll") else {
                return false;
            };

            let Ok(cap_get_driver) = avicap.get::<unsafe extern "system" fn(u32, *mut u16, i32, *mut u16, i32) -> i32>(b"capGetDriverDescriptionW\0") else {
                return false;
            };
            let Ok(cap_create) = avicap.get::<unsafe extern "system" fn(*const u16, u32, i32, i32, i32, i32, Hwnd, i32) -> Hwnd>(b"capCreateCaptureWindowW\0") else {
                return false;
            };
            let Ok(send_msg) = user32.get::<unsafe extern "system" fn(Hwnd, u32, usize, isize) -> isize>(b"SendMessageW\0") else {
                return false;
            };
            let Ok(peek_msg) = user32.get::<unsafe extern "system" fn(*mut Msg, Hwnd, u32, u32, u32) -> i32>(b"PeekMessageW\0") else {
                return false;
            };
            let Ok(translate_msg) = user32.get::<unsafe extern "system" fn(*const Msg) -> i32>(b"TranslateMessage\0") else {
                return false;
            };
            let Ok(dispatch_msg) = user32.get::<unsafe extern "system" fn(*const Msg) -> isize>(b"DispatchMessageW\0") else {
                return false;
            };
            let Ok(destroy_wnd) = user32.get::<unsafe extern "system" fn(Hwnd) -> i32>(b"DestroyWindow\0") else {
                return false;
            };

            let mut name_buf = [0u16; 128];
            let mut ver_buf = [0u16; 128];
            let mut driver_idx: Option<usize> = None;
            for idx in 0..4usize {
                if cap_get_driver(idx as u32, name_buf.as_mut_ptr(), 128, ver_buf.as_mut_ptr(), 128) != 0 {
                    driver_idx = Some(idx);
                    break;
                }
            }
            let Some(idx) = driver_idx else {
                return false;
            };

            let title: Vec<u16> = "MindReaderCam\0".encode_utf16().collect();
            let hwnd = cap_create(title.as_ptr(), 0, 0, 0, 160, 120, std::ptr::null_mut(), 0);
            if hwnd.is_null() {
                return false;
            }

            if send_msg(hwnd, WM_CAP_DRIVER_CONNECT, idx, 0) == 0 {
                destroy_wnd(hwnd);
                return false;
            }

            // Ask driver for compact 160x120 24-bit BGR if accepted, then inspect actual format.
            let desired = BitmapInfoHeader {
                bi_size: std::mem::size_of::<BitmapInfoHeader>() as u32,
                bi_width: 160,
                bi_height: 120,
                bi_planes: 1,
                bi_bit_count: 24,
                bi_compression: 0,
                bi_size_image: 160 * 120 * 3,
                bi_x_pels_per_meter: 0,
                bi_y_pels_per_meter: 0,
                bi_clr_used: 0,
                bi_clr_important: 0,
            };
            let _ = send_msg(
                hwnd,
                WM_CAP_SET_VIDEOFORMAT,
                std::mem::size_of::<BitmapInfoHeader>(),
                (&desired as *const BitmapInfoHeader) as isize,
            );

            let fmt_bytes = send_msg(hwnd, WM_CAP_GET_VIDEOFORMAT, 0, 0).max(0) as usize;
            let mut fmt_buf = vec![0u8; fmt_bytes.max(std::mem::size_of::<BitmapInfoHeader>())];
            let _ = send_msg(hwnd, WM_CAP_GET_VIDEOFORMAT, fmt_buf.len(), fmt_buf.as_mut_ptr() as isize);
            let hdr = std::ptr::read_unaligned(fmt_buf.as_ptr() as *const BitmapInfoHeader);

            *LATEST_RAW.lock() = None;
            send_msg(hwnd, WM_CAP_SET_CALLBACK_FRAME, 0, frame_callback as *const () as isize);

            let mut msg = std::mem::zeroed::<Msg>();
            let mut got_decodable = false;
            let mut failed_grabs = 0u32;

            while !stop.load(Ordering::Relaxed) {
                let tick_start = Instant::now();
                let grabbed = send_msg(hwnd, WM_CAP_GRAB_FRAME_NOSTOP, 0, 0);
                while peek_msg(&mut msg, hwnd, 0, 0, 1) != 0 {
                    translate_msg(&msg);
                    dispatch_msg(&msg);
                }

                let raw = LATEST_RAW.lock().take();
                if let Some(bytes) = raw {
                    if let Some(frame) = decode_vfw(&bytes, &hdr) {
                        if !got_decodable {
                            got_decodable = true;
                            on_status(CameraStatus::Live);
                        }
                        failed_grabs = 0;
                        on_frame(frame);
                    } else if !got_decodable {
                        // Driver delivers compressed/unknown pixel format (e.g. MJPG) -> fall back cleanly to ffmpeg.
                        break;
                    }
                } else if grabbed == 0 || !got_decodable {
                    failed_grabs += 1;
                    if !got_decodable && failed_grabs >= 4 {
                        break;
                    }
                }

                while !stop.load(Ordering::Relaxed) && tick_start.elapsed() < Duration::from_millis(500) {
                    std::thread::sleep(Duration::from_millis(50));
                }
            }

            send_msg(hwnd, WM_CAP_SET_CALLBACK_FRAME, 0, 0);
            send_msg(hwnd, WM_CAP_DRIVER_DISCONNECT, 0, 0);
            destroy_wnd(hwnd);
            *LATEST_RAW.lock() = None;
            got_decodable || stop.load(Ordering::Relaxed)
        }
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
    ) -> bool {
        let yuyv = u32::from_le_bytes(*b"YUYV");
        for dev in ["/dev/video0", "/dev/video1", "/dev/video2"] {
            if stop.load(Ordering::Relaxed) {
                return true;
            }
            let Ok(mut file) = OpenOptions::new().read(true).write(true).open(dev) else {
                continue;
            };
            let mut fmt: V4l2Format = unsafe { std::mem::zeroed() };
            fmt.type_ = V4L2_BUF_TYPE_VIDEO_CAPTURE;
            fmt.pix.width = 160;
            fmt.pix.height = 120;
            fmt.pix.pixelformat = yuyv;
            fmt.pix.field = 1; // V4L2_FIELD_NONE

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
                while !stop.load(Ordering::Relaxed) && tick_start.elapsed() < Duration::from_millis(500) {
                    std::thread::sleep(Duration::from_millis(50));
                }
            }
            if got_any || stop.load(Ordering::Relaxed) {
                return true;
            }
        }
        false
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
        // Textured face patch inside center cone with skin pixels + dark eye features.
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
