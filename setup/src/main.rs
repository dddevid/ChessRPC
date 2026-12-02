#![cfg_attr(all(windows, not(debug_assertions)), windows_subsystem = "windows")]

use std::env;
use std::ffi::OsStr;
use std::fs;
use std::iter::once;
use std::net::{SocketAddr, TcpStream};
use std::os::windows::ffi::OsStrExt;
use std::os::windows::process::CommandExt;
use std::path::{Path, PathBuf};
use std::process::{Command, Stdio};
use std::thread;
use std::time::Duration;

const CREATE_NO_WINDOW: u32 = 0x0800_0000;
const MB_OK: u32 = 0x0000_0000;
const MB_ICONINFORMATION: u32 = 0x0000_0040;
const MB_ICONERROR: u32 = 0x0000_0010;

#[cfg(windows)]
#[link(name = "user32")]
extern "system" {
    fn MessageBoxW(hwnd: *mut core::ffi::c_void, text: *const u16, caption: *const u16, utype: u32) -> i32;
}

fn show_popup(title: &str, message: &str, is_error: bool) {
    #[cfg(windows)]
    {
        let t: Vec<u16> = OsStr::new(title).encode_wide().chain(once(0)).collect();
        let m: Vec<u16> = OsStr::new(message).encode_wide().chain(once(0)).collect();
        let flags = MB_OK | if is_error { MB_ICONERROR } else { MB_ICONINFORMATION };
        unsafe {
            MessageBoxW(std::ptr::null_mut(), m.as_ptr(), t.as_ptr(), flags);
        }
    }
}

fn install_dir() -> Result<PathBuf, String> {
    let local_app_data = env::var("LOCALAPPDATA")
        .map_err(|_| "Variabile LOCALAPPDATA non trovata".to_string())?;
    Ok(PathBuf::from(local_app_data).join("ChessRPC"))
}

fn startup_shortcut_path() -> Result<PathBuf, String> {
    let app_data = env::var("APPDATA")
        .map_err(|_| "Variabile APPDATA non trovata".to_string())?;
    Ok(PathBuf::from(app_data)
        .join("Microsoft")
        .join("Windows")
        .join("Start Menu")
        .join("Programs")
        .join("Startup")
        .join("ChessRPC.lnk"))
}

fn source_dir() -> Result<PathBuf, String> {
    let exe = env::current_exe().map_err(|e| format!("Impossibile leggere percorso setup: {}", e))?;
    exe.parent()
        .map(|p| p.to_path_buf())
        .ok_or_else(|| "Percorso setup non valido".to_string())
}

fn find_node_exe() -> Option<PathBuf> {
    if let Ok(out) = Command::new("where")
        .arg("node")
        .creation_flags(CREATE_NO_WINDOW)
        .output()
    {
        if out.status.success() {
            let text = String::from_utf8_lossy(&out.stdout);
            for line in text.lines() {
                let p = PathBuf::from(line.trim());
                if p.exists() {
                    return Some(p);
                }
            }
        }
    }

    let mut candidates = vec![
        PathBuf::from(r"C:\Program Files\nodejs\node.exe"),
        PathBuf::from(r"C:\Program Files (x86)\nodejs\node.exe"),
    ];
    if let Ok(local_app_data) = env::var("LOCALAPPDATA") {
        candidates.push(PathBuf::from(local_app_data).join("Programs").join("nodejs").join("node.exe"));
    }

    candidates.into_iter().find(|p| p.exists())
}

fn conhost_exe() -> PathBuf {
    let windir = env::var("WINDIR").unwrap_or_else(|_| r"C:\Windows".to_string());
    PathBuf::from(windir).join("System32").join("conhost.exe")
}

fn wait_for_port_free(port: u16, timeout_ms: u64) {
    let addr: SocketAddr = format!("127.0.0.1:{}", port).parse().unwrap();
    let attempts = (timeout_ms / 150).max(1);
    for _ in 0..attempts {
        if TcpStream::connect_timeout(&addr, Duration::from_millis(100)).is_err() {
            return;
        }
        thread::sleep(Duration::from_millis(150));
    }
}

fn stop_existing_services() {
    let _ = Command::new("taskkill")
        .args(["/F", "/IM", "chess-rpc-companion.exe"])
        .creation_flags(CREATE_NO_WINDOW)
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .status();

    let ps_kill = "\
        $pids = @(); \
        $pids += (Get-CimInstance Win32_Process -Filter \"Name = 'node.exe'\" -ErrorAction SilentlyContinue | Where-Object { $_.CommandLine -like '*ChessRPC*' }).ProcessId; \
        $pids += (Get-NetTCPConnection -LocalPort 48291 -State Listen -ErrorAction SilentlyContinue).OwningProcess; \
        $pids | Where-Object { $_ -and $_ -ne 0 } | Sort-Object -Unique | ForEach-Object { Stop-Process -Id $_ -Force -ErrorAction SilentlyContinue }";

    let _ = Command::new("powershell")
        .args(["-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", ps_kill])
        .creation_flags(CREATE_NO_WINDOW)
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .status();

    wait_for_port_free(48291, 2500);
    thread::sleep(Duration::from_millis(300));
}

fn copy_file_with_retry(src: &Path, dst: &Path) -> Result<(), String> {
    let mut last_err = None;
    for _ in 0..6 {
        match fs::copy(src, dst) {
            Ok(_) => return Ok(()),
            Err(e) => {
                last_err = Some(e);
                thread::sleep(Duration::from_millis(200));
            }
        }
    }
    Err(format!(
        "Errore copia {}: {}",
        src.display(),
        last_err.map(|e| e.to_string()).unwrap_or_default()
    ))
}

fn copy_dir_all(src: &Path, dst: &Path) -> Result<(), String> {
    fs::create_dir_all(dst).map_err(|e| format!("Errore creazione cartella {}: {}", dst.display(), e))?;
    let entries = fs::read_dir(src).map_err(|e| format!("Errore lettura {}: {}", src.display(), e))?;
    for entry in entries {
        let entry = entry.map_err(|e| format!("Errore voce directory: {}", e))?;
        let ty = entry.file_type().map_err(|e| format!("Errore tipo file: {}", e))?;
        let dst_path = dst.join(entry.file_name());
        if ty.is_dir() {
            copy_dir_all(&entry.path(), &dst_path)?;
        } else {
            copy_file_with_retry(&entry.path(), &dst_path)?;
        }
    }
    Ok(())
}

fn register_run_key(conhost: &Path, node: &Path, entry_script: &Path) -> Result<(), String> {
    let value = format!(
        "\"{}\" --headless \"{}\" \"{}\"",
        conhost.display(),
        node.display(),
        entry_script.display()
    );
    let status = Command::new("reg")
        .args([
            "add",
            r"HKCU\Software\Microsoft\Windows\CurrentVersion\Run",
            "/v",
            "ChessRPC",
            "/t",
            "REG_SZ",
            "/d",
            &value,
            "/f",
        ])
        .creation_flags(CREATE_NO_WINDOW)
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .status()
        .map_err(|e| format!("Errore esecuzione reg.exe: {}", e))?;

    if status.success() {
        Ok(())
    } else {
        Err("Impossibile registrare l'avvio automatico nel Registro di Windows".to_string())
    }
}

fn remove_run_key() {
    let _ = Command::new("reg")
        .args([
            "delete",
            r"HKCU\Software\Microsoft\Windows\CurrentVersion\Run",
            "/v",
            "ChessRPC",
            "/f",
        ])
        .creation_flags(CREATE_NO_WINDOW)
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .status();
}

fn remove_legacy_artifacts() {
    if let Ok(shortcut) = startup_shortcut_path() {
        if shortcut.exists() {
            let _ = fs::remove_file(shortcut);
        }
    }
    let _ = Command::new("powershell")
        .args([
            "-NoProfile",
            "-ExecutionPolicy",
            "Bypass",
            "-Command",
            "Unregister-ScheduledTask -TaskName 'ChessRPC' -Confirm:$false -ErrorAction SilentlyContinue",
        ])
        .creation_flags(CREATE_NO_WINDOW)
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .status();
}

fn wait_for_port(port: u16, timeout_ms: u64) -> bool {
    let addr: SocketAddr = format!("127.0.0.1:{}", port).parse().unwrap();
    let attempts = (timeout_ms / 150).max(1);
    for _ in 0..attempts {
        if TcpStream::connect_timeout(&addr, Duration::from_millis(150)).is_ok() {
            return true;
        }
        thread::sleep(Duration::from_millis(150));
    }
    false
}

fn run_uninstall() -> Result<(), String> {
    println!("=== Disinstallazione Chess Discord RPC ===");
    stop_existing_services();
    remove_run_key();
    remove_legacy_artifacts();
    println!("[OK] Avvio automatico rimosso.");

    let dir = install_dir()?;
    if dir.exists() {
        fs::remove_dir_all(&dir)
            .map_err(|e| format!("Impossibile rimuovere {}: {}", dir.display(), e))?;
        println!("[OK] Rimossa cartella {}", dir.display());
    }
    println!("Disinstallazione completata.");
    Ok(())
}

fn run_install() -> Result<(), String> {
    let src = source_dir()?;
    let src_app = src.join("app");
    if !src_app.join("server").join("index.js").exists() {
        return Err(format!(
            "Cartella 'app' non trovata accanto al setup: {}",
            src_app.display()
        ));
    }

    let node = match find_node_exe() {
        Some(p) => p,
        None => {
            let _ = Command::new("winget")
                .args([
                    "install",
                    "OpenJS.NodeJS.LTS",
                    "--silent",
                    "--accept-package-agreements",
                    "--accept-source-agreements",
                ])
                .creation_flags(CREATE_NO_WINDOW)
                .status();
            find_node_exe().ok_or_else(|| {
                "Node.js non trovato sul PC. Scaricalo da https://nodejs.org/ e poi riapri ChessRPC-Setup.exe."
                    .to_string()
            })?
        }
    };
    let conhost = conhost_exe();

    let dest = install_dir()?;
    let entry_script = dest.join("server").join("index.js");

    println!("=== Installazione Chess Discord RPC ===");
    println!("Cartella di destinazione: {}", dest.display());
    println!("Runtime rilevato: {}", node.display());

    stop_existing_services();
    remove_legacy_artifacts();

    let legacy_exe = dest.join("chess-rpc-companion.exe");
    if legacy_exe.exists() {
        let _ = fs::remove_file(&legacy_exe);
    }

    copy_dir_all(&src_app, &dest)?;
    println!("[OK] File copiati in {}", dest.display());

    register_run_key(&conhost, &node, &entry_script)?;
    println!("[OK] Avvio automatico configurato nel Registro di Windows (nessuna finestra visibile).");

    Command::new(&conhost)
        .args([
            "--headless",
            &node.display().to_string(),
            &entry_script.display().to_string(),
        ])
        .current_dir(&dest)
        .creation_flags(CREATE_NO_WINDOW)
        .spawn()
        .map_err(|e| format!("Errore avvio servizio: {}", e))?;

    if wait_for_port(48291, 3000) {
        println!("[OK] Servizio avviato e attivo su http://127.0.0.1:48291");
    } else {
        println!("[AVVISO] Servizio avviato, verifica il log in {}", dest.join("chess-rpc.log").display());
    }

    println!("[OK] Log salvati in: {}", dest.join("chess-rpc.log").display());
    println!("\nInstallazione completata!");
    Ok(())
}

fn main() {
    let args: Vec<String> = env::args().collect();
    let silent = args.iter().any(|a| a == "--silent" || a == "-s");
    let uninstall = args.iter().any(|a| a == "--uninstall");

    let res = if uninstall {
        run_uninstall()
    } else {
        run_install()
    };

    match res {
        Ok(()) => {
            if !silent {
                let msg = if uninstall {
                    "Chess Discord RPC è stato rimosso dal PC."
                } else {
                    "Chess Discord RPC è stato installato e avviato!\n\nSi avvierà automaticamente ad ogni accensione del PC.\nOra ti basta caricare l'estensione nel browser."
                };
                show_popup("Chess Discord RPC", msg, false);
            }
        }
        Err(e) => {
            eprintln!("ERRORE: {}", e);
            if !silent {
                show_popup("Errore - Chess Discord RPC", &e, true);
            }
            std::process::exit(1);
        }
    }
}
