#![cfg_attr(all(windows, not(debug_assertions)), windows_subsystem = "windows")]

mod formatter;

use discord_rich_presence::{activity, DiscordIpc, DiscordIpcClient};
use formatter::{build_activity, FormattedActivity, PresencePayload};
use serde::Deserialize;
use std::env;
use std::fs::{self, OpenOptions};
use std::io::{Read, Write};
use std::path::PathBuf;
use std::sync::{Arc, Mutex};
use std::thread;
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};
use tiny_http::{Header, Method, Response, Server, StatusCode};

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
struct FileConfig {
    client_id: Option<String>,
    port: Option<u16>,
    stale_timeout_ms: Option<u64>,
    language: Option<String>,
    show_buttons: Option<bool>,
}

#[derive(Debug, Clone)]
struct AppConfig {
    client_id: String,
    port: u16,
    stale_timeout_ms: u64,
    language: String,
    show_buttons: bool,
}

struct SharedState {
    discord_connected: bool,
    last_seen_instant: Option<Instant>,
    last_seen_unix_ms: u64,
    current_payload: Option<PresencePayload>,
    current_activity: Option<FormattedActivity>,
    dirty: bool,
    clear_requested: bool,
}

fn now_unix_ms() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as u64)
        .unwrap_or(0)
}

fn log(msg: &str) {
    println!("[ChessRPC] {}", msg);
    if let Ok(local_app_data) = env::var("LOCALAPPDATA") {
        let log_dir = PathBuf::from(local_app_data).join("ChessRPC");
        let _ = fs::create_dir_all(&log_dir);
        let log_path = log_dir.join("chess-rpc.log");
        if let Ok(mut f) = OpenOptions::new().create(true).append(true).open(log_path) {
            let _ = writeln!(f, "[{}] {}", now_unix_ms(), msg);
        }
    }
}

fn find_config_path() -> Option<PathBuf> {
    let candidates = [
        PathBuf::from("config.json"),
        PathBuf::from("../config.json"),
        env::current_exe()
            .ok()
            .and_then(|p| p.parent().map(|d| d.join("config.json")))
            .unwrap_or_default(),
        env::current_exe()
            .ok()
            .and_then(|p| p.parent().and_then(|d| d.parent()).and_then(|d| d.parent()).map(|d| d.join("config.json")))
            .unwrap_or_default(),
    ];
    candidates.into_iter().find(|p| !p.as_os_str().is_empty() && p.exists())
}

fn load_config() -> AppConfig {
    let file_cfg: FileConfig = find_config_path()
        .and_then(|p| fs::read_to_string(p).ok())
        .and_then(|s| serde_json::from_str(&s).ok())
        .unwrap_or(FileConfig {
            client_id: None,
            port: None,
            stale_timeout_ms: None,
            language: None,
            show_buttons: None,
        });

    let cli_client_id = env::args()
        .find(|a| a.starts_with("--client-id="))
        .and_then(|a| a.split_once('=').map(|(_, v)| v.to_string()));

    let client_id = env::var("DISCORD_CLIENT_ID")
        .ok()
        .filter(|s| !s.is_empty())
        .or(cli_client_id)
        .or(file_cfg.client_id)
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| "1577430814134894652".to_string());

    let port = env::var("CHESS_RPC_PORT")
        .ok()
        .and_then(|s| s.parse().ok())
        .or(file_cfg.port)
        .unwrap_or(48291);

    AppConfig {
        client_id,
        port,
        stale_timeout_ms: file_cfg.stale_timeout_ms.unwrap_or(20000),
        language: file_cfg.language.unwrap_or_else(|| "it".to_string()),
        show_buttons: file_cfg.show_buttons.unwrap_or(true),
    }
}

fn apply_discord_activity(client: &mut DiscordIpcClient, act: &FormattedActivity) -> Result<(), String> {
    let mut builder = activity::Activity::new()
        .details(&act.details)
        .state(&act.state);

    let mut assets = activity::Assets::new()
        .large_image(&act.large_image_key)
        .large_text(&act.large_image_text);

    if let (Some(sk), Some(st)) = (act.small_image_key.as_deref(), act.small_image_text.as_deref()) {
        assets = assets.small_image(sk).small_text(st);
    }
    builder = builder.assets(assets);

    if let Some(ts) = act.start_timestamp {
        builder = builder.timestamps(activity::Timestamps::new().start(ts));
    }

    if let (Some(lbl), Some(url)) = (act.button_label.as_deref(), act.button_url.as_deref()) {
        builder = builder.buttons(vec![activity::Button::new(lbl, url)]);
    }

    client.set_activity(builder).map_err(|e| e.to_string())
}

fn run_discord_worker(config: AppConfig, shared: Arc<Mutex<SharedState>>) {
    let mut client: Option<DiscordIpcClient> = None;
    let mut last_reconnect_attempt = Instant::now() - Duration::from_secs(30);

    loop {
        thread::sleep(Duration::from_millis(250));

        if client.is_none() && last_reconnect_attempt.elapsed() >= Duration::from_secs(5) {
            last_reconnect_attempt = Instant::now();
            match DiscordIpcClient::new(&config.client_id) {
                Ok(mut c) => match c.connect() {
                    Ok(()) => {
                        log(&format!("Connesso a Discord (Client ID: {})", config.client_id));
                        let mut st = shared.lock().unwrap();
                        st.discord_connected = true;
                        if st.current_activity.is_some() {
                            st.dirty = true;
                        }
                        client = Some(c);
                    }
                    Err(e) => {
                        log(&format!("In attesa di Discord ({}). Riprovo tra 5s...", e));
                    }
                },
                Err(e) => {
                    log(&format!("Errore creazione client Discord: {}", e));
                }
            }
        }

        let (should_clear, pending_activity) = {
            let mut st = shared.lock().unwrap();
            if let Some(last) = st.last_seen_instant {
                if last.elapsed() > Duration::from_millis(config.stale_timeout_ms) {
                    log("Nessun aggiornamento recente dal browser: rimuovo Rich Presence.");
                    st.last_seen_instant = None;
                    st.last_seen_unix_ms = 0;
                    st.current_payload = None;
                    st.current_activity = None;
                    st.dirty = false;
                    st.clear_requested = true;
                }
            }

            let clear = st.clear_requested;
            st.clear_requested = false;

            let act = if st.dirty {
                st.dirty = false;
                st.current_activity.clone()
            } else {
                None
            };
            (clear, act)
        };

        if let Some(c) = client.as_mut() {
            if should_clear {
                if let Err(e) = c.clear_activity() {
                    log(&format!("Disconnesso da Discord durante clear ({}).", e));
                    let _ = c.close();
                    client = None;
                    shared.lock().unwrap().discord_connected = false;
                    continue;
                }
            } else if let Some(act) = pending_activity {
                if let Err(e) = apply_discord_activity(c, &act) {
                    log(&format!("Errore invio Rich Presence ({}). Riconnessione...", e));
                    let _ = c.close();
                    client = None;
                    let mut st = shared.lock().unwrap();
                    st.discord_connected = false;
                    st.dirty = true;
                }
            }
        }
    }
}

fn cors_headers() -> Vec<Header> {
    vec![
        Header::from_bytes(&b"Content-Type"[..], &b"application/json; charset=utf-8"[..]).unwrap(),
        Header::from_bytes(&b"Access-Control-Allow-Origin"[..], &b"*"[..]).unwrap(),
        Header::from_bytes(&b"Access-Control-Allow-Methods"[..], &b"GET, POST, OPTIONS"[..]).unwrap(),
        Header::from_bytes(&b"Access-Control-Allow-Headers"[..], &b"Content-Type"[..]).unwrap(),
    ]
}

fn send_json(request: tiny_http::Request, status: u16, body: serde_json::Value) {
    let mut resp = Response::from_string(body.to_string()).with_status_code(StatusCode(status));
    for h in cors_headers() {
        resp.add_header(h);
    }
    let _ = request.respond(resp);
}

fn main() {
    let config = load_config();
    let shared = Arc::new(Mutex::new(SharedState {
        discord_connected: false,
        last_seen_instant: None,
        last_seen_unix_ms: 0,
        current_payload: None,
        current_activity: None,
        dirty: false,
        clear_requested: false,
    }));

    let worker_cfg = config.clone();
    let worker_shared = Arc::clone(&shared);
    thread::spawn(move || run_discord_worker(worker_cfg, worker_shared));

    let addr = format!("127.0.0.1:{}", config.port);
    let server = match Server::http(&addr) {
        Ok(s) => s,
        Err(e) => {
            log(&format!(
                "Impossibile avviare su http://{} ({}). Probabilmente è già in esecuzione.",
                addr, e
            ));
            return;
        }
    };
    log(&format!("Companion Rust avviato su http://{}", addr));
    log(&format!("Client ID attivo: {}", config.client_id));

    for mut request in server.incoming_requests() {
        if *request.method() == Method::Options {
            let mut resp = Response::empty(StatusCode(204));
            for h in cors_headers() {
                resp.add_header(h);
            }
            let _ = request.respond(resp);
            continue;
        }

        let url = request.url().split('?').next().unwrap_or("/");

        match (request.method(), url) {
            (&Method::Get, "/health") => {
                let st = shared.lock().unwrap();
                send_json(
                    request,
                    200,
                    serde_json::json!({
                        "ok": true,
                        "hasClientId": !config.client_id.is_empty(),
                        "discordConnected": st.discord_connected,
                        "lastSeenAt": st.last_seen_unix_ms,
                        "currentPayload": st.current_payload,
                        "currentActivity": st.current_activity,
                    }),
                );
            }
            (&Method::Post, "/presence") => {
                let mut body = String::new();
                if request.as_reader().take(64 * 1024).read_to_string(&mut body).is_err() {
                    send_json(request, 400, serde_json::json!({ "ok": false, "error": "Invalid body" }));
                    continue;
                }

                let payload: PresencePayload = match serde_json::from_str(&body) {
                    Ok(p) => p,
                    Err(e) => {
                        send_json(
                            request,
                            400,
                            serde_json::json!({ "ok": false, "error": format!("Invalid JSON: {}", e) }),
                        );
                        continue;
                    }
                };

                let activity = build_activity(&payload, &config.language, config.show_buttons);

                let (connected, changed) = {
                    let mut st = shared.lock().unwrap();
                    let changed = st.current_activity.as_ref() != Some(&activity);
                    st.last_seen_instant = Some(Instant::now());
                    st.last_seen_unix_ms = now_unix_ms();
                    st.current_payload = Some(payload.clone());
                    if changed {
                        st.current_activity = Some(activity.clone());
                        st.dirty = true;
                        st.clear_requested = false;
                    }
                    (st.discord_connected, changed)
                };

                if changed {
                    log(&format!("[{}] {} — {}", payload.site, activity.details, activity.state));
                }

                send_json(
                    request,
                    200,
                    serde_json::json!({
                        "ok": true,
                        "discordConnected": connected,
                        "activity": activity,
                    }),
                );
            }
            (&Method::Post, "/clear") => {
                {
                    let mut st = shared.lock().unwrap();
                    st.last_seen_instant = None;
                    st.last_seen_unix_ms = 0;
                    st.current_payload = None;
                    st.current_activity = None;
                    st.dirty = false;
                    st.clear_requested = true;
                }
                log("Rich Presence rimosso.");
                send_json(request, 200, serde_json::json!({ "ok": true }));
            }
            _ => {
                send_json(request, 404, serde_json::json!({ "ok": false, "error": "Not found" }));
            }
        }
    }
}
