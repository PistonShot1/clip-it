//! Menu bar (macOS) / system tray (Windows, Linux) icon and the panel window it opens.
//!
//! The main window is a frameless panel that drops down under the menu bar icon on macOS and
//! pops up above the tray on Windows, wherever the taskbar is. It hides when it loses focus,
//! on Esc, or on a second click of the icon. Sync keeps running while it is hidden.

use std::sync::Mutex;
use std::time::{Duration, Instant};

use tauri::image::Image;
use tauri::menu::{Menu, MenuItem, PredefinedMenuItem};
use tauri::tray::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent};
use tauri::{AppHandle, Emitter, Manager, Rect, WebviewWindow, WindowEvent};

const TRAY_ID: &str = "main";
/// Gap between the icon (or screen edge) and the panel, in logical pixels.
const GAP: f64 = 6.0;

/// When the panel last hid because it lost focus. Clicking the icon while the panel is open
/// first blurs it (which hides it), then delivers the click; without this the click would
/// immediately show it again.
struct LastBlurHide(Mutex<Option<Instant>>);

pub fn setup(app: &AppHandle) -> tauri::Result<()> {
    app.manage(LastBlurHide(Mutex::new(None)));

    #[cfg(target_os = "macos")]
    app.set_activation_policy(tauri::ActivationPolicy::Accessory)?;

    let window = main_window(app).expect("main window is declared in tauri.conf.json");
    #[cfg(target_os = "macos")]
    round_corners(&window);

    let handle = app.clone();
    window.on_window_event(move |event| match event {
        WindowEvent::Focused(false) => {
            if let Some(w) = main_window(&handle) {
                // Keep it open while the developer tools have focus.
                #[cfg(debug_assertions)]
                if w.is_devtools_open() {
                    return;
                }
                let _ = w.hide();
                *handle.state::<LastBlurHide>().0.lock().unwrap() = Some(Instant::now());
            }
        }
        WindowEvent::CloseRequested { api, .. } => {
            // ⌘W / Alt+F4 hide the panel; Quit is in the icon's menu.
            api.prevent_close();
            if let Some(w) = main_window(&handle) {
                let _ = w.hide();
            }
        }
        _ => {}
    });

    // Not the product name: Windows and Linux installers keep the old one, so that an
    // update replaces the installed app instead of adding a second copy (tauri.*.conf.json).
    let name = "Clipward";
    let open = MenuItem::with_id(app, "open", format!("Open {name}"), true, None::<&str>)?;
    let settings = MenuItem::with_id(app, "settings", "Settings…", true, Some("CmdOrCtrl+,"))?;
    let quit = MenuItem::with_id(app, "quit", format!("Quit {name}"), true, Some("CmdOrCtrl+Q"))?;
    let menu = Menu::with_items(app, &[&open, &settings, &PredefinedMenuItem::separator(app)?, &quit])?;

    let builder = TrayIconBuilder::with_id(TRAY_ID);
    // macOS: monochrome template image that follows the menu bar's light/dark appearance.
    #[cfg(target_os = "macos")]
    let builder = builder.icon_templated(Image::from_bytes(include_bytes!("../icons/tray-template.png"))?);
    #[cfg(not(target_os = "macos"))]
    let builder = builder.icon(Image::from_bytes(include_bytes!("../icons/32x32.png"))?);

    let tray = builder
        .tooltip(&name)
        .menu(&menu)
        // Left click toggles the panel; right click (and Ctrl-click on macOS) opens the menu.
        .show_menu_on_left_click(false)
        .on_menu_event(|app, event| match event.id.as_ref() {
            "open" => show(app, None),
            "settings" => {
                show(app, None);
                let _ = app.emit("open-settings", ());
            }
            "quit" => app.exit(0),
            _ => {}
        })
        .on_tray_icon_event(|tray, event| {
            if let TrayIconEvent::Click {
                button: MouseButton::Left,
                button_state: MouseButtonState::Up,
                rect,
                ..
            } = event
            {
                toggle(tray.app_handle(), rect);
            }
        })
        .build(app)?;

    // On launch there's no Dock icon or taskbar button, so show where the app lives. The icon
    // has no position until the menu bar / tray has laid it out, so wait a moment.
    let handle = app.clone();
    std::thread::spawn(move || {
        std::thread::sleep(Duration::from_millis(400));
        let h = handle.clone();
        let _ = handle.run_on_main_thread(move || {
            let rect = h.tray_by_id(TRAY_ID).and_then(|t| t.rect().ok().flatten());
            show(&h, rect);
        });
    });
    let _ = tray;
    Ok(())
}

fn main_window(app: &AppHandle) -> Option<WebviewWindow> {
    app.get_webview_window("main")
}

fn toggle(app: &AppHandle, icon: Rect) {
    let Some(w) = main_window(app) else { return };
    if w.is_visible().unwrap_or(false) {
        let _ = w.hide();
        return;
    }
    let just_hid = app
        .state::<LastBlurHide>()
        .0
        .lock()
        .unwrap()
        .is_some_and(|t| t.elapsed() < Duration::from_millis(300));
    if !just_hid {
        show(app, Some(icon));
    }
}

/// Shows the panel next to the tray icon, or (if no icon position is given) where it last was
/// next to the icon, falling back to the centre of the screen.
pub fn show(app: &AppHandle, icon: Option<Rect>) {
    let Some(w) = main_window(app) else { return };
    let icon = icon.or_else(|| app.tray_by_id(TRAY_ID).and_then(|t| t.rect().ok().flatten()));
    match icon {
        Some(rect) => place_near(&w, rect),
        None => {
            let _ = w.center();
        }
    }
    let _ = w.show();
    let _ = w.unminimize();
    let _ = w.set_focus();
}

pub fn hide(app: &AppHandle) {
    if let Some(w) = main_window(app) {
        let _ = w.hide();
    }
}

/// Puts the panel under the icon when the icon is in the top half of its screen (the macOS
/// menu bar, a top taskbar) and above it otherwise (a bottom taskbar), centred on the icon and
/// kept inside the screen's work area, which also keeps it clear of a left or right taskbar.
fn place_near(w: &WebviewWindow, icon: Rect) {
    let scale = w.scale_factor().unwrap_or(1.0);
    let pos = icon.position.to_physical::<f64>(scale);
    let size = icon.size.to_physical::<f64>(scale);
    let (cx, cy) = (pos.x + size.width / 2.0, pos.y + size.height / 2.0);

    // Find the icon's screen ourselves: each monitor's physical rect uses that monitor's own
    // scale on macOS, which is also how the tray reports the icon's rect.
    let monitors = w.available_monitors().unwrap_or_default();
    let monitor = monitors
        .iter()
        .find(|m| {
            let (p, s) = (m.position(), m.size());
            cx >= p.x as f64 && cx < p.x as f64 + s.width as f64 && cy >= p.y as f64 && cy < p.y as f64 + s.height as f64
        })
        .cloned()
        .or_else(|| w.primary_monitor().ok().flatten());
    let Some(monitor) = monitor else {
        let _ = w.center();
        return;
    };
    let m_scale = monitor.scale_factor();
    let area = monitor.work_area();
    let (ax, ay) = (area.position.x as f64, area.position.y as f64);
    let (aw, ah) = (area.size.width as f64, area.size.height as f64);

    // The panel's size on the target monitor (it keeps its logical size across monitors).
    let outer = w.outer_size().map(|s| (s.width as f64, s.height as f64)).unwrap_or((400.0, 600.0));
    let (pw, ph) = (outer.0 / scale * m_scale, outer.1 / scale * m_scale);
    let gap = GAP * m_scale;

    let screen_mid = monitor.position().y as f64 + monitor.size().height as f64 / 2.0;
    let y = if cy < screen_mid { pos.y + size.height + gap } else { pos.y - ph - gap };
    let x = cx - pw / 2.0;

    let x = x.clamp(ax + gap, (ax + aw - pw - gap).max(ax + gap));
    let y = y.clamp(ay + gap / 2.0, (ay + ah - ph - gap).max(ay));
    // macOS places windows in points, which are global across screens with different scales;
    // Windows uses physical pixels, which are.
    #[cfg(target_os = "macos")]
    let _ = w.set_position(tauri::LogicalPosition::new(x / m_scale, y / m_scale));
    #[cfg(not(target_os = "macos"))]
    let _ = w.set_position(tauri::PhysicalPosition::new(x.round() as i32, y.round() as i32));
}

/// Rounds the borderless panel's corners like a menu bar popover. Uses only public AppKit and
/// Core Animation API (layer corner mask on the content view, clear window background), so it
/// doesn't need Tauri's `macOSPrivateApi`, which the Mac App Store rejects.
#[cfg(target_os = "macos")]
fn round_corners(w: &WebviewWindow) {
    use objc2::runtime::AnyObject;
    use objc2::{class, msg_send};

    let Ok(ns_window) = w.ns_window() else { return };
    let ns_window = ns_window as *mut AnyObject;
    if ns_window.is_null() {
        return;
    }
    // Called from `setup`, which runs on the main thread.
    unsafe {
        let win = &*ns_window;
        let clear: *mut AnyObject = msg_send![class!(NSColor), clearColor];
        let _: () = msg_send![win, setOpaque: false];
        let _: () = msg_send![win, setBackgroundColor: clear];
        let _: () = msg_send![win, setHasShadow: true];
        let view: *mut AnyObject = msg_send![win, contentView];
        if view.is_null() {
            return;
        }
        let _: () = msg_send![view, setWantsLayer: true];
        let layer: *mut AnyObject = msg_send![view, layer];
        if !layer.is_null() {
            let _: () = msg_send![layer, setCornerRadius: 12.0f64];
            let _: () = msg_send![layer, setMasksToBounds: true];
        }
        let _: () = msg_send![win, invalidateShadow];
    }
}
