#!/usr/bin/env python3
"""Build catalog/fairy.json: Thai-dub series on fairyanime.net whose video files still exist.

fairyanime chain (see CLAUDE.md "Spike fairyanime.net"):
  /watch/<w>.html -> /base/<w>/ (JS: playback/f/<k>/) -> streaming.tonytonychopper.com/playback/v/<k>/
  -> iframe https://<host>/v2/<vid> -> HLS master https://<host>/file2/<vid>/ -> media playlist -> TS segments.
Old segment servers (fa-new01..07) are dead (404), so each series is probed (first + last episode) and
only series whose probed episodes return a real TS segment are kept.

Usage: python tools/fairy_catalog.py [--pages N] [--workers 6] [--out catalog/fairy.json]
       python tools/fairy_catalog.py --recheck   # then probe every episode, drop dead ones (~30-60 min)
"""
import argparse, concurrent.futures as cf, datetime, html, json, re, sys, time, urllib.parse, urllib.request

UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"
SITE = "https://fairyanime.net"
CAT = SITE + "/category/" + urllib.parse.quote("พากย์ไทย") + "/"


def get(url, referer=SITE + "/", raw=False, limit=None):
    req = urllib.request.Request(url, headers={"User-Agent": UA, "Referer": referer, "Accept": "*/*"})
    for attempt in range(3):
        try:
            with urllib.request.urlopen(req, timeout=20) as r:
                data = r.read(limit) if limit else r.read()
                return (r.status, data) if raw else data.decode("utf-8", "replace")
        except urllib.error.HTTPError as e:
            if raw:
                return e.code, b""
            if e.code == 404:
                return ""
        except Exception:
            pass
        time.sleep(1 + attempt)
    return (0, b"") if raw else ""


def list_series(pages):
    out, seen = [], set()
    for p in range(1, pages + 1):
        page = get(CAT if p == 1 else f"{CAT}page/{p}/")
        cards = re.findall(r'<div class="movie-title">\s*<h3>\s*<a href="(https://fairyanime\.net/[a-z0-9-]+/)"[^>]*>([^<]+)</a>', page)
        if not cards:
            break
        for url, title in cards:
            if url not in seen:
                seen.add(url)
                out.append((url, html.unescape(title).strip()))
        print(f"page {p}: {len(cards)} (total {len(out)})", file=sys.stderr)
    return out


def resolve(w):
    """watch id -> HLS master URL (or None)."""
    base = get(f"{SITE}/base/{w}/", referer=f"{SITE}/watch/{w}.html")
    m = re.search(r"playback/f/([A-Za-z0-9]+)/", base)
    if not m or m.group(1) == "null":
        return None
    pb = get(f"https://streaming.tonytonychopper.com/playback/v/{m.group(1)}/", referer=f"{SITE}/")
    m = re.search(r'src="(https://([a-z0-9.-]+)/v2/([A-Za-z0-9]+))"', pb)
    if not m:
        return None
    return f"https://{m.group(2)}/file2/{m.group(3)}/"


def alive(master):
    """True if a middle segment of the media playlist is a real MPEG-TS file.
    file2/ answers "null" without an Accept header (OkHttp sends none by default!)."""
    ref = master.replace("/file2/", "/v2/").rstrip("/")
    lines = [l.strip() for l in get(master, referer=ref).splitlines() if l.strip() and not l.startswith("#")]
    if not lines:
        return False
    media = urllib.parse.urljoin(master, lines[0])
    segs = [l.strip() for l in get(media, referer=ref).splitlines() if l.strip() and not l.startswith("#")]
    if not segs:
        return False
    status, data = get(urllib.parse.urljoin(media, segs[len(segs) // 2]), referer=ref, raw=True, limit=376)
    return status == 200 and len(data) >= 376 and data[0] == 0x47 and data[188] == 0x47


EP_RE = re.compile(r"ตอนที่\s*([0-9]+)(?:\s*\(([0-9]+)\))?")


def series_entry(url, card_title):
    page = get(url)
    eps = []
    for w, text in re.findall(r'href="https://fairyanime\.net/watch/([A-Za-z0-9]+)\.html">([^<]+)</a>', page):
        if any(e["w"] == w for e in eps):
            continue
        text = html.unescape(text).strip()
        m = EP_RE.search(text)
        label = "ตอนที่ " + m.group(1).lstrip("0") if m else text
        if m and m.group(2):
            label += f" ({m.group(2)})"
        eps.append({"w": w, "label": label})
    if not eps:
        return None
    for e in (eps[0], eps[-1]):
        master = resolve(e["w"])
        if not master or not alive(master):
            return None
    poster = re.search(r'og:image" content="([^"]+)"', page)
    title = re.sub(r"\s*(พากย์ไทย|เสียงไทย|ซับไทย)\s*$", "", card_title).strip()
    key = url.rstrip("/").rsplit("/", 1)[-1]
    return {"key": key, "title": title, "poster": poster.group(1) if poster else "", "eps": eps}


TITLE_JUNK = re.compile(r"\s*(\((เสียงไทย|อัพเดตล่าสุด)\)|เสียงไทย|พากย์ไทย|ซับไทย\+?|เต็มเรื่อง)\s*$")


def clean_title(t):
    prev = None
    while prev != t:
        prev, t = t, TITLE_JUNK.sub("", t).strip()
    return t


def recheck(path, workers):
    """Probe every episode of an existing catalog; keep live episodes only, drop empty series."""
    doc = json.load(open(path, encoding="utf-8"))
    eps = [(si, e) for si, s in enumerate(doc["series"]) for e in s["eps"]]
    ok = {}
    def probe(item):
        m = resolve(item[1]["w"])
        return item[1]["w"], bool(m and alive(m))
    with cf.ThreadPoolExecutor(workers) as ex:
        for n, (w, good) in enumerate(ex.map(probe, eps), 1):
            ok[w] = good
            if n % 200 == 0:
                print(f"episodes {n}/{len(eps)}, alive {sum(ok.values())}", file=sys.stderr)
    kept = []
    for s in doc["series"]:
        s["title"] = clean_title(s["title"])
        s["eps"] = [e for e in s["eps"] if ok.get(e["w"])]
        if s["eps"]:
            kept.append(s)
    doc["series"], doc["updated"] = kept, datetime.date.today().isoformat()
    with open(path, "w", encoding="utf-8") as fh:
        json.dump(doc, fh, ensure_ascii=False, indent=1)
    print(f"recheck {path}: {len(kept)} series, {sum(len(s['eps']) for s in kept)}/{len(eps)} episodes alive", file=sys.stderr)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--pages", type=int, default=200)
    ap.add_argument("--workers", type=int, default=6)
    ap.add_argument("--out", default="catalog/fairy.json")
    ap.add_argument("--recheck", action="store_true", help="probe every episode of --out in place")
    a = ap.parse_args()
    if a.recheck:
        return recheck(a.out, a.workers)
    series = list_series(a.pages)
    kept = []
    with cf.ThreadPoolExecutor(a.workers) as ex:
        futs = {ex.submit(series_entry, u, t): (i, u) for i, (u, t) in enumerate(series)}
        for n, f in enumerate(cf.as_completed(futs), 1):
            i, u = futs[f]
            try:
                r = f.result()
            except Exception as e:
                r = None
                print(f"ERR {u}: {e}", file=sys.stderr)
            if r:
                kept.append((i, r))
            if n % 25 == 0:
                print(f"probed {n}/{len(series)}, alive {len(kept)}", file=sys.stderr)
    kept.sort()
    doc = {"version": 1, "updated": datetime.date.today().isoformat(), "series": [r for _, r in kept]}
    with open(a.out, "w", encoding="utf-8") as fh:
        json.dump(doc, fh, ensure_ascii=False, indent=1)
    print(f"wrote {a.out}: {len(kept)}/{len(series)} series alive", file=sys.stderr)


if __name__ == "__main__":
    main()
