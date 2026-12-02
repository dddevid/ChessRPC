fn main() {
    if std::env::var_os("CARGO_CFG_WINDOWS").is_some() {
        let mut res = winresource::WindowsResource::new();
        res.set_icon("../assets/icon.ico");
        res.set("ProductName", "Chess Discord RPC");
        res.set("FileDescription", "Chess Discord Rich Presence Companion");
        res.set("CompanyName", "devid");
        res.set("LegalCopyright", "© devid");
        let _ = res.compile();
    }
}
