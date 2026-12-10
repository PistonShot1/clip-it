fn main() {
    // Analytics config is read with option_env! (src/analytics.rs): rebuild when it changes.
    println!("cargo:rerun-if-env-changed=CLIPWARD_GA_MEASUREMENT_ID");
    println!("cargo:rerun-if-env-changed=CLIPWARD_GA_API_SECRET");
    tauri_build::build()
}
