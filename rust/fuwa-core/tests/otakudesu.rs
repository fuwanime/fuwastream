//! Golden fixtures shared with the JVM tests (app/src/test/resources/otakudesu) run against the Rust parsers.

use fuwa_core::*;

const ONGOING: &str = include_str!("../../../app/src/test/resources/otakudesu/ongoing.html");
const SEARCH: &str = include_str!("../../../app/src/test/resources/otakudesu/search.html");
const DETAIL: &str = include_str!("../../../app/src/test/resources/otakudesu/detail.html");
const EPISODE: &str = include_str!("../../../app/src/test/resources/otakudesu/episode.html");
const ODCDN: &str = include_str!("../../../app/src/test/resources/otakudesu/odcdn.html");
const ODSTREAM: &str = include_str!("../../../app/src/test/resources/otakudesu/odstream.html");

fn episode() -> String {
    EPISODE.replace("{{BASE}}", "http://base.test")
}

#[test]
fn list_cards_keep_status_and_paging() {
    assert!(od_has_next(ONGOING.into()));
    assert!(!od_has_next("<html></html>".into()));
    let cards = od_cards(ONGOING.into(), "ONGOING".into());
    assert_eq!(cards.iter().map(|c| c.id.as_str()).collect::<Vec<_>>(), ["od:alpha-s2-sub-indo", "od:beta-sub-indo"]);
    assert_eq!(cards[1].title, "Beta & Gamma");
    assert_eq!(cards[0].poster, "https://img.example.test/alpha.jpg");
    assert_eq!(cards[0].status, "ONGOING");
}

#[test]
fn search_reads_genres_and_status() {
    let list = od_search_cards(SEARCH.into());
    assert_eq!(list.iter().map(|c| c.id.as_str()).collect::<Vec<_>>(), ["od:alpha-s2-sub-indo", "od:delta-sub-indo"]);
    assert_eq!(list[0].genres, ["Action", "Fantasy"]);
    assert_eq!((list[0].status.as_str(), list[1].status.as_str()), ("ONGOING", "COMPLETED"));
    assert_eq!(list[0].title, "Alpha S2");
}

#[test]
fn detail_maps_info_block() {
    let a = od_detail(DETAIL.into(), "alpha-s2-sub-indo".into());
    assert_eq!((a.title.as_str(), a.status.as_str(), a.kind.as_str(), a.year.as_str()), ("Alpha S2", "ONGOING", "TV", "2026"));
    assert_eq!(a.studio, "Studio Test");
    assert_eq!(a.alternative_titles, "Arufa Nisei");
    assert_eq!(a.genres, ["Action", "Fantasy"]);
    assert_eq!(a.synopsis, "A short invented synopsis.");
    assert_eq!(a.poster, "https://img.example.test/alpha.jpg");
}

#[test]
fn episodes_use_the_streaming_list_newest_first() {
    let eps = od_episodes(DETAIL.into(), "alpha-s2-sub-indo".into());
    assert_eq!(eps.iter().map(|e| e.number.as_str()).collect::<Vec<_>>(), ["10", "9.5", "1"]);
    assert_eq!(eps[0].id, "od:alpha-s2-sub-indo:alpha-s2-episode-10-sub-indo");
    assert_eq!(eps[0].release_date, "10 Desember,2026");
    let movie = r#"<div class="episodelist"><ul><li><a href="/episode/film-sub-indo/">Film Subtitle Indonesia</a></li></ul></div>"#;
    assert_eq!(od_episodes(movie.into(), "film".into())[0].number, "1");
}

#[test]
fn mirrors_actions_and_downloads() {
    let m = od_mirrors(episode());
    assert_eq!(m.iter().map(|m| m.label.as_str()).collect::<Vec<_>>(), ["mega", "odcdn", "odstream", "blogs"]);
    assert_eq!((m[2].id, m[2].index, m[2].quality.as_str()), (208497, 1, "720p"));
    let a = od_actions(episode());
    assert_eq!((a.nonce_action.as_str(), a.embed_action.as_str()), ("11111111111111111111111111111111", "22222222222222222222222222222222"));
    let fallback = od_actions("<html></html>".into());
    assert_eq!((fallback.nonce_action.len(), fallback.embed_action.len()), (32, 32));
    let rows = od_downloads(episode());
    assert_eq!(rows.iter().map(|r| r.quality.as_str()).collect::<Vec<_>>(), ["720p", "1080p"]);
    assert_eq!(rows[1].href, "http://base.test/dl/1080");
    assert_eq!(od_episode_title(episode()), "Alpha S2 Episode 10 Subtitle Indonesia");
}

#[test]
fn mkv_rows_fill_qualities_without_mp4() {
    // Some episodes offer 1080p only as MKV; an Mp4 row still wins where both exist.
    let rows = od_downloads(r#"<div class="download"><ul><li><strong>Mp4 720p</strong><a href="https://x.test/mp4-720">Pdrain</a></li><li><strong>MKV 720p</strong><a href="https://x.test/mkv-720">Pdrain</a></li><li><strong>MKV 1080p</strong><a href="https://x.test/mkv-1080">Pdrain</a></li></ul></div>"#.into());
    assert_eq!(
        rows.iter().map(|r| (r.quality.as_str(), r.href.as_str())).collect::<Vec<_>>(),
        [("720p", "https://x.test/mp4-720"), ("1080p", "https://x.test/mkv-1080")]
    );
}

#[test]
fn desustream_pages_yield_their_mp4() {
    assert_eq!(od_desustream_video(ODCDN.into()).as_deref(), Some("https://cdn.example.test/anime/alpha_720p.mp4"));
    assert_eq!(od_desustream_video(ODSTREAM.into()).as_deref(), Some("https://archive.example.test/download/x/alpha.mp4"));
    assert_eq!(od_desustream_video("<html></html>".into()), None);
}

#[test]
fn small_readers() {
    assert_eq!(od_episode_number("Alpha Episode 9.5 Sub".into()).as_deref(), Some("9.5"));
    assert_eq!(od_episode_number("Movie".into()), None);
    assert_eq!(od_json_data(r#"{"data":"abc"}"#.into()).as_deref(), Some("abc"));
    assert_eq!(od_json_data(r#"{"data":""}"#.into()), None);
    assert_eq!(od_iframe_src(r#"<iframe src="http://x/?a=1&amp;b=2"></iframe>"#.into()).as_deref(), Some("http://x/?a=1&b=2"));
    // android.util.Base64.DEFAULT: padding optional, whitespace skipped, anything else fails.
    assert_eq!(od_decode_base64("YWJj".into()).as_deref(), Some("abc"));
    assert_eq!(od_decode_base64("YQ==".into()).as_deref(), Some("a"));
    assert_eq!(od_decode_base64("YQ".into()).as_deref(), Some("a"));
    assert_eq!(od_decode_base64("YW Jj\n".into()).as_deref(), Some("abc"));
    assert_eq!(od_decode_base64("YQ=".into()), None);
    assert_eq!(od_decode_base64("Y".into()), None);
    assert_eq!(od_decode_base64("YW-j".into()), None);
    assert_eq!(od_decode_base64("".into()).as_deref(), Some(""));
}
