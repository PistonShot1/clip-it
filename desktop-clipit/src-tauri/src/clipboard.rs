//! Clipboard watcher. Desktop OSes allow background clipboard reads, so we
//! simply poll every 500 ms on a dedicated thread (arboard's Clipboard is
//! kept on one thread, which is what it prefers on Linux/X11).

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
            // Don't send whatever was already on the clipboard at launch.
            let mut last = cb.get_text().unwrap_or_default();

            loop {
                match rx.recv_timeout(Duration::from_millis(500)) {
                    Ok(ClipCmd::Set(text)) => {
                        last = text.clone(); // echo prevention
                        if let Err(e) = cb.set_text(text) {
                            eprintln!("[clipit] set clipboard failed: {e}");
                        }
                    }
                    Ok(ClipCmd::SendNow) => {
                        if let Ok(text) = cb.get_text() {
                            last = text.clone();
                            engine.broadcast(text);
                        }
                    }
                    Err(RecvTimeoutError::Timeout) => {}
                    Err(RecvTimeoutError::Disconnected) => break,
                }

                if let Ok(text) = cb.get_text() {
                    if !text.is_empty() && text != last {
                        last = text.clone();
                        if engine.auto_send.load(Ordering::Relaxed) {
                            engine.broadcast(text);
                        }
                    }
                }
            }
        })
        .expect("spawn clipboard thread");
}
