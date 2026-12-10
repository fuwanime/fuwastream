//! Runs tests/backup_cases/*.json (shared with the JVM tests) against the Rust implementation.

use fuwa_core::*;
use serde_json::Value;

fn cases(name: &str) -> Value {
    let path = format!("{}/tests/backup_cases/{name}.json", env!("CARGO_MANIFEST_DIR"));
    serde_json::from_str(&std::fs::read_to_string(path).unwrap()).unwrap()
}

fn list<'a>(v: &'a Value, key: &str) -> &'a Vec<Value> {
    v[key].as_array().unwrap()
}

fn key_stamps(v: &Value) -> Vec<KeyStamp> {
    v.as_array().unwrap().iter().map(|p| KeyStamp { key: p[0].as_str().unwrap().into(), stamp: p[1].as_i64().unwrap() }).collect()
}

fn strings(v: &Value) -> Vec<String> {
    v.as_array().unwrap().iter().map(|s| s.as_str().unwrap().to_string()).collect()
}

fn indices(v: &Value) -> Vec<i32> {
    v.as_array().unwrap().iter().map(|i| i.as_i64().unwrap() as i32).collect()
}

fn profile(v: &Value) -> Option<ProfileRow> {
    (!v.is_null()).then(|| ProfileRow {
        name: v["name"].as_str().unwrap().into(),
        xp: v["xp"].as_i64().unwrap(),
        equipped_border: v["border"].as_str().map(String::from),
    })
}

fn quests(v: &Value) -> Vec<QuestRow> {
    v.as_array()
        .unwrap()
        .iter()
        .map(|q| QuestRow { id: q["id"].as_str().unwrap().into(), progress: q["progress"].as_i64().unwrap() as i32, claimed: q["claimed"].as_i64().unwrap() as i32 })
        .collect()
}

#[test]
fn header_cases() {
    let doc = cases("header");
    assert!(list(&doc, "cases").len() >= 20);
    for c in list(&doc, "cases") {
        let want = match c["expected"].as_str().unwrap() {
            "readable" => 0,
            "tooNew" => 1,
            _ => 2,
        };
        let json = c["json"].as_str().unwrap();
        assert_eq!(backup_header_status(json.into()), want, "header {json:?}");
    }
}

#[test]
fn settings_cases() {
    let doc = cases("settings");
    for c in list(&doc, "backed") {
        let k = c["key"].as_str().unwrap();
        assert_eq!(is_backed_up_setting(k.into()), c["expected"].as_bool().unwrap(), "backed {k:?}");
    }
    for c in list(&doc, "types") {
        let (k, t) = (c["key"].as_str().unwrap(), c["type"].as_str().unwrap());
        assert_eq!(setting_type_accepted(k.into(), t.into()), c["expected"].as_bool().unwrap(), "type {k:?} {t:?}");
    }
    assert_eq!(list(&doc, "write").len(), 8);
    for c in list(&doc, "write") {
        let f = |k: &str| c[k].as_bool().unwrap();
        assert_eq!(should_write_backup(f("localEmpty"), f("fileExists"), f("folderAdopted")), f("expected"), "write {c}");
    }
}

#[test]
fn merge_cases() {
    let doc = cases("merge");
    for c in list(&doc, "newer") {
        assert_eq!(newer_indices(key_stamps(&c["local"]), key_stamps(&c["backup"])), indices(&c["expected"]), "newer {c}");
    }
    for c in list(&doc, "missing") {
        assert_eq!(missing_indices(strings(&c["local"]), strings(&c["backup"])), indices(&c["expected"]), "missing {c}");
    }
    for c in list(&doc, "profile") {
        let got = merge_profile(profile(&c["local"]), profile(&c["backup"])).map(|p| (p.name, p.xp, p.equipped_border));
        let want = profile(&c["expected"]).map(|p| (p.name, p.xp, p.equipped_border));
        assert_eq!(got, want, "profile {c}");
    }
    for c in list(&doc, "quests") {
        let caps = c["backup"].as_array().unwrap().iter().map(|q| q["cap"].as_i64().unwrap() as i32).collect();
        assert_eq!(merge_quests(quests(&c["local"]), quests(&c["backup"]), caps), quests(&c["expected"]), "quests {c}");
    }
}
