//! Backup rules, a port of the pure parts of data/backup/BackupCodec.kt and BackupMerge.kt. Kotlin stays the reference:
//! tests/backup_cases/*.json is checked against both implementations.
//!
//! Typed (de)serialisation of the backup file stays with Moshi on the Kotlin side: it fixes the exact JSON bytes and the
//! data classes belong to Room. What lives here is the decision logic. Merges work on (key, stamp) rows and return indices
//! into the backup list, so Kotlin keeps its own entity types.

use serde_json::Value;
use std::collections::{HashMap, HashSet};

const FORMAT: i64 = 5;
const APP: &str = "fuwanime";
const MAX_IMPORTED_XP: i64 = 10_000_000;
const MAX_PROFILE_NAME_UTF16: usize = 64;

/// Header verdicts returned by [`backup_header_status`].
pub const HEADER_READABLE: i32 = 0;
pub const HEADER_TOO_NEW: i32 = 1;
pub const HEADER_CORRUPT: i32 = 2;

/// Moshi's `nextInt`: an integral JSON number, or a string holding one, that fits an Int.
fn header_int(v: &Value) -> Option<i64> {
    let exact = |f: f64| (f.fract() == 0.0 && f >= i32::MIN as f64 && f <= i32::MAX as f64).then_some(f as i64);
    match v {
        Value::Number(n) => n.as_i64().filter(|i| i32::try_from(*i).is_ok()).or_else(|| n.as_f64().and_then(exact)),
        Value::String(s) => s.parse::<i32>().ok().map(i64::from).or_else(|| s.parse::<f64>().ok().and_then(exact)),
        _ => None,
    }
}

/// Reads only `app` and `format`, so a newer format is reported as such rather than as a parse failure.
/// Like Moshi's lenient header read, only the first JSON value is looked at (trailing text is ignored; the full read rejects it later).
/// shortcut: strict JSON syntax only; Moshi lenient also accepts unquoted names and comments, which the full read rejects anyway.
#[uniffi::export]
pub fn backup_header_status(json: String) -> i32 {
    let Some(Ok(Value::Object(o))) = serde_json::Deserializer::from_str(&json).into_iter::<Value>().next() else { return HEADER_CORRUPT };
    if o.get("app").and_then(Value::as_str) != Some(APP) {
        return HEADER_CORRUPT;
    }
    match o.get("format").and_then(header_int) {
        None => HEADER_CORRUPT,
        Some(f) if f > FORMAT => HEADER_TOO_NEW,
        Some(_) => HEADER_READABLE,
    }
}

/// Bookkeeping keys that describe this install, not the user's choices, stay out of the backup.
#[uniffi::export]
pub fn is_backed_up_setting(key: String) -> bool {
    const EXACT: [&str; 10] = [
        "incognito", "update_last_check_ms", "update_dismissed_tag", "home_last_open_ms", "bookmark_hint_shown", "first_run_done",
        "last_seen_version_code", "source_last_outcomes", "pin_airing", "nobar_device_id",
    ];
    const PREFIX: [&str; 8] =
        ["app_lock_", "notify_baseline_", "notify_release_", "notify_manga_", "manga_checked_", "download_baseline_", "backup_", "webdav_"];
    !EXACT.contains(&key.as_str()) && !PREFIX.iter().any(|p| key.starts_with(p))
}

/// A backup already in the folder is only replaced once this install has adopted the folder; an empty phone never replaces a file.
#[uniffi::export]
pub fn should_write_backup(local_empty: bool, file_exists: bool, folder_adopted: bool) -> bool {
    !file_exists || (folder_adopted && !local_empty)
}

fn expected_setting_type(key: &str) -> Option<&'static str> {
    Some(match key {
        "theme_mode" | "source_order" | "video_resize" | "favorite_sort" | "manga_tap_zones" | "manga_filter" => "string",
        "dynamic_color" | "amoled_black" | "reduce_transparency" | "auto_play_next" | "auto_pip" | "download_wifi_only"
        | "notify_new_episodes" | "auto_skip_op" | "notify_ongoing_anime" | "notify_new_chapters" | "jump_ahead_button" | "age_confirmed"
        | "background_audio" | "manga_data_saver" | "manga_mature" | "manga_translate" | "manga_auto_scroll" | "manga_keep_screen_on"
        | "manga_volume_keys" | "manga_dual_cover_alone" => "boolean",
        "manga_brightness" | "preferred_quality" | "double_tap_seek_seconds" | "download_quality" | "mobile_data_quality" => "int",
        _ if key.starts_with("op_start_") || key.starts_with("op_end_") => "long",
        _ => return None,
    })
}

/// False for unknown types and for known keys stored under the wrong type; keys the app doesn't know are harmless.
#[uniffi::export]
pub fn setting_type_accepted(key: String, kind: String) -> bool {
    ["string", "boolean", "int", "long", "double"].contains(&kind.as_str()) && expected_setting_type(&key).map_or(true, |e| e == kind)
}

/// A row's primary key and the timestamp or total that decides a merge.
#[derive(uniffi::Record)]
pub struct KeyStamp {
    pub key: String,
    pub stamp: i64,
}

/// Indices of the backup rows that are missing locally or have a strictly larger stamp (newer progress, bigger total).
#[uniffi::export]
pub fn newer_indices(local: Vec<KeyStamp>, backup: Vec<KeyStamp>) -> Vec<i32> {
    let mine: HashMap<&str, i64> = local.iter().map(|r| (r.key.as_str(), r.stamp)).collect();
    (0..backup.len()).filter(|&i| mine.get(backup[i].key.as_str()).map_or(true, |&l| backup[i].stamp > l)).map(|i| i as i32).collect()
}

/// Indices of the backup keys the phone lacks.
#[uniffi::export]
pub fn missing_indices(local: Vec<String>, backup: Vec<String>) -> Vec<i32> {
    let mine: HashSet<&str> = local.iter().map(String::as_str).collect();
    (0..backup.len()).filter(|&i| !mine.contains(backup[i].as_str())).map(|i| i as i32).collect()
}

/// The profile fields a merge decides on; `equipped_border` is already checked against the known borders by the caller.
#[derive(uniffi::Record)]
pub struct ProfileRow {
    pub name: String,
    pub xp: i64,
    pub equipped_border: Option<String>,
}

fn clip_name(name: &str) -> String {
    let mut units = 0;
    name.chars()
        .take_while(|c| {
            units += c.len_utf16();
            units <= MAX_PROFILE_NAME_UTF16
        })
        .collect()
}

/// XP is the max (never the sum), capped; name and border stay local unless empty. Backup values are clamped.
#[uniffi::export]
pub fn merge_profile(local: Option<ProfileRow>, backup: Option<ProfileRow>) -> Option<ProfileRow> {
    let Some(b) = backup else { return local };
    let xp = b.xp.clamp(0, MAX_IMPORTED_XP);
    let name = clip_name(&b.name);
    Some(match local {
        None => ProfileRow { name, xp, equipped_border: b.equipped_border },
        Some(l) => ProfileRow {
            xp: l.xp.max(xp),
            name: if l.name.trim().is_empty() { name } else { l.name },
            equipped_border: l.equipped_border.or(b.equipped_border),
        },
    })
}

#[derive(uniffi::Record, Clone, Debug, PartialEq)]
pub struct QuestRow {
    pub id: String,
    pub progress: i32,
    pub claimed: i32,
}

/// Per quest, progress is the max (the backup's capped at `caps[i]`, its quest target) and a claim is never undone.
/// Returns the rows to upsert.
#[uniffi::export]
pub fn merge_quests(local: Vec<QuestRow>, backup: Vec<QuestRow>, caps: Vec<i32>) -> Vec<QuestRow> {
    let mine: HashMap<&str, &QuestRow> = local.iter().map(|q| (q.id.as_str(), q)).collect();
    backup
        .iter()
        .zip(caps)
        .map(|(b, cap)| {
            let l = mine.get(b.id.as_str());
            QuestRow {
                id: b.id.clone(),
                progress: l.map_or(0, |l| l.progress).max(b.progress.max(0).min(cap)),
                claimed: i32::from(l.is_some_and(|l| l.claimed == 1) || b.claimed == 1),
            }
        })
        .filter(|q| mine.get(q.id.as_str()).map_or(true, |l| **l != *q))
        .collect()
}
