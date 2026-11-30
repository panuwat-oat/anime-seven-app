# Source: 4hd.me (Western TV series, Thai dub)

Second video source next to anime-seven and the YouTube catalog. Verified by hand 2026-11-30 with
The Mentalist (151 episodes, 7 seasons). Fixtures (real responses): `C:\Users\Aa082\dev\anime-seven-fixtures\4hd\`.

## Catalog — `catalog/4hd.json` (this repo)

Same idea as `catalog/youtube.json`: bundled asset + refreshed from
`https://raw.githubusercontent.com/panuwat-oat/anime-seven-app/HEAD/catalog/4hd.json`, cached copy of the last good download.
Each series: `key`, `title`, `poster`, `url` (show page), `description`, `introEnd`, `outroSkip`.

- Series id = `2_000_000 + index` (YouTube uses 1_000_000+). Slug (history / gist key) = `4hd-<key>`.
- History record `seriesUrl` = the show page URL (4hd.me). Home screen maps slug → id like YouTube (`idForSlug`).
- Episodes are NOT in the catalog: fetched live from the show page (cache per run like other series).

## Show page → seasons + episodes (plain GET, no Cloudflare challenge)

WordPress DooPlay theme. Under `<div id='seasons'>` one `<div class='se-c'>` per season:
- season title in `<span class='title'>ซีซั่น N <i>date</i>…`
- episodes: `<li class='mark-N'>…<div class='numerando'>S - E</div><div class='episodiotitle'><a href='EPISODE_URL'>Episode E</a>`

Number episodes 1..N across seasons (like Dr. STONE). `Episode.season` = season index, label `ซีซั่น S ตอน E`.
Season list = `ซีซั่น 1` … `ซีซั่น 7`.

## Episode → HLS (5 HTTP calls, ALL with the same User-Agent)

1. `GET EPISODE_URL` → `<li … class='dooplay_player_option' data-type='tv' data-post='75820' data-nume='1'>` (first option, title `พากย์ไทย`).
2. `POST https://4hd.me/wp-admin/admin-ajax.php` form `action=doo_player_ajax&post=<post>&nume=<nume>&type=<type>`, Referer `https://4hd.me/`
   → JSON `{"embed_url":"https://4hd.player-247.com/tv/796511/1","type":"nanaplayer"}`.
3. From embed_url take `<id>/<ep>` (`/tv/(\d+)/(\d+)`). `GET https://4hd.player-247.com/ajax/serie/get_sources/<id>/<ep>/s3`
   (Referer = embed_url, `X-Requested-With: XMLHttpRequest`) → JSON `sources` = `https://plasmaplayer.com/e/<code>`.
   (`/ab` gives an Abyss player instead — not supported; s3 = "ตัวเล่นหลัก".)
4. `POST https://plasmaplayer.com/dl` form `op=embed&file_code=<code>&auto=1&referer=https://4hd.player-247.com/`
   (Referer `https://plasmaplayer.com/e/<code>`) → HTML with a Dean Edwards packed script
   `eval(function(p,a,c,k,e,d){…}('P',A,C,'K1|K2|…'.split('|')))`. Unpack: replace every `\b\w+\b` token whose base-A value
   n < len(K) and K[n] non-empty with K[n]. Result contains `sources:[{file:"https://…plasmacdn.com/hls2/…/master.m3u8?t=…&s=…&e=10800…"}]`
   and `duration:"2709.12"`.
5. Play the master.m3u8 with ExoPlayer/hls.js.

### Rules learned
- Token in the m3u8 URL is bound to the **User-Agent** used in step 4 (other UA → 403); Referer does not matter.
  Do NOT add other headers (e.g. Accept-Language) to the resolver calls: the token is bound to them too (verified 2026-11-30: with
  `Accept-Language` on step 4 the m3u8 returns 403 even with the same UA).
  So the player must send the exact same UA string as the resolver. It lives ~3 h (`e=10800`): resolve again on every play
  and never cache the URL.
- Segments are plain MPEG-TS (no fake PNG header).
- Master playlist: 360p + 1080p video, **two audio renditions**: `NAME="ภาษาไทย" LANGUAGE="th" DEFAULT=YES` and
  `NAME="English" LANGUAGE="en"`. Default = Thai. Offer a Thai/English audio choice in the player.
- No OP/ED times known (introEnd/outroSkip 0 = no skipping; user can set per series with the existing ✂OP / ✂ED).
- Offline prefetch / download: supported. Paths under `/hls2/...` stay the same across resolves (only the `?t=&s=&e=` query
  changes, verified 2026-11-30), so the media cache keys plasmacdn segments by path (`player/CacheKeys.kt`); playlists keep
  their full URL (old ones list expired tokens). The prefetcher resolves a fresh token per episode and downloads the master
  with stream keys = best video variant + every audio rendition (Thai a1 + English a2).
- Error text when any step fails: say the 4hd player link could not be found.
