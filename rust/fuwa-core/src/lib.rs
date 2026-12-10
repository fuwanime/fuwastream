//! FuwaStream native core: pure logic exposed to Kotlin through UniFFI (proc-macro style).

mod backup;
mod meta;
mod otakudesu;

pub use backup::{
    backup_header_status, is_backed_up_setting, merge_profile, merge_quests, missing_indices, newer_indices, setting_type_accepted,
    should_write_backup, KeyStamp, ProfileRow, QuestRow,
};
pub use otakudesu::{
    od_actions, od_cards, od_decode_base64, od_desustream_video, od_detail, od_downloads, od_episode_number, od_episode_title, od_episodes,
    od_has_next, od_iframe_src, od_json_data, od_mirrors, od_search_cards, OdActions, OdCard, OdDetail, OdDownload, OdEpisode, OdMirror,
};
pub use meta::{norm_title, pick_match_index, MatchCandidate};

uniffi::setup_scaffolding!();

/// Smoke test for the whole toolchain: crate version as reported by the loaded library.
#[uniffi::export]
pub fn core_version() -> String {
    env!("CARGO_PKG_VERSION").to_string()
}

#[cfg(test)]
mod tests {
    #[test]
    fn version_is_semver_like() {
        assert_eq!(super::core_version().split('.').count(), 3);
    }
}
