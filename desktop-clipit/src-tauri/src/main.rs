// Prevents an extra console window on Windows in release builds.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod clipboard;
mod crypto;
mod engine;
mod protocol;
mod store;

use std::sync::{atomic::Ordering, mpsc, Arc};

use engine::{Engine, UiState};
use tauri::{Manager, State};

#[tauri::command]
fn get_state(engine: State<'_, Arc<Engine>>) -> UiState {
    engine.snapshot()
}

#[tauri::command]
fn accept_pair(engine: State<'_, Arc<Engine>>, conn_id: u64) {
    engine.accept_pair(conn_id);
}

#[tauri::command]
fn reject_pair(engine: State<'_, Arc<Engine>>, conn_id: u64) {
    engine.reject_pair(conn_id);
}

#[tauri::command]
fn forget_device(engine: State<'_, Arc<Engine>>, peer_id: String) {
    engine.forget_device(&peer_id);
}

#[tauri::command]
fn send_clipboard_now(engine: State<'_, Arc<Engine>>) {
    engine.request_send_now();
}

#[tauri::command]
fn set_auto_send(engine: State<'_, Arc<Engine>>, enabled: bool) {
    engine.auto_send.store(enabled, Ordering::Relaxed);
    engine.emit();
}

fn main() {
    tauri::Builder::default()
        .setup(|app| {
            let data_dir = app.path().app_data_dir()?;
            let (store, identity) = store::Store::load(data_dir);
            let (clip_tx, clip_rx) = mpsc::channel();
            let engine = Engine::new(app.handle().clone(), store, identity, clip_tx);
            app.manage(engine.clone());
            clipboard::spawn(engine.clone(), clip_rx);
            engine.start();
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            get_state,
            accept_pair,
            reject_pair,
            forget_device,
            send_clipboard_now,
            set_auto_send
        ])
        .run(tauri::generate_context!())
        .expect("error while running Clip It");
}
