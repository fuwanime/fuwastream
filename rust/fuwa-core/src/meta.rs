//! Title matching, a port of the pure parts of data/meta/MetaLogic.kt. Kotlin stays the reference:
//! rust/fuwa-core/tests/meta_cases.json is checked against both implementations.

use std::collections::HashSet;
use unicode_normalization::{char::is_combining_mark, UnicodeNormalization};

const SEASON_WORDS: [&str; 4] = ["season", "the", "part", "cour"];

/// Java's `\w` without UNICODE_CHARACTER_CLASS (what `\b` uses on the JVM).
fn is_word(c: char) -> bool {
    c.is_ascii_alphanumeric() || c == '_'
}

/// Length of a standalone season word ("\b(season|the|part|cour)\b") starting at `i`.
fn season_word_at(chars: &[char], i: usize) -> Option<usize> {
    if i > 0 && is_word(chars[i - 1]) {
        return None;
    }
    SEASON_WORDS.iter().find_map(|w| {
        let end = i + w.len();
        let hit = end <= chars.len() && w.chars().zip(&chars[i..end]).all(|(a, b)| a == *b);
        (hit && chars.get(end).map_or(true, |c| !is_word(*c))).then_some(w.len())
    })
}

fn norm(s: &str) -> String {
    let folded: String = s.nfkd().filter(|c| !is_combining_mark(*c)).collect::<String>().to_lowercase();
    let chars: Vec<char> = folded.chars().collect();
    let mut out = String::with_capacity(chars.len());
    let mut i = 0;
    while i < chars.len() {
        if let Some(len) = season_word_at(&chars, i) {
            i += len;
            continue;
        }
        if chars[i].is_ascii_lowercase() || chars[i].is_ascii_digit() {
            out.push(chars[i]);
        }
        i += 1;
    }
    out
}

/// Compares titles across sources: accents folded, punctuation and words like "season" dropped. Non-Latin text gives "".
#[uniffi::export]
pub fn norm_title(s: Option<String>) -> String {
    s.map(|s| norm(&s)).unwrap_or_default()
}

/// One AniList candidate: every name it goes by (romaji, english, native, synonyms) and its year.
#[derive(uniffi::Record)]
pub struct MatchCandidate {
    pub names: Vec<String>,
    pub year: Option<i32>,
}

/// Index of the first candidate sharing a normalised name with the wanted titles and whose year fits, else None.
#[uniffi::export]
pub fn pick_match_index(
    title: String,
    synonyms: Vec<String>,
    aired_year: Option<i32>,
    candidates: Vec<MatchCandidate>,
    year_tolerance: i32,
) -> Option<i32> {
    let wanted: HashSet<String> = std::iter::once(&title).chain(&synonyms).map(|t| norm(t)).filter(|n| !n.is_empty()).collect();
    if wanted.is_empty() {
        return None;
    }
    candidates
        .iter()
        .position(|c| {
            let name_hit = c.names.iter().any(|n| wanted.contains(&norm(n)));
            let year_ok = aired_year.map_or(true, |a| c.year.is_some_and(|y| (i64::from(y) - i64::from(a)).abs() <= i64::from(year_tolerance)));
            name_hit && year_ok
        })
        .map(|i| i as i32)
}
