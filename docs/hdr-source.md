# Source: 123-hdr.com (series + movies, Thai dub / Thai sub)

Fourth video source, modelled on 4hd (`docs/4hd-source.md`). Verified by hand 2026-12-05 with VISIONQUEST (2026), 8 episodes.
Fixtures (real responses): `C:\Users\Aa082\dev\anime-seven-fixtures\hdr\`.

## Catalog: `catalog/hdr.json` (this repo)

Works like `catalog/4hd.json`: a bundled asset (Android `assets/hdr.json`, desktop `src-tauri/resources/hdr.json`), refreshed from
`https://raw.githubusercontent.com/panuwat-oat/anime-seven-app/HEAD/catalog/hdr.json`. The app keeps a cached copy of the last good download.
The site's search (`/?s=`) and `wp-json` sit behind a Cloudflare challenge (403), so the catalog is curated by hand and the app has no search.

Each series has: `key`, `title`, `poster`, `url` (the page of episode 1, or the movie page), `description`, `introEnd`, `outroSkip`.

- Series id = `4_000_000 + index`. YouTube is 1M+, 4hd is 2M+, FairyAnime is 3M+, so FairyAnime becomes `3_000_000 until 4_000_000`.
- Slug (the history / gist key) = `hdr-<key>`. History `seriesUrl` = `url`.
- Home: the series goes in the same Western row as 4hd. The source label is `123-HD`.
- Episodes are NOT in the catalog. They are fetched live from `url`.

## Series page → episodes (plain GET with a browser User-Agent, no challenge)

WordPress, halimmovies theme. Episodes come from `<table id="Sequel">`. Each `<tbody>` row looks like
`<td><a href="EP_URL">TITLE EP n</a></td><td>n</td>…`, and episode 1 is the series page itself (`/visionquest`, `/visionquest-ep-2`, …).
Number the episodes from the second cell, label `ตอน n`, keep page order. One season.
No Sequel table (a movie): there is one episode, url = the page, label `เต็มเรื่อง`.

## Episode → HLS (3 HTTP calls, plain, no Cloudflare)

1. `GET EP_URL`. From the HTML take:
   - `nonce` from `ajax_player = {"url":"…","nonce":"c50e18c0b8"}`. It is not checked; an empty nonce works too.
   - `post_id` from `var halim_cfg = {…"post_id":199417…}`. **Each episode has its own post id.**
   - the servers from `<span class="halim-btn …" data-post-id="199417" data-server="1" data-episode="0" …><i …></i> พากย์ไทย </span>`.
     Each server = number + label (`พากย์ไทย` / `ซับไทย`). Dedupe by number (the buttons appear twice).
2. `POST https://www.123-hdr.com/api/get.php`, form `action=halim_ajax_player&nonce=<nonce>&episode=<data-episode>&server=<n>&postid=<post_id>`,
   with header `X-Requested-With: XMLHttpRequest` and Referer = EP_URL.
   The response is an HTML fragment `<iframe … src="https://main.24playerhd.com/index_th.php?id=<ID>&backup=0">`. Take `id`.
   (Do NOT use `player.php`: it is behind the Cloudflare challenge.)
3. Master playlist: `https://main.24playerhd.com/newplaylist/<ID>/<ID>.m3u8`. With `backup=1` it is `/newplaylist_g/…`. No Referer is needed.

Server choice: take the server whose label contains `พากย์` first, otherwise the first server. If resolving it fails, try the next server.
The label of the server used is shown like the 4hd audio name: append ` · พากย์ไทย` / ` · ซับไทย` to the player subtitle. No new UI yet:
a dub/sub switch is a separate UI-book proposal.

### Gotchas (seen in the fixtures)
- **The master playlist is malformed.** Its body is repeated twice, the first copy has no final newline, and it mixes CRLF with LF:
  `…438.m3u8#EXTM3U\n#EXT-X-STREAM-INF…` (see `master-server1.m3u8`). Do not hand it to the player raw. Parse it yourself:
  split lines, trim `\r`, cut each URI line at the first `#`, resolve it against `https://main.24playerhd.com`, and dedupe.
  The variants are `/m3u8/<ID>/<ID>168.m3u8` (480x360, 500 kbps) and `/m3u8/<ID>/<ID>438.m3u8` (1920x1080, 3 Mbps).
  Give the player a clean master built from these, so the existing 360p/1080p quality picker works.
- **Segments are fake `.webp` files.** The bytes are a 42-byte `RIFF…WEBPVP8 ` header, then plain MPEG-TS (`segment-head.bin`).
  Strip everything before the first run of TS sync bytes. That is the same job as the existing PNG strip
  (Android `PngStripDataSource`, desktop `videoproto::strip_png_header`); extend it to these URLs.
  The segment URL shape is `https://<host>/file/hls<N>/<hash>_1080/<hash>-<i>.webp?s=m46`.
- **Segment hosts rotate** between episodes and servers (`www.orbitalkthai.com`, `www.life26092026.online`, `www.moon26092026.online`…).
  Never hard-code them. The desktop proxy must allow whatever host a 24playerhd media playlist points to.
- Cache / prefetch key for segments: the path only (`hdr:<path>`, no host and no query), because the host changes.
- No OP/ED times are known (introEnd/outroSkip 0).
- Error text when any step fails: `หาลิงก์ตัวเล่นจาก 123-HD ไม่เจอ (เว็บอาจเปลี่ยน)`.
