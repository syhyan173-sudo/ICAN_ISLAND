//! Logika murni Ican Soft Island (lihat docs/blueprint/10-rust-kotlin-integration.md).
//! Semua fungsi menerima dan mengembalikan JSON string agar batas Kotlin stabil
//! dan kegagalan parsing dapat di-fallback ke Kotlin tanpa panic.

use serde::Deserialize;
use serde_json::{json, Value};

uniffi::include_scaffolding!("island_core");

#[derive(Debug, Deserialize)]
struct RawMessage {
    #[serde(default)]
    sender: Option<String>,
    #[serde(default)]
    text: String,
    #[serde(default)]
    timestamp_ms: i64,
}

#[derive(Debug, Deserialize)]
struct RawNotificationInput {
    #[serde(default)]
    key: String,
    #[serde(default)]
    package_name: String,
    #[serde(default)]
    app_label: String,
    #[serde(default)]
    title: String,
    #[serde(default)]
    body: String,
    #[serde(default)]
    messages: Vec<RawMessage>,
    #[serde(default)]
    group_key: Option<String>,
    #[serde(default)]
    is_group_summary: bool,
    #[serde(default)]
    is_sensitive: bool,
    #[serde(default)]
    timestamp_ms: i64,
    #[serde(default = "default_max_preview_chars")]
    max_preview_chars: i64,
    #[serde(default = "default_max_messages")]
    max_messages: usize,
}

fn default_max_preview_chars() -> i64 {
    280
}

fn default_max_messages() -> usize {
    8
}

#[derive(Debug, Deserialize)]
struct ModeCandidate {
    #[serde(default)]
    kind: String,
    #[serde(default)]
    priority: i64,
    #[serde(default)]
    created_at_ms: i64,
    #[serde(default)]
    ttl_ms: i64,
    #[serde(default)]
    sticky: bool,
}

#[derive(Debug, Deserialize)]
struct ModeResolutionInput {
    #[serde(default)]
    candidates: Vec<ModeCandidate>,
    #[serde(default)]
    now_ms: i64,
    #[serde(default)]
    game_hidden: bool,
    #[serde(default)]
    overlay_visible: bool,
    #[serde(default)]
    expanded: bool,
}

#[derive(Debug, Deserialize)]
struct GamePolicyInput {
    #[serde(default)]
    foreground_pkg: Option<String>,
    #[serde(default)]
    screen_on: bool,
    #[serde(default)]
    mode: String,
    #[serde(default)]
    game_packages: Vec<String>,
    #[serde(default)]
    manual_visible: bool,
    #[serde(default)]
    candidate_pkg: Option<String>,
    #[serde(default)]
    candidate_since_ms: i64,
    #[serde(default)]
    now_ms: i64,
    #[serde(default)]
    currently_hidden_by_game: bool,
    #[serde(default = "default_debounce_ms")]
    debounce_ms: i64,
}

fn default_debounce_ms() -> i64 {
    700
}

fn fnv1a64_hex(value: &str) -> String {
    let mut hash: u64 = 0xcbf29ce484222325;
    for byte in value.as_bytes() {
        hash ^= *byte as u64;
        hash = hash.wrapping_mul(0x100000001b3);
    }
    format!("{hash:x}")
}

fn safe_take_chars(text: &str, max: usize) -> String {
    if text.chars().count() <= max {
        text.to_string()
    } else {
        text.chars().take(max).collect()
    }
}

fn non_blank(value: &str) -> Option<&str> {
    if value.trim().is_empty() {
        None
    } else {
        Some(value)
    }
}

pub fn condense_notification_json(input: String) -> String {
    let parsed: RawNotificationInput = match serde_json::from_str(&input) {
        Ok(v) => v,
        Err(_) => return "{}".to_string(),
    };
    let title_raw = if parsed.title.trim().is_empty() {
        parsed.app_label.as_str()
    } else {
        parsed.title.as_str()
    };
    let title = title_raw.trim().to_string();

    let messages: Vec<&RawMessage> = parsed
        .messages
        .iter()
        .rev()
        .take(parsed.max_messages.max(1))
        .collect::<Vec<_>>()
        .into_iter()
        .rev()
        .collect();

    let last_message = messages.last().map(|m| m.text.as_str());
    let raw: &str = last_message
        .and_then(non_blank)
        .or_else(|| non_blank(parsed.body.as_str()))
        .or(last_message)
        .unwrap_or("");
    let normalized: String = raw.split_whitespace().collect::<Vec<_>>().join(" ");
    let max = parsed.max_preview_chars.clamp(16, 2000) as usize;
    let preview = safe_take_chars(&normalized, max);
    let truncated = preview.chars().count() < normalized.chars().count();
    let count: i64 = if !messages.is_empty() {
        messages.len() as i64
    } else if !normalized.is_empty() {
        1
    } else {
        0
    };
    let signature = fnv1a64_hex(&format!(
        "{}|{}|{}|{}",
        parsed.key, parsed.timestamp_ms, title, preview
    ));
    let _ = (&parsed.package_name, &parsed.group_key, parsed.is_group_summary);

    json!({
        "signature": signature,
        "display_title": title,
        "preview": preview,
        "message_count": count,
        "is_sensitive": parsed.is_sensitive,
        "truncated": truncated
    })
    .to_string()
}

pub fn resolve_active_mode_json(input: String) -> String {
    let parsed: ModeResolutionInput = match serde_json::from_str(&input) {
        Ok(v) => v,
        Err(_) => return "{}".to_string(),
    };
    if parsed.game_hidden || !parsed.overlay_visible {
        return json!({
            "mode": Value::Null,
            "active_candidate_kind": Value::Null,
            "ttl_remaining_ms": 0
        })
        .to_string();
    }
    let now = parsed.now_ms;
    let mut best: Option<&ModeCandidate> = None;
    for c in &parsed.candidates {
        let valid = c.sticky || (c.ttl_ms > 0 && now - c.created_at_ms <= c.ttl_ms);
        if !valid {
            continue;
        }
        best = match best {
            None => Some(c),
            Some(b) => {
                let c_wins = c.priority > b.priority
                    || (c.priority == b.priority && c.created_at_ms > b.created_at_ms);
                if c_wins {
                    Some(c)
                } else {
                    Some(b)
                }
            }
        };
    }
    match best {
        None => json!({
            "mode": "COMPACT",
            "active_candidate_kind": "COMPACT",
            "ttl_remaining_ms": 0
        })
        .to_string(),
        Some(c) => {
            let remaining = if c.sticky {
                0
            } else {
                (c.created_at_ms + c.ttl_ms - now).max(0)
            };
            json!({
                "mode": c.kind,
                "active_candidate_kind": c.kind,
                "ttl_remaining_ms": remaining
            })
            .to_string()
        }
    }
}

pub fn evaluate_game_mode_json(input: String) -> String {
    let parsed: GamePolicyInput = match serde_json::from_str(&input) {
        Ok(v) => v,
        Err(_) => return "{}".to_string(),
    };
    let decision = evaluate_game_mode(&parsed);
    json!({
        "hide_island": decision.0,
        "should_poll": decision.1,
        "candidate_pkg": decision.2,
        "candidate_since_ms": decision.3,
        "currently_hidden_by_game": decision.4
    })
    .to_string()
}

fn evaluate_game_mode(input: &GamePolicyInput) -> (bool, bool, Option<String>, i64, bool) {
    if input.mode == "ALWAYS_SHOW" || input.mode == "MANUAL" {
        return (false, false, None, 0, false);
    }
    if !input.screen_on {
        return (
            input.currently_hidden_by_game,
            false,
            input.candidate_pkg.clone(),
            input.candidate_since_ms,
            input.currently_hidden_by_game,
        );
    }
    let fg = match input.foreground_pkg.as_deref() {
        Some(v) if !v.is_empty() => v,
        _ => {
            return (
                input.currently_hidden_by_game,
                true,
                input.candidate_pkg.clone(),
                input.candidate_since_ms,
                input.currently_hidden_by_game,
            );
        }
    };
    let is_game = input.game_packages.iter().any(|p| p == fg);
    if is_game {
        return (true, true, None, 0, true);
    }
    if input.currently_hidden_by_game {
        let elapsed = if input.candidate_pkg.as_deref() == Some(fg) && input.candidate_since_ms > 0 {
            Some(input.now_ms - input.candidate_since_ms)
        } else {
            None
        };
        return match elapsed {
            Some(e) if e >= input.debounce_ms => (false, true, None, 0, false),
            Some(_) => (
                true,
                true,
                Some(fg.to_string()),
                input.candidate_since_ms,
                true,
            ),
            None => (true, true, Some(fg.to_string()), input.now_ms, true),
        };
    }
    if input.candidate_pkg.as_deref() == Some(fg) && input.candidate_since_ms > 0 {
        if input.now_ms - input.candidate_since_ms >= input.debounce_ms {
            (false, true, None, 0, false)
        } else {
            (
                false,
                true,
                Some(fg.to_string()),
                input.candidate_since_ms,
                false,
            )
        }
    } else {
        (false, true, Some(fg.to_string()), input.now_ms, false)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn condense_uses_last_message_and_truncates() {
        let input = json!({
            "key": "k1",
            "app_label": "WhatsApp",
            "title": "",
            "body": "",
            "messages": [
                {"sender": "A", "text": "halo", "timestamp_ms": 1},
                {"sender": "A", "text": "pesan   terakhir yang sangat panjang", "timestamp_ms": 2}
            ],
            "timestamp_ms": 10,
            "max_preview_chars": 8
        })
        .to_string();
        let out: Value = serde_json::from_str(&condense_notification_json(input)).unwrap();
        assert_eq!(out["display_title"], "WhatsApp");
        assert_eq!(out["preview"], "pesan terakhir y");
        assert_eq!(out["message_count"], 2);
        assert_eq!(out["truncated"], true);
    }

    #[test]
    fn resolve_picks_highest_priority_and_respects_ttl() {
        let input = json!({
            "candidates": [
                {"kind": "VOLUME", "priority": 80, "created_at_ms": 1000, "ttl_ms": 1800, "sticky": false},
                {"kind": "NOTIFICATION", "priority": 60, "created_at_ms": 2000, "ttl_ms": 6000, "sticky": false}
            ],
            "now_ms": 2500,
            "game_hidden": false,
            "overlay_visible": true,
            "expanded": false
        })
        .to_string();
        let out: Value = serde_json::from_str(&resolve_active_mode_json(input)).unwrap();
        assert_eq!(out["mode"], "VOLUME");
        assert_eq!(out["ttl_remaining_ms"], 300);
    }

    #[test]
    fn game_mode_debounces_exit() {
        let base = json!({
            "foreground_pkg": "com.whatsapp",
            "screen_on": true,
            "mode": "HIDE_AUTO",
            "game_packages": ["com.game"],
            "candidate_pkg": "com.game",
            "candidate_since_ms": 1000,
            "now_ms": 1500,
            "currently_hidden_by_game": true,
            "debounce_ms": 700
        });
        let hidden: Value = serde_json::from_str(&evaluate_game_mode_json(base.to_string())).unwrap();
        assert_eq!(hidden["hide_island"], true);

        let later = json!({
            "foreground_pkg": "com.whatsapp",
            "screen_on": true,
            "mode": "HIDE_AUTO",
            "game_packages": ["com.game"],
            "candidate_pkg": "com.whatsapp",
            "candidate_since_ms": 1500,
            "now_ms": 2300,
            "currently_hidden_by_game": true,
            "debounce_ms": 700
        });
        let shown: Value = serde_json::from_str(&evaluate_game_mode_json(later.to_string())).unwrap();
        assert_eq!(shown["hide_island"], false);
    }
}
