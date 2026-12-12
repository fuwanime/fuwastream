//! Otakudesu HTML/JSON readers, a port of the pure `OtakudesuParse` object in data/remote/OtakudesuSource.kt.
//! Same regexes as Kotlin (java.util.regex), so output matches on the site's markup. Kotlin stays the reference:
//! the fixtures under app/src/test/resources/otakudesu are checked against both implementations.
//!
//! Java's `\s` and `\d` are ASCII, hence `(?-u:\s)` and `[0-9]`; `(?s)` is DOT_MATCHES_ALL, `(?i)` IGNORE_CASE.

use regex::Regex;
use std::sync::LazyLock;

const FALLBACK_NONCE_ACTION: &str = "aa1208d27f29ca340c92c66d1926f13f";
const FALLBACK_EMBED_ACTION: &str = "2a3505c93b0035d3f455df82bf976b84";

macro_rules! re {
    ($p:expr) => {{
        static R: LazyLock<Regex> = LazyLock::new(|| Regex::new($p).unwrap());
        &*R
    }};
}

/// A listing or search card; `id` is `od:<slug>`.
#[derive(uniffi::Record)]
pub struct OdCard {
    pub id: String,
    pub title: String,
    pub poster: String,
    pub status: String,
    pub genres: Vec<String>,
}

#[derive(uniffi::Record)]
pub struct OdDetail {
    pub title: String,
    pub synopsis: String,
    pub alternative_titles: String,
    pub poster: String,
    pub kind: String,
    pub year: String,
    pub status: String,
    pub studio: String,
    pub genres: Vec<String>,
}

/// An episode row; `id` is `od:<animeSlug>:<episodeSlug>`.
#[derive(uniffi::Record)]
pub struct OdEpisode {
    pub id: String,
    pub number: String,
    pub title: String,
    pub release_date: String,
}

#[derive(uniffi::Record)]
pub struct OdMirror {
    pub label: String,
    pub id: i64,
    pub index: i32,
    pub quality: String,
}

#[derive(uniffi::Record, Clone)]
pub struct OdDownload {
    pub quality: String,
    pub href: String,
}

#[derive(uniffi::Record)]
pub struct OdActions {
    pub nonce_action: String,
    pub embed_action: String,
}

fn clean(s: &str) -> String {
    let t = s
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&#8217;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ");
    let t = re!("<[^>]+>").replace_all(&t, "");
    re!(r"(?-u:\s)+").replace_all(&t, " ").trim().to_string()
}

fn group(re: &Regex, text: &str, n: usize) -> String {
    re.captures(text).and_then(|c| c.get(n)).map_or(String::new(), |m| m.as_str().to_string())
}

fn after<'a>(html: &'a str, marker: &str) -> &'a str {
    html.split_once(marker).map_or("", |(_, rest)| rest)
}

fn status(raw: &str) -> String {
    match raw.trim().to_lowercase().as_str() {
        "ongoing" => "ONGOING".into(),
        "completed" => "COMPLETED".into(),
        _ => raw.trim().into(),
    }
}

fn slug_of(href: &str) -> Option<String> {
    re!(r#"/anime/([^/"?#]+)"#).captures(href).map(|c| c[1].to_string())
}

fn poster_of(chunk: &str) -> String {
    group(re!(r#"<img[^>]+src="([^"]+)""#), chunk, 1)
}

fn distinct_cards(cards: Vec<OdCard>) -> Vec<OdCard> {
    let mut seen = std::collections::HashSet::new();
    cards.into_iter().filter(|c| seen.insert(c.id.clone())).collect()
}

#[uniffi::export]
pub fn od_has_next(html: String) -> bool {
    html.contains(r#"class="next page-numbers""#)
}

/// Ongoing/complete listing cards (`div.detpost`); `status` comes from the listing, cards do not carry it.
#[uniffi::export]
pub fn od_cards(html: String, status: String) -> Vec<OdCard> {
    let cards = html
        .split(r#"<div class="detpost">"#)
        .skip(1)
        .filter_map(|chunk| {
            let slug = slug_of(chunk)?;
            let title = clean(&group(re!(r#"(?is)<h2 class="jdlflm">(.*?)</h2>"#), chunk, 1));
            let poster = poster_of(chunk);
            Some(OdCard {
                id: format!("od:{slug}"),
                title: if title.is_empty() { slug } else { title },
                poster,
                status: status.clone(),
                genres: vec![],
            })
        })
        .collect();
    distinct_cards(cards)
}

/// Search results (`ul.chivsrc > li`): poster, title link, Genres and Status rows.
#[uniffi::export]
pub fn od_search_cards(html: String) -> Vec<OdCard> {
    let cards = html
        .split("<li")
        .skip(1)
        .filter_map(|chunk| {
            let link = re!(r#"(?is)<h2>(?-u:\s)*<a href="([^"]+)"[^>]*>(.*?)</a>"#).captures(chunk)?;
            let slug = slug_of(&link[1])?;
            let genres = group(re!(r"(?is)<b>Genres</b>(.*?)</div>"), chunk, 1);
            let state = group(re!(r"(?is)<b>Status</b>(?-u:\s)*:(?-u:\s)*([^<]+)"), chunk, 1);
            // Search appends the status in brackets: "Title (Ongoing)".
            let title = re!(r"(?i)(?-u:\s)*\((Ongoing|Completed|Drop)\)$").replace_all(&clean(&link[2]), "").into_owned();
            Some(OdCard {
                id: format!("od:{slug}"),
                title,
                poster: poster_of(chunk),
                status: status(&state),
                genres: re!(r"<a [^>]*>([^<]+)</a>").captures_iter(&genres).map(|c| clean(&c[1])).collect(),
            })
        })
        .collect();
    distinct_cards(cards)
}

fn info(html: &str, label: &str) -> String {
    let re = Regex::new(&format!(r"(?is)<b>{label}(?-u:\s)*</b>(?-u:\s)*:(?-u:\s)*(.*?)</span>")).unwrap();
    group(&re, html, 1)
}

#[uniffi::export]
pub fn od_detail(html: String, slug: String) -> OdDetail {
    let mut title = clean(&group(re!(r#"(?is)<div class="jdlrx">(?-u:\s)*<h1[^>]*>(.*?)</h1>"#), &html, 1));
    title = re!(r"(?i)(?-u:\s)*Subtitle Indonesia$").replace_all(&title, "").into_owned();
    if title.trim().is_empty() {
        title = clean(&info(&html, "Judul"));
    }
    if title.trim().is_empty() {
        title = slug;
    }
    let synopsis_block = group(re!(r#"(?is)<div class="sinopc">(.*?)</div>"#), &html, 1);
    let synopsis = re!(r"(?is)<p[^>]*>(.*?)</p>")
        .captures_iter(&synopsis_block)
        .map(|c| clean(&c[1]))
        .filter(|s| !s.is_empty())
        .collect::<Vec<_>>()
        .join("\n\n");
    OdDetail {
        title,
        synopsis,
        alternative_titles: clean(&info(&html, "Japanese")),
        poster: group(re!(r#"(?is)<div class="fotoanime">.*?<img[^>]+src="([^"]+)""#), &html, 1),
        kind: clean(&info(&html, "Tipe")),
        year: group(re!("([0-9]{4})"), &clean(&info(&html, "Tanggal Rilis")), 1),
        status: status(&clean(&info(&html, "Status"))),
        studio: clean(&info(&html, "Studio")),
        genres: re!(r"<a [^>]*>([^<]+)</a>").captures_iter(&info(&html, "Genre")).map(|c| clean(&c[1])).collect(),
    }
}

#[uniffi::export]
pub fn od_episode_number(text: String) -> Option<String> {
    re!(r"(?i)Episode(?-u:\s)+([0-9]+(?:\.[0-9]+)?)").captures(&text).map(|c| c[1].to_string())
}

/// Rows of the "Episode List" block (not Batch / Lengkap), as listed: newest first.
#[uniffi::export]
pub fn od_episodes(html: String, anime_slug: String) -> Vec<OdEpisode> {
    let blocks: Vec<&str> = html.split(r#"<div class="episodelist">"#).skip(1).collect();
    let block = blocks.iter().find(|b| b.contains("Episode List")).or_else(|| blocks.iter().find(|b| b.contains("/episode/"))).copied().unwrap_or("");
    let block = block.split("</ul>").next().unwrap_or("");
    let mut rows: Vec<OdEpisode> = re!(r"(?is)<li>(.*?)</li>")
        .captures_iter(block)
        .filter_map(|li| {
            let li = li.get(1)?.as_str();
            let link = re!(r#"(?is)<a href="[^"]*/episode/([^/"?#]+)/?"[^>]*>(.*?)</a>"#).captures(li)?;
            let title = clean(&link[2]);
            Some(OdEpisode {
                id: format!("od:{anime_slug}:{}", &link[1]),
                number: od_episode_number(title.clone()).unwrap_or_default(),
                title,
                release_date: clean(&group(re!(r#"(?is)<span class="zeebr">(.*?)</span>"#), li, 1)),
            })
        })
        .collect();
    // A movie page has one unnumbered row; give it episode 1 so fallback matching and history work.
    if rows.len() == 1 && rows[0].number.trim().is_empty() {
        rows[0].number = "1".into();
    }
    rows
}

#[uniffi::export]
pub fn od_episode_title(html: String) -> String {
    clean(&group(re!(r#"(?is)<h1 class="posttl">(.*?)</h1>"#), &html, 1))
}

/// Base64 as android.util.Base64.DEFAULT reads it: ASCII whitespace skipped, padding optional, anything else outside the alphabet fails.
fn base64_bytes(s: &str) -> Option<Vec<u8>> {
    // n = data characters in the current group of four, pad = '=' seen (a group can only be closed by padding after 2 or 3 of them).
    let (mut out, mut acc, mut n, mut pad) = (Vec::new(), 0u32, 0u8, 0u8);
    for b in s.bytes() {
        let v = match b {
            b'A'..=b'Z' => b - b'A',
            b'a'..=b'z' => b - b'a' + 26,
            b'0'..=b'9' => b - b'0' + 52,
            b'+' => 62,
            b'/' => 63,
            b' ' | b'\t' | b'\n' | b'\r' => continue,
            b'=' => {
                pad = match (n, pad) {
                    (2, 0) => 1,
                    (2, 1) | (3, 0) => 2,
                    _ => return None,
                };
                continue;
            }
            _ => return None,
        };
        if pad > 0 {
            return None;
        }
        acc = (acc << 6) | u32::from(v);
        n += 1;
        if n == 4 {
            out.extend([(acc >> 16) as u8, (acc >> 8) as u8, acc as u8]);
            n = 0;
        }
    }
    match (n, pad) {
        (0, _) => {}
        (2, 0) | (2, 2) => out.push((acc >> 4) as u8),
        (3, 0) | (3, 2) => out.extend([(acc >> 10) as u8, (acc >> 2) as u8]),
        _ => return None,
    }
    Some(out)
}

#[uniffi::export]
pub fn od_decode_base64(s: String) -> Option<String> {
    base64_bytes(&s).map(|b| String::from_utf8_lossy(&b).into_owned())
}

/// `.mirrorstream` anchors: label text plus base64 JSON {"id":..,"i":..,"q":".."} in data-content.
#[uniffi::export]
pub fn od_mirrors(html: String) -> Vec<OdMirror> {
    re!(r#"(?is)<a[^>]*data-content="([^"]+)"[^>]*>([^<]*)</a>"#)
        .captures_iter(after(&html, r#"class="mirrorstream""#))
        .filter_map(|m| {
            let json = od_decode_base64(m[1].to_string())?;
            Some(OdMirror {
                label: clean(&m[2]),
                id: re!(r#""id"(?-u:\s)*:(?-u:\s)*"?([0-9]+)"#).captures(&json)?[1].parse().ok()?,
                index: re!(r#""i"(?-u:\s)*:(?-u:\s)*"?([0-9]+)"#).captures(&json)?[1].parse().ok()?,
                quality: group(re!(r#""q"(?-u:\s)*:(?-u:\s)*"([^"]*)""#), &json, 1),
            })
        })
        .collect()
}

/// (nonce action, embed action) from the episode page's inline script; hard-coded values only as a fallback.
#[uniffi::export]
pub fn od_actions(html: String) -> OdActions {
    let embed = re!(r#"nonce(?-u:\s)*:[^{}]*?action(?-u:\s)*:(?-u:\s)*["']([0-9a-f]{32})["']"#).captures(&html).map(|c| c[1].to_string());
    let nonce = re!(r#"data(?-u:\s)*:(?-u:\s)*\{(?-u:\s)*action(?-u:\s)*:(?-u:\s)*["']([0-9a-f]{32})["'](?-u:\s)*\}"#)
        .captures(&html)
        .map(|c| c[1].to_string())
        .or_else(|| {
            re!(r#"action(?-u:\s)*:(?-u:\s)*["']([0-9a-f]{32})["']"#).captures_iter(&html).map(|c| c[1].to_string()).find(|h| Some(h) != embed.as_ref())
        });
    OdActions {
        nonce_action: nonce.unwrap_or_else(|| FALLBACK_NONCE_ACTION.into()),
        embed_action: embed.unwrap_or_else(|| FALLBACK_EMBED_ACTION.into()),
    }
}

#[uniffi::export]
pub fn od_json_data(json: String) -> Option<String> {
    Some(group(re!(r#""data"(?-u:\s)*:(?-u:\s)*"([^"]*)""#), &json, 1)).filter(|s| !s.is_empty())
}

#[uniffi::export]
pub fn od_iframe_src(html: String) -> Option<String> {
    re!(r#"(?i)<iframe[^>]+src="([^"]+)""#).captures(&html).map(|c| c[1].replace("&amp;", "&"))
}

/// desustream player pages: odcdn keeps `const videoURL = "...mp4"`, odstream a playerjs `file:"...mp4"`.
#[uniffi::export]
pub fn od_desustream_video(html: String) -> Option<String> {
    re!(r#"const videoURL(?-u:\s)*=(?-u:\s)*"([^"]+)""#)
        .captures(&html)
        .or_else(|| re!(r#"file(?-u:\s)*:(?-u:\s)*"([^"]+\.mp4[^"]*)""#).captures(&html))
        .map(|c| c[1].to_string())
}

/// Download rows that offer Pixeldrain ("Pdrain"): quality plus the link to follow.
/// Mp4 rows first; an MKV row counts only for a quality with no Mp4 row (some episodes have 1080p only as MKV).
#[uniffi::export]
pub fn od_downloads(html: String) -> Vec<OdDownload> {
    let rows: Vec<(bool, OdDownload)> = re!(r"(?is)<li>(.*?)</li>")
        .captures_iter(after(&html, r#"class="download""#))
        .filter_map(|li| {
            let row = li.get(1)?.as_str();
            let c = re!(r"(?is)<strong>(?-u:\s)*(Mp4|MKV)(?-u:\s)*([0-9]{3,4}p)(?-u:\s)*</strong>").captures(row)?;
            let href = re!(r#"(?is)<a href="([^"]+)"[^>]*>(?-u:\s)*(?:Pdrain|Pixeldrain)(?-u:\s)*</a>"#).captures(row)?[1].replace("&amp;", "&");
            Some((c[1].eq_ignore_ascii_case("mp4"), OdDownload { quality: c[2].to_string(), href }))
        })
        .collect();
    let has_mp4 = |q: &str| rows.iter().any(|(mp4, r)| *mp4 && r.quality == q);
    rows.iter().filter(|(mp4, r)| *mp4 || !has_mp4(&r.quality)).map(|(_, r)| r.clone()).collect()
}
