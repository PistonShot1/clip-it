// Prevents an extra console window on Windows in release builds.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod analytics;
mod clipboard;
mod clipdb;
mod crypto;
mod engine;
mod login_item;
mod panel;
mod protocol;
mod store;

use std::sync::{mpsc, Arc};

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
fn pair_device(engine: State<'_, Arc<Engine>>, peer_id: String) {
    engine.pair_device(&peer_id);
}

#[tauri::command]
fn connect_device(engine: State<'_, Arc<Engine>>, peer_id: String) {
    engine.connect_device(&peer_id);
}

#[tauri::command]
fn disconnect_device(engine: State<'_, Arc<Engine>>, peer_id: String) {
    engine.disconnect_device(&peer_id);
}

#[tauri::command]
fn send_text(engine: State<'_, Arc<Engine>>, text: String) -> usize {
    let sent = engine.broadcast(text, "app");
    engine.notice(&clipboard::sent_message(sent));
    sent
}

#[tauri::command]
fn delete_clip(engine: State<'_, Arc<Engine>>, id: String) {
    engine.delete_clip(&id);
}

#[tauri::command]
fn clear_history(engine: State<'_, Arc<Engine>>) {
    engine.clear_history();
}

#[tauri::command]
fn copy_text(engine: State<'_, Arc<Engine>>, text: String) {
    engine.copy_locally(text);
}

#[tauri::command]
fn send_clipboard_now(engine: State<'_, Arc<Engine>>) {
    engine.request_send_now();
}

#[tauri::command]
fn set_auto_send(engine: State<'_, Arc<Engine>>, enabled: bool) {
    engine.set_auto_send(enabled);
    if let Some(a) = analytics::get() {
        a.auto_send_changed(enabled);
    }
}

#[tauri::command]
fn show_panel(app: tauri::AppHandle) {
    panel::show(&app, None);
}

#[tauri::command]
fn hide_panel(app: tauri::AppHandle) {
    panel::hide(&app);
}

#[tauri::command]
fn set_retention_days(engine: State<'_, Arc<Engine>>, days: u32) {
    engine.set_retention_days(days);
}

/// `None` where the system has no such setting.
#[tauri::command]
fn get_open_at_login() -> Option<bool> {
    login_item::get()
}

#[tauri::command]
fn set_open_at_login(enabled: bool) -> bool {
    login_item::set(enabled)
}

#[tauri::command]
fn get_analytics_enabled() -> bool {
    analytics::get().is_some_and(|a| a.is_enabled())
}

#[tauri::command]
fn set_analytics_enabled(enabled: bool) {
    if let Some(a) = analytics::get() {
        a.set_enabled(enabled);
    }
}

fn main() {
    let builder = tauri::Builder::default();
    // Must be the first plugin. Opening Clipward from the Start menu while it already runs (for
    // example since login) shows its panel; a second copy couldn't use the sync port anyway.
    #[cfg(target_os = "windows")]
    let builder = builder.plugin(tauri_plugin_single_instance::init(|app, _args, _cwd| panel::show(app, None)));

    builder
        .setup(|app| {
            let data_dir = app.path().app_data_dir()?;
            let clip_db = clipdb::ClipDb::open(&data_dir);
            analytics::init(data_dir.clone());
            let (store, identity) = store::Store::load(data_dir);
            let (clip_tx, clip_rx) = mpsc::channel();
            let engine = Engine::new(app.handle().clone(), store, clip_db, identity, clip_tx);
            app.manage(engine.clone());
            clipboard::spawn(engine.clone(), clip_rx);
            engine.start();
            panel::setup(app.handle())?;
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            get_state,
            accept_pair,
            reject_pair,
            forget_device,
            pair_device,
            connect_device,
            disconnect_device,
            send_clipboard_now,
            send_text,
            copy_text,
            delete_clip,
            clear_history,
            set_auto_send,
            set_retention_days,
            get_open_at_login,
            set_open_at_login,
            get_analytics_enabled,
            set_analytics_enabled,
            show_panel,
            hide_panel
        ])
        .build(tauri::generate_context!())
        .expect("error while building Clipward")
        .run(|_app, _event| {
            // Opening the app again while it runs (Finder, Launchpad, TestFlight) only activates
            // it. Show the panel: the menu bar icon may be hidden behind the notch.
            #[cfg(target_os = "macos")]
            if let tauri::RunEvent::Reopen { .. } = _event {
                panel::show(_app, None);
            }
        });
}
