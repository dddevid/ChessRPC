use std::env;
use std::path::PathBuf;
use std::process::Command;

fn main() {
    println!("cargo:rerun-if-changed=../server/index.js");
    println!("cargo:rerun-if-changed=../server/formatter.js");
    println!("cargo:rerun-if-changed=../package.json");
    println!("cargo:rerun-if-changed=../config.json");
    println!("cargo:rerun-if-changed=../assets/icon.ico");

    let out_dir = PathBuf::from(env::var("OUT_DIR").unwrap());
    let app_zip = out_dir.join("app.zip");

    let ps = format!(
        "Add-Type -AssemblyName System.IO.Compression; \
         Add-Type -AssemblyName System.IO.Compression.FileSystem; \
         $outZip = '{}'; \
         if (Test-Path $outZip) {{ Remove-Item $outZip -Force }}; \
         $root = (Resolve-Path '..').Path; \
         $zip = [System.IO.Compression.ZipFile]::Open($outZip, [System.IO.Compression.ZipArchiveMode]::Create); \
         try {{ \
           foreach ($f in @('package.json','config.json','server\\index.js','server\\formatter.js')) {{ \
             $full = Join-Path $root $f; \
             [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $full, $f.Replace('\\','/'), [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null; \
           }}; \
           $nm = Join-Path $root 'node_modules'; \
           Get-ChildItem -Path $nm -Recurse -File | ForEach-Object {{ \
             $rel = $_.FullName.Substring($root.Length + 1).Replace('\\','/'); \
             [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $_.FullName, $rel, [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null; \
           }}; \
         }} finally {{ $zip.Dispose() }}",
        app_zip.display().to_string().replace('\'', "''")
    );

    let status = Command::new("powershell")
        .args(["-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", &ps])
        .status()
        .expect("Failed to run PowerShell to bundle app.zip");
    assert!(status.success(), "Failed to create embedded app.zip");

    if std::env::var_os("CARGO_CFG_WINDOWS").is_some() {
        let mut res = winresource::WindowsResource::new();
        res.set_icon("../assets/icon.ico");
        res.set("ProductName", "Chess Discord RPC Setup");
        res.set("FileDescription", "Installer for Chess Discord RPC");
        res.set("CompanyName", "devid");
        res.set("LegalCopyright", "© devid");
        let _ = res.compile();
    }
}
