//! "Open at login" through Apple's `SMAppService` (macOS 13+). It works in the App Store sandbox
//! and lists the app under System Settings > General > Login Items, where people can also turn
//! it off. Off until someone turns it on.
//!
//! On Windows it works in the Microsoft Store build only, through the startup task declared in
//! windows-store/AppxManifest.xml. People can also turn that off in Settings > Apps > Startup, and
//! once they do, only they can turn it back on there. The .exe/.msi builds and Linux report `None`
//! and the setting is hidden.

#[cfg(target_os = "macos")]
mod imp {
    use objc2::msg_send;
    use objc2::runtime::{AnyClass, AnyObject};

    #[link(name = "ServiceManagement", kind = "framework")]
    extern "C" {}

    /// `SMAppServiceStatusEnabled`
    const ENABLED: isize = 1;

    fn service() -> Option<*mut AnyObject> {
        let class = AnyClass::get(c"SMAppService")?; // missing before macOS 13
        let service: *mut AnyObject = unsafe { msg_send![class, mainAppService] };
        (!service.is_null()).then_some(service)
    }

    pub fn get() -> Option<bool> {
        let service = service()?;
        let status: isize = unsafe { msg_send![service, status] };
        Some(status == ENABLED)
    }

    pub fn set(enabled: bool) -> bool {
        let Some(service) = service() else { return false };
        let error: *mut *mut AnyObject = std::ptr::null_mut();
        unsafe {
            if enabled {
                msg_send![service, registerAndReturnError: error]
            } else {
                msg_send![service, unregisterAndReturnError: error]
            }
        }
    }
}

#[cfg(target_os = "windows")]
mod imp {
    use windows::core::{Result, HSTRING};
    use windows::ApplicationModel::{Package, StartupTask, StartupTaskState};

    /// `TaskId` in windows-store/AppxManifest.xml.
    const TASK_ID: &str = "ClipwardStartup";

    fn is_on(state: StartupTaskState) -> bool {
        state == StartupTaskState::Enabled || state == StartupTaskState::EnabledByPolicy
    }

    /// Runs on its own thread: waiting for a WinRT call would block the window's thread.
    fn with_task<T: Send + 'static>(f: impl FnOnce(StartupTask) -> Result<T> + Send + 'static) -> Option<T> {
        std::thread::spawn(move || {
            Package::Current()?; // fails outside the Store package
            f(StartupTask::GetAsync(&HSTRING::from(TASK_ID))?.join()?)
        })
        .join()
        .ok()?
        .ok()
    }

    pub fn get() -> Option<bool> {
        with_task(|task| Ok(is_on(task.State()?)))
    }

    pub fn set(enabled: bool) -> bool {
        with_task(move |task| {
            if enabled {
                return Ok(is_on(task.RequestEnableAsync()?.join()?));
            }
            task.Disable()?;
            Ok(!is_on(task.State()?))
        })
        .unwrap_or(false)
    }
}

#[cfg(not(any(target_os = "macos", target_os = "windows")))]
mod imp {
    pub fn get() -> Option<bool> {
        None
    }

    pub fn set(_enabled: bool) -> bool {
        false
    }
}

pub use imp::{get, set};
