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
const MB_YESNOCANCEL: u32 = 0x0000_0003;
const MB_ICONINFORMATION: u32 = 0x0000_0040;
const MB_ICONQUESTION: u32 = 0x0000_0020;
const MB_ICONERROR: u32 = 0x0000_0010;
const IDYES: i32 = 6;
const IDNO: i32 = 7;

#[cfg(windows)]
#[link(name = "user32")]
extern "system" {
    fn MessageBoxW(hwnd: *mut core::ffi::c_void, text: *const u16, caption: *const u16, utype: u32) -> i32;
}

#[cfg(windows)]
#[link(name = "kernel32")]
extern "system" {
    fn GetUserDefaultUILanguage() -> u16;
}

fn is_italian() -> bool {
    #[cfg(windows)]
    {
        let lang_id = unsafe { GetUserDefaultUILanguage() };
        return (lang_id & 0x03FF) == 0x0010;
    }
    #[cfg(not(windows))]
    {
        false
    }
}

fn tr<'a>(it: &'a str, en: &'a str) -> &'a str {
    if is_italian() { it } else { en }
}

fn show_message_box(title: &str, message: &str, flags: u32) -> i32 {
    #[cfg(windows)]
    {
        let t: Vec<u16> = OsStr::new(title).encode_wide().chain(once(0)).collect();
        let m: Vec<u16> = OsStr::new(message).encode_wide().chain(once(0)).collect();
        unsafe { MessageBoxW(std::ptr::null_mut(), m.as_ptr(), t.as_ptr(), flags) }
    }
    #[cfg(not(windows))]
    {
        let _ = (title, message, flags);
        IDYES
    }
}

fn show_popup(title: &str, message: &str, is_error: bool) {
    let flags = MB_OK | if is_error { MB_ICONERROR } else { MB_ICONINFORMATION };
    show_message_box(title, message, flags);
}

fn install_dir() -> Result<PathBuf, String> {
    let local_app_data = env::var("LOCALAPPDATA")
        .map_err(|_| tr("Variabile LOCALAPPDATA non trovata.", "LOCALAPPDATA environment variable not found.").to_string())?;
    Ok(PathBuf::from(local_app_data).join("ChessRPC"))
}

fn is_already_installed() -> bool {
    install_dir()
        .map(|d| d.join("server").join("index.js").exists() || d.join("chess-rpc-companion.exe").exists())
        .unwrap_or(false)
}

fn startup_shortcut_path() -> Result<PathBuf, String> {
    let app_data = env::var("APPDATA")
        .map_err(|_| tr("Variabile APPDATA non trovata.", "APPDATA environment variable not found.").to_string())?;
    Ok(PathBuf::from(app_data)
        .join("Microsoft")
        .join("Windows")
        .join("Start Menu")
        .join("Programs")
        .join("Startup")
        .join("ChessRPC.lnk"))
}

fn source_dir() -> Result<PathBuf, String> {
    let exe = env::current_exe().map_err(|e| format!("{}: {}", tr("Impossibile leggere percorso setup", "Cannot read setup path"), e))?;
    exe.parent()
        .map(|p| p.to_path_buf())
        .ok_or_else(|| tr("Percorso setup non valido.", "Invalid setup path.").to_string())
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
        "{} {}: {}",
        tr("Errore copia", "Failed to copy"),
        src.display(),
        last_err.map(|e| e.to_string()).unwrap_or_default()
    ))
}

fn copy_dir_all(src: &Path, dst: &Path) -> Result<(), String> {
    fs::create_dir_all(dst).map_err(|e| format!("{}: {}", dst.display(), e))?;
    let entries = fs::read_dir(src).map_err(|e| format!("{}: {}", src.display(), e))?;
    for entry in entries {
        let entry = entry.map_err(|e| e.to_string())?;
        let ty = entry.file_type().map_err(|e| e.to_string())?;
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
        .map_err(|e| format!("reg.exe: {}", e))?;

    if status.success() {
        Ok(())
    } else {
        Err(tr(
            "Impossibile configurare l'avvio automatico.",
            "Could not register Windows startup entry.",
        ).to_string())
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
    stop_existing_services();
    remove_run_key();
    remove_legacy_artifacts();

    let dir = install_dir()?;
    if dir.exists() {
        fs::remove_dir_all(&dir)
            .map_err(|e| format!("{}: {}", tr("Impossibile rimuovere la cartella", "Could not remove folder"), e))?;
    }
    Ok(())
}

fn run_install() -> Result<(), String> {
    let src = source_dir()?;
    let src_app = src.join("app");
    if !src_app.join("server").join("index.js").exists() {
        return Err(tr(
            "Cartella 'app' non trovata accanto al setup. Estrai tutto il file ZIP prima di avviare ChessRPC-Setup.exe.",
            "Folder 'app' was not found next to the setup. Extract the entire ZIP file before running ChessRPC-Setup.exe.",
        ).to_string());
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
                tr(
                    "Node.js non trovato sul PC. Scaricalo da https://nodejs.org/ e poi riapri ChessRPC-Setup.exe.",
                    "Node.js was not found on this PC. Download it from https://nodejs.org/ and run ChessRPC-Setup.exe again.",
                ).to_string()
            })?
        }
    };
    let conhost = conhost_exe();

    let dest = install_dir()?;
    let entry_script = dest.join("server").join("index.js");

    stop_existing_services();
    remove_legacy_artifacts();

    let legacy_exe = dest.join("chess-rpc-companion.exe");
    if legacy_exe.exists() {
        let _ = fs::remove_file(&legacy_exe);
    }

    copy_dir_all(&src_app, &dest)?;
    register_run_key(&conhost, &node, &entry_script)?;

    Command::new(&conhost)
        .args([
            "--headless",
            &node.display().to_string(),
            &entry_script.display().to_string(),
        ])
        .current_dir(&dest)
        .creation_flags(CREATE_NO_WINDOW)
        .spawn()
        .map_err(|e| format!("{}: {}", tr("Errore avvio servizio", "Failed to start service"), e))?;

    let _ = wait_for_port(48291, 3000);
    Ok(())
}

fn main() {
    let args: Vec<String> = env::args().collect();
    let silent = args.iter().any(|a| a == "--silent" || a == "-s");
    let force_uninstall = args.iter().any(|a| a == "--uninstall");

    let mut is_uninstall = force_uninstall;
    let mut is_update = false;

    if !force_uninstall && !silent && is_already_installed() {
        let choice = show_message_box(
            "Chess Discord RPC",
            tr(
                "Chess Discord RPC è già installato su questo PC.\n\n• Premi Sì per aggiornare l'app\n• Premi No per disinstallarla\n• Premi Annulla per uscire",
                "Chess Discord RPC is already installed on this PC.\n\n• Click Yes to update the app\n• Click No to uninstall it\n• Click Cancel to exit",
            ),
            MB_YESNOCANCEL | MB_ICONQUESTION,
        );
        match choice {
            IDYES => is_update = true,
            IDNO => is_uninstall = true,
            _ => return,
        }
    }

    let res = if is_uninstall {
        run_uninstall()
    } else {
        run_install()
    };

    match res {
        Ok(()) => {
            if !silent {
                let msg = if is_uninstall {
                    tr(
                        "Chess Discord RPC è stato rimosso dal PC.",
                        "Chess Discord RPC has been uninstalled.",
                    )
                } else if is_update {
                    tr(
                        "Chess Discord RPC è stato aggiornato e riavviato!",
                        "Chess Discord RPC has been updated and restarted!",
                    )
                } else {
                    tr(
                        "Chess Discord RPC è stato installato e avviato!\n\nSi avvierà automaticamente ad ogni accensione del PC.\nOra ti basta aggiungere l'estensione nel browser.",
                        "Chess Discord RPC is installed and running!\n\nIt will start automatically with Windows.\nNow add the extension to your browser.",
                    )
                };
                show_popup("Chess Discord RPC", msg, false);
            }
        }
        Err(e) => {
            eprintln!("ERROR: {}", e);
            if !silent {
                show_popup(tr("Errore - Chess Discord RPC", "Error - Chess Discord RPC"), &e, true);
            }
            std::process::exit(1);
        }
    }
}
