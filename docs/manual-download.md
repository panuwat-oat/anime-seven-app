# Manual episode download (choose episodes to keep offline)

Mockup the user confirmed: `G:\My Drive\Work\[Personal] anime-seven-helper\mockup\v6-download.html`
(6 screens; follow its layout, copy and states). Until now the app only had automatic prefetch
(`download/PrefetchPlanner.kt`, `PrefetchWorker.kt`). This adds user-chosen downloads beside it.

## Rules

- A manual episode stays until the user deletes it. It is never removed by the prefetch evictor
  (`PrefetchPlanner.evictable`) nor by the media cache's LRU evictor when the cache is full.
  Auto-prefetched episodes are always the ones that give way.
- Manual downloads use Wi-Fi by default. If the device is on a metered network and the pref
  "โหลดผ่านเน็ตมือถือ" is off, the app asks once per batch: wait for Wi-Fi (default) or download now
  over mobile data (that batch only). Auto prefetch stays Wi-Fi only, always.
- Sources: anime-seven, 4hd (resolve a fresh token at download time, keep Thai + English audio —
  `downloadTarget` already does this), FairyAnime. YouTube series (`yt-*`) cannot be downloaded:
  no chip, long-press does not enter select mode.
- Size estimate shown before download: 350 MB per episode (`EST_BYTES_PER_EP`). Refuse
  (button text "พื้นที่ไม่พอ") when manual bytes held + estimate > cache limit, or estimate > free disk.
- "ให้ลบเองหลังดูจบ" turns a manual episode into an auto one (manual=false, unpinned) so the normal
  prefetch eviction may drop it once watched.

## Data

`EpStatus` (persisted in `prefetch.json`, keep old files loading):
- `manual: Boolean = false`
- `allowMetered: Boolean = false` (this queued item may use mobile data)
- `seriesId: Int = 0`, `seriesTitle: String = ""`, `poster: String = ""` (downloads screen rows, tap → `series/<id>`)
- `error: String = ""` user-facing Thai reason when Failed ("ไฟล์ต้นทางหายแล้ว", "เน็ตหลุด", …)
- new state `EpState.Paused("paused")`

Pins: `download/PinStore.kt` — `filesDir/pins.json` `{ "<slug>#<ep>": ["cacheKey", ...] }`, in-memory
`Set<String>` of all pinned cache keys, thread safe. Filled when a manual episode reaches Done (keys of
every media playlist URL, the master URL, and every segment key via `CacheKeys.keyFor(url, null)` —
same keys `PrefetchWorker.evict` removes). Unpin on delete / on "ลบเองหลังดูจบ".

`download/PinnedLruEvictor.kt` — copy of Media3 `LeastRecentlyUsedCacheEvictor` logic
(TreeSet of spans by lastTouchTimestamp) that skips spans whose `key` is pinned when evicting.
`AppContainer.mediaCache` uses it; `PinStore` must be created before `mediaCache`.

## Download engine

Move the reusable parts out of `PrefetchWorker` into `download/EpisodeDownloader.kt`
(`download(c, PlannedEpisode, onProgress)`, `sourceOf`, `downloadTarget`, `fetchText`,
`removeEpisode(c, slug, ep)` = current evict body, returning success). `PrefetchWorker` keeps its
behaviour but calls it, skips episodes whose status is manual, and `evict` never touches manual ones.

`download/ManualDownloadWorker.kt` — unique work `manual-download` (REPLACE when re-enqueued with
new items is fine, it re-reads the queue). Processes `manual && state==Queued` oldest first, one at a
time; on metered network skips items with `allowMetered=false`. Runs as a foreground worker
(`setForeground`, `ForegroundInfo` with `FOREGROUND_SERVICE_TYPE_DATA_SYNC`) with a progress notification
("กำลังโหลด Swallowed Star ตอน 242 · 64%", channel "การโหลด"). Constraint: CONNECTED if any queued item
allows metered or the pref is on, else UNMETERED; storage not low. Re-enqueue at app start if manual
queued items exist. Cancel/pause of the running item: set state then cancel/re-enqueue work.
Manifest: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `POST_NOTIFICATIONS` (request it from
the UI the first time the user starts a manual download, Android 13+; downloading works without it),
and the WorkManager `SystemForegroundService` with `foregroundServiceType="dataSync"` (tools:node="merge").

`download/Downloads.kt` — facade the UI calls: `enqueue(context, series, eps, allowMetered)`,
`pause`, `resume`, `cancel`, `delete(slug, ep)` (removes cache + unpins + status), `deleteSeries(slug)`,
`makeAuto(slug, ep)`, `retry`, `estimate(n)`, `manualBytes()`, `isMetered(context)`.

Prefs (`AppPrefs`): `prefetchAuto` (default true; `PrefetchWorker` does nothing when off),
`downloadMetered` (default false).

## UI

Series screen (`ui/series/SeriesScreen.kt`):
- chip "เลือกตอนโหลด" (download icon) in the chip row, not for YouTube.
- line above grid "โหลดไว้ N ตอน · X GB" when the series has Done episodes.
- cell badges, top-left 13dp: auto Done = `DownloadDone` text3; manual Done = `Bookmark` ok green;
  Downloading = small ring progress (percent); Queued = `Schedule` text3; Paused = `Pause` text3;
  Failed = `Error` red (`err` color, add to theme if missing).
- long-press a cell (`combinedClickable`): no status → enter select mode with it ticked; otherwise a
  bottom sheet for that episode: title "ตอน N", info chips (state, size, 1080p), actions by state —
  Done: เล่นตอนนี้ / (manual) ให้ลบเองหลังดูจบ / ลบไฟล์ตอนนี้ (red);
  Queued/Downloading/Paused: หยุดชั่วคราว or โหลดต่อ / ยกเลิกการโหลด; Failed: reason + ลองใหม่ / ลบออก.
  After delete: snackbar "ลบตอน N แล้ว" with "เลิกทำ" for 5 s (actual removal runs after it).
- select mode: header replaced by a bar (✕, "เลือกแล้ว N ตอน", "เลือกทั้งหน้า" = current tab);
  chips "5 ตอนถัดไป" (after the current ep), "ที่ยังไม่ดูทั้งหมด", "ล้าง"; cells show a check circle
  top-right; cells with Done/Queued/Downloading/Paused are disabled (alpha .45); Failed selectable.
  Bottom tray replaces the resume button: "N ตอน · ประมาณ X GB", "ว่าง Y GB", meter, button
  "โหลด N ตอน" (disabled at 0 / "พื้นที่ไม่พอ"). Back press leaves select mode.
- metered sheet as mockup screen 3 when needed.
- offline: chip "เฉพาะที่โหลดไว้" filters the grid to Done eps; auto-on when there is no network;
  shown whenever the series has Done eps. Tapping a not-downloaded ep while offline → snackbar
  "ตอน N ยังไม่ได้โหลด · ต้องต่อเน็ตก่อน" instead of opening the player.
- works in both the normal and the inline (unfolded two-pane) layout.

Downloads screen (`ui/downloads/DownloadsScreen.kt`, route `downloads`, opened from Settings →
"พื้นที่ที่ใช้" cell): storage card (total / cap, free disk, meter manual=ok green / auto=text3, legend),
"กำลังโหลด · N" rows (thumb, "ชื่อเรื่อง · ตอน N", bytes / percent, progress bar, pause/resume/✕),
"เก็บไว้" grouped by series (thumb, title, "N ตอน · X GB", trash → confirm dialog, tap → series),
"ตั้งค่า" toggles โหลดล่วงหน้าอัตโนมัติ / โหลดผ่านเน็ตมือถือ.

## Tests

JVM unit tests: EpStatus json round trip incl. old files without new fields; PrefetchPlanner/evict
ignore manual; PinnedLruEvictor never evicts pinned spans; selection helpers (next 5, unwatched,
disabled states) as pure functions.
