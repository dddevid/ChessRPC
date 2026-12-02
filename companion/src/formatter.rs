use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct PresencePayload {
    pub site: String,
    pub site_name: Option<String>,
    pub activity: String,
    pub mode: Option<String>,
    pub opponent: Option<String>,
    pub opponent_rating: Option<String>,
    pub player_color: Option<String>,
    pub player_rating: Option<String>,
    pub white_player: Option<String>,
    pub black_player: Option<String>,
    pub perspective: Option<String>,
    pub material_diff: Option<i32>,
    pub result: Option<String>,
    pub rating: Option<String>,
    pub score: Option<String>,
    pub study_name: Option<String>,
    pub url: Option<String>,
    pub started_at: Option<i64>,
    pub lang: Option<String>,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct FormattedActivity {
    pub details: String,
    pub state: String,
    pub large_image_key: String,
    pub large_image_text: String,
    pub small_image_key: Option<String>,
    pub small_image_text: Option<String>,
    pub start_timestamp: Option<i64>,
    pub button_label: Option<String>,
    pub button_url: Option<String>,
}

fn site_label(site: &str, fallback: Option<&str>) -> String {
    match site {
        "lichess" => "Lichess.org".to_string(),
        "chesscom" => "Chess.com".to_string(),
        "chesstempo" => "Chesstempo".to_string(),
        "pychess" => "PyChess".to_string(),
        "chess24" => "Chess24".to_string(),
        _ => fallback.unwrap_or("Chess").to_string(),
    }
}

const ICON_LICHESS: &str = "https://raw.githubusercontent.com/lichess-org/lila/master/public/apple-touch-icon.png";
const ICON_CHESSCOM: &str = "https://www.chess.com/bundles/web/favicons/android-chrome-512x512.png";
const ICON_WHITE_KING: &str = "https://images.chesscomfiles.com/chess-themes/pieces/neo/150/wk.png";
const ICON_BLACK_KING: &str = "https://images.chesscomfiles.com/chess-themes/pieces/neo/150/bk.png";
const ICON_CHESS_FALLBACK: &str = "https://images.chesscomfiles.com/chess-themes/pieces/neo/150/wq.png";

fn site_asset(site: &str) -> &'static str {
    match site {
        "lichess" => ICON_LICHESS,
        "chesscom" | "chess24" => ICON_CHESSCOM,
        _ => ICON_CHESS_FALLBACK,
    }
}

fn mode_label<'a>(mode: &'a str, lang: &str) -> &'a str {
    match (lang, mode) {
        ("en", "bullet") => "Bullet",
        ("en", "blitz") => "Blitz",
        ("en", "rapid") => "Rapid",
        ("en", "classical") => "Classical",
        ("en", "daily") => "Daily",
        ("en", "puzzle") => "Puzzles",
        ("en", "analysis") => "Analysis",
        ("en", "game") => "Game",
        (_, "bullet") => "Bullet",
        (_, "blitz") => "Blitz",
        (_, "rapid") => "Rapid",
        (_, "classical") => "Classica",
        (_, "daily") => "Giornaliera",
        (_, "puzzle") => "Puzzle",
        (_, "analysis") => "Analisi",
        (_, "game") => "Partita",
        _ => mode,
    }
}

pub fn format_material_status(diff: Option<i32>, lang: &str) -> Option<String> {
    let d = diff?;
    if lang == "en" {
        if d > 0 {
            Some(format!("Winning (+{})", d))
        } else if d < 0 {
            Some(format!("Losing ({})", d))
        } else {
            Some("Equal (0)".to_string())
        }
    } else if d > 0 {
        Some(format!("In vantaggio (+{})", d))
    } else if d < 0 {
        Some(format!("In svantaggio ({})", d))
    } else {
        Some("Pari (0)".to_string())
    }
}

fn clamp_text(s: &str, max: usize) -> String {
    let trimmed = s.trim();
    if trimmed.chars().count() <= max {
        return trimmed.to_string();
    }
    let mut out: String = trimmed.chars().take(max.saturating_sub(3)).collect();
    out.push_str("...");
    out
}

pub fn build_activity(payload: &PresencePayload, default_lang: &str, show_buttons: bool) -> FormattedActivity {
    let lang = payload.lang.as_deref().unwrap_or(default_lang);
    let is_en = lang == "en";
    let site_name = site_label(&payload.site, payload.site_name.as_deref());
    let mode_lbl = payload.mode.as_deref().map(|m| mode_label(m, lang));

    let mut details = String::new();
    let mut state_parts: Vec<String> = Vec::new();

    match payload.activity.as_str() {
        "playing" => {
            let opp_str = payload.opponent.as_deref().filter(|s| !s.is_empty()).map(|opp| {
                if let Some(r) = payload.opponent_rating.as_deref().filter(|s| !s.is_empty()) {
                    format!("{} ({})", opp, r)
                } else {
                    opp.to_string()
                }
            });

            details = match (is_en, opp_str) {
                (true, Some(o)) => format!("Playing vs {}", o),
                (true, None) => "In a game".to_string(),
                (false, Some(o)) => format!("In partita vs {}", o),
                (false, None) => "In partita".to_string(),
            };

            if let Some(m) = mode_lbl {
                details = format!("{} • {}", m, details);
            }

            if let Some(res) = payload.result.as_deref() {
                match (is_en, res) {
                    (true, "win") => state_parts.push("Game Won".to_string()),
                    (true, "loss") => state_parts.push("Game Lost".to_string()),
                    (true, "draw") => state_parts.push("Draw".to_string()),
                    (false, "win") => state_parts.push("Partita Vinta".to_string()),
                    (false, "loss") => state_parts.push("Partita Persa".to_string()),
                    (false, "draw") => state_parts.push("Patta".to_string()),
                    _ => {}
                }
            }

            if let Some(mat) = format_material_status(payload.material_diff, lang) {
                state_parts.push(mat);
            }

            if let Some(color) = payload.player_color.as_deref() {
                let c = match (is_en, color) {
                    (true, "black") => "Black",
                    (true, _) => "White",
                    (false, "black") => "Nero",
                    (false, _) => "Bianco",
                };
                state_parts.push(c.to_string());
            }
        }
        "spectating" => {
            details = match (
                is_en,
                payload.white_player.as_deref().filter(|s| !s.is_empty()),
                payload.black_player.as_deref().filter(|s| !s.is_empty()),
            ) {
                (true, Some(w), Some(b)) => format!("Spectating: {} vs {}", w, b),
                (false, Some(w), Some(b)) => format!("Spectate: {} vs {}", w, b),
                (true, _, _) => "Spectating a game".to_string(),
                (false, _, _) => "Sta guardando (Spectate)".to_string(),
            };

            if let Some(m) = mode_lbl {
                details = format!("{} • {}", m, details);
            }

            if let Some(mat) = format_material_status(payload.material_diff, lang) {
                let pov = match (is_en, payload.perspective.as_deref()) {
                    (true, Some("black")) => "Black",
                    (true, _) => "White",
                    (false, Some("black")) => "Nero",
                    (false, _) => "Bianco",
                };
                state_parts.push(format!("{}: {}", pov, mat));
            } else {
                state_parts.push(site_name.clone());
            }
        }
        "puzzle_rush" => {
            details = "Puzzle Rush".to_string();
            if let Some(score) = payload.score.as_deref().filter(|s| !s.is_empty()) {
                state_parts.push(format!("Score: {}", score));
            } else if let Some(rating) = payload.rating.as_deref().filter(|s| !s.is_empty()) {
                state_parts.push(format!("Rating: {}", rating));
            }
        }
        "puzzles" => {
            details = if is_en { "Solving Puzzles" } else { "Risolvendo Puzzle" }.to_string();
            if let Some(rating) = payload.rating.as_deref().filter(|s| !s.is_empty()) {
                state_parts.push(format!("Rating: {}", rating));
            }
        }
        "analysis" => {
            details = if is_en { "Analyzing a game" } else { "Analizzando una partita" }.to_string();
            if let Some(mat) = format_material_status(payload.material_diff, lang) {
                state_parts.push(mat);
            }
        }
        "study" => {
            let base = if is_en { "In a Study" } else { "In uno Studio" };
            details = match payload.study_name.as_deref().filter(|s| !s.is_empty()) {
                Some(name) => format!("{}: {}", base, name),
                None => base.to_string(),
            };
            if let Some(mat) = format_material_status(payload.material_diff, lang) {
                state_parts.push(mat);
            }
        }
        _ => {
            details = if is_en {
                format!("Browsing {}", site_name)
            } else {
                format!("Navigando su {}", site_name)
            };
        }
    }

    let state = if state_parts.is_empty() {
        site_name.clone()
    } else {
        state_parts.join(" | ")
    };

    let large_image_text = match payload.player_rating.as_deref().filter(|s| !s.is_empty()) {
        Some(r) => format!("{} ({})", site_name, r),
        None => site_name.clone(),
    };

    let (small_image_key, small_image_text) = match payload.activity.as_str() {
        "spectating" => (
            Some(ICON_CHESS_FALLBACK.to_string()),
            Some(if is_en { "Spectating" } else { "Spectate" }.to_string()),
        ),
        "playing" => {
            let key = match payload.player_color.as_deref() {
                Some("black") => ICON_BLACK_KING,
                _ => ICON_WHITE_KING,
            }
            .to_string();
            let txt = match (is_en, payload.player_color.as_deref()) {
                (true, Some("black")) => "Black",
                (true, _) => "White",
                (false, Some("black")) => "Nero",
                (false, _) => "Bianco",
            };
            (Some(key), Some(txt.to_string()))
        }
        _ => (None, None),
    };

    let start_timestamp = if matches!(payload.activity.as_str(), "playing" | "spectating") {
        payload.started_at.map(|ms| if ms > 1_000_000_000_000 { ms / 1000 } else { ms })
    } else {
        None
    };

    let (button_label, button_url) = if show_buttons {
        if let Some(url) = payload.url.as_deref().filter(|u| u.starts_with("http://") || u.starts_with("https://")) {
            let lbl = if payload.activity == "spectating" {
                if is_en { "Watch game".to_string() } else { "Guarda partita".to_string() }
            } else if is_en {
                format!("Open {}", site_name)
            } else {
                format!("Apri {}", site_name)
            };
            (Some(clamp_text(&lbl, 32)), Some(url.to_string()))
        } else {
            (None, None)
        }
    } else {
        (None, None)
    };

    FormattedActivity {
        details: clamp_text(&details, 128),
        state: clamp_text(&state, 128),
        large_image_key: site_asset(&payload.site).to_string(),
        large_image_text: clamp_text(&large_image_text, 128),
        small_image_key,
        small_image_text,
        start_timestamp,
        button_label,
        button_url,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn base_payload(site: &str, activity: &str) -> PresencePayload {
        PresencePayload {
            site: site.to_string(),
            site_name: None,
            activity: activity.to_string(),
            mode: None,
            opponent: None,
            opponent_rating: None,
            player_color: None,
            player_rating: None,
            white_player: None,
            black_player: None,
            perspective: None,
            material_diff: None,
            result: None,
            rating: None,
            score: None,
            study_name: None,
            url: None,
            started_at: None,
            lang: Some("it".to_string()),
        }
    }

    #[test]
    fn formats_material_status_it_and_en() {
        assert_eq!(format_material_status(Some(1), "it").as_deref(), Some("In vantaggio (+1)"));
        assert_eq!(format_material_status(Some(-3), "it").as_deref(), Some("In svantaggio (-3)"));
        assert_eq!(format_material_status(Some(0), "it").as_deref(), Some("Pari (0)"));
        assert_eq!(format_material_status(Some(2), "en").as_deref(), Some("Winning (+2)"));
        assert_eq!(format_material_status(Some(-1), "en").as_deref(), Some("Losing (-1)"));
        assert_eq!(format_material_status(None, "it"), None);
    }

    #[test]
    fn formats_playing_with_advantage() {
        let mut p = base_payload("lichess", "playing");
        p.mode = Some("blitz".to_string());
        p.opponent = Some("MagnusCarlsen".to_string());
        p.opponent_rating = Some("2850".to_string());
        p.player_color = Some("white".to_string());
        p.material_diff = Some(1);
        p.started_at = Some(1_700_000_000_000);
        p.url = Some("https://lichess.org/abcdefgh".to_string());

        let act = build_activity(&p, "it", true);
        assert_eq!(act.details, "Blitz • In partita vs MagnusCarlsen (2850)");
        assert_eq!(act.state, "In vantaggio (+1) | Bianco");
        assert_eq!(act.large_image_key, ICON_LICHESS);
        assert_eq!(act.small_image_key.as_deref(), Some(ICON_WHITE_KING));
        assert_eq!(act.start_timestamp, Some(1_700_000_000));
        assert_eq!(act.button_label.as_deref(), Some("Apri Lichess.org"));
    }

    #[test]
    fn formats_spectating() {
        let mut p = base_payload("chesscom", "spectating");
        p.mode = Some("rapid".to_string());
        p.white_player = Some("PlayerA".to_string());
        p.black_player = Some("PlayerB".to_string());
        p.perspective = Some("white".to_string());
        p.material_diff = Some(-2);

        let act = build_activity(&p, "it", true);
        assert_eq!(act.details, "Rapid • Spectate: PlayerA vs PlayerB");
        assert_eq!(act.state, "Bianco: In svantaggio (-2)");
        assert_eq!(act.small_image_key.as_deref(), Some(ICON_CHESS_FALLBACK));
    }
}
