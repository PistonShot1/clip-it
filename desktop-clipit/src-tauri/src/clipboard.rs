//! Clipboard watcher. Desktop OSes allow background clipboard reads, so we
//! check for changes every 500 ms on a dedicated thread (arboard's Clipboard is
//! kept on one thread, which is what it prefers on Linux/X11).
//!
//! On macOS and Windows we first ask the OS for the clipboard's change counter
//! (`NSPasteboard.changeCount` / `GetClipboardSequenceNumber`), which does not
//! read the contents. The text itself is only read when that counter moves.
//! This matters on macOS, which shows a privacy alert when an app reads the
//! pasteboard without user interaction: with polling reads the alert would be
//! triggered constantly; with the counter it is only triggered when the user
//! actually copied something (and "Always Allow" silences it for good).

use std::{
    sync::{atomic::Ordering, mpsc::{Receiver, RecvTimeoutError}, Arc},
    time::Duration,
};

use crate::engine::Engine;

pub enum ClipCmd {
    /// Write text received from a peer to the local clipboard.
    Set(String),
    /// Read the clipboard now and send it, even if it hasn't changed.
    SendNow,
}

/// The same wording as the iPhone app.
pub fn sent_message(devices: usize) -> String {
    match devices {
        0 => "No paired device connected".into(),
        1 => "Sent to 1 device".into(),
        n => format!("Sent to {n} devices"),
    }
}

/// A number that changes whenever the system clipboard changes, without reading
/// its contents. `None` where the OS has no such counter (Linux): the watcher
/// then falls back to reading the text on every tick.
#[cfg(target_os = "macos")]
fn change_token() -> Option<i64> {
    use objc2_app_kit::NSPasteboard;
    #[allow(unused_unsafe)]
    let count = unsafe { NSPasteboard::generalPasteboard().changeCount() };
    Some(count as i64)
}

#[cfg(target_os = "windows")]
fn change_token() -> Option<i64> {
    #[link(name = "user32")]
    extern "system" {
        fn GetClipboardSequenceNumber() -> u32;
    }
    // 0 means the window station has no clipboard access: treat as unknown.
    match unsafe { GetClipboardSequenceNumber() } {
        0 => None,
        n => Some(n as i64),
    }
}

#[cfg(not(any(target_os = "macos", target_os = "windows")))]
fn change_token() -> Option<i64> {
    None
}

pub fn spawn(engine: Arc<Engine>, rx: Receiver<ClipCmd>) {
    std::thread::Builder::new()
        .name("clipboard".into())
        .spawn(move || {
            let mut cb = match arboard::Clipboard::new() {
                Ok(cb) => cb,
                Err(e) => {
                    eprintln!("[clipit] clipboard unavailable: {e}");
                    return;
                }
            };
            // Don't send whatever was already on the clipboard at launch, and don't
            // read it either: a read at launch would trigger the macOS alert.
            let mut last_token = change_token();
            let mut last = if last_token.is_some() { String::new() } else { cb.get_text().unwrap_or_default() };

            loop {
                match rx.recv_timeout(Duration::from_millis(500)) {
                    Ok(ClipCmd::Set(text)) => {
                        last = text.clone(); // echo prevention
                        if let Err(e) = cb.set_text(text) {
                            eprintln!("[clipit] set clipboard failed: {e}");
                        }
                        // Our own write bumps the counter; don't treat it as a new copy.
                        last_token = change_token();
                    }
                    Ok(ClipCmd::SendNow) => {
                        // User pressed "Send now": an explicit, user-initiated read.
                        last_token = change_token();
                        match cb.get_text() {
                            Ok(text) if !text.is_empty() => {
                                last = text.clone();
                                engine.notice(&sent_message(engine.broadcast(text, "app")));
                            }
                            _ => engine.notice("Clipboard is empty"),
                        }
                    }
                    Err(RecvTimeoutError::Timeout) => {}
                    Err(RecvTimeoutError::Disconnected) => break,
                }

                let token = change_token();
                if token.is_some() && token == last_token {
                    continue; // nothing changed: don't touch the contents
                }
                last_token = token;

                let auto_send = engine.auto_send.load(Ordering::Relaxed);
                // With a change counter and auto-send off, there's no reason to read at all.
                if token.is_some() && !auto_send {
                    continue;
                }
                if let Ok(text) = cb.get_text() {
                    if !text.is_empty() && text != last {
                        last = text.clone();
                        if auto_send {
                            engine.broadcast(text, "auto");
                        }
                    }
                }
            }
        })
        .expect("spawn clipboard thread");
}
