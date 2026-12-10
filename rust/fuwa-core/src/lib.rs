//! FuwaStream native core: pure logic exposed to Kotlin through UniFFI (proc-macro style).

mod meta;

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
