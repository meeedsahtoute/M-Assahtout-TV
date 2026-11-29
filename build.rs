fn main() {
    // application icon (resource id 1 is what the window and taskbar use)
    #[cfg(windows)]
    {
        println!("cargo:rerun-if-changed=assets/m-assahtout-tv.rc");
        println!("cargo:rerun-if-changed=assets/m-assahtout-tv.ico");
        println!("cargo:rerun-if-changed=assets/accent");
        let _ = embed_resource::compile("assets/m-assahtout-tv.rc", embed_resource::NONE);
    }
}
