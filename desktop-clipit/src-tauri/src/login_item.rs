//! "Open at login" through Apple's `SMAppService` (macOS 13+). It works in the App Store sandbox
//! and lists the app under System Settings > General > Login Items, where people can also turn
//! it off. Off until someone turns it on. Other systems report `None` and the setting is hidden.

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

#[cfg(not(target_os = "macos"))]
mod imp {
    pub fn get() -> Option<bool> {
        None
    }

    pub fn set(_enabled: bool) -> bool {
        false
    }
}

pub use imp::{get, set};
