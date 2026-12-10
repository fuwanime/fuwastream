//! Runs tests/meta_cases.json (shared with the JVM tests) against the Rust implementation.

use fuwa_core::{norm_title, pick_match_index, MatchCandidate};
use serde_json::Value;

fn cases() -> Value {
    let path = concat!(env!("CARGO_MANIFEST_DIR"), "/tests/meta_cases.json");
    serde_json::from_str(&std::fs::read_to_string(path).unwrap()).unwrap()
}

#[test]
fn norm_cases() {
    let doc = cases();
    let list = doc["norm"].as_array().unwrap();
    assert!(list.len() >= 30);
    for c in list {
        let input = c["in"].as_str().unwrap();
        assert_eq!(norm_title(Some(input.to_string())), c["out"].as_str().unwrap(), "norm {input:?}");
    }
    assert_eq!(norm_title(None), "");
}

#[test]
fn match_cases() {
    let doc = cases();
    for c in doc["match"].as_array().unwrap() {
        let title = c["title"].as_str().unwrap();
        let strings = |v: &Value| v.as_array().unwrap().iter().map(|s| s.as_str().unwrap().to_string()).collect::<Vec<_>>();
        let candidates = c["candidates"]
            .as_array()
            .unwrap()
            .iter()
            .map(|x| MatchCandidate { names: strings(&x["names"]), year: x["year"].as_i64().map(|y| y as i32) })
            .collect();
        let got = pick_match_index(
            title.to_string(),
            strings(&c["synonyms"]),
            c["airedYear"].as_i64().map(|y| y as i32),
            candidates,
            c["tolerance"].as_i64().unwrap() as i32,
        );
        assert_eq!(got, c["expected"].as_i64().map(|i| i as i32), "match {title:?}");
    }
}
