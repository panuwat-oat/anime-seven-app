"""Detect OP / ED windows per episode from audio, for catalog/youtube.json.

The OP (and ED) song repeats in every episode of a season, while the story audio does not.
So: find a long (>=60 s) stretch of audio shared by two episodes -> that is the song; then
slide that reference over every episode to find where it starts.

Input: 8 kHz mono WAVs named <videoId>.wav (see fetch steps in the commit/CLAUDE.md).
Usage: python tools/detect_op_ed.py <wav_dir> [--series=dr-stone] [--write]   (--write updates catalog/youtube.json)
Do not --write re-zero: its values were corrected by eye (songs play over the story, scenes follow the credits).
"""
import json
import sys
import wave
from pathlib import Path

import numpy as np

SR = 8000
HOP = 800          # 0.1 s per frame
WIN = 2048
FPS = SR / HOP
HEAD = 9 * 60      # search OP in the first 9 min
TAIL = 4 * 60      # search ED in the last 4 min
MIN_SONG = 60      # a shared stretch must be >= 60 s to count as the OP
MIN_SCORE = 0.7    # mean similarity for a reference hit (real hits are 0.83-1.00)
MAX_AFTER_ED = 25  # seconds of audio allowed after the ED (the preview)
MIN_ED = 30        # ED often starts under the last scene, so less of it is clean

CATALOG = Path(__file__).resolve().parent.parent / "catalog" / "youtube.json"


def load(path):
    with wave.open(str(path)) as w:
        assert w.getframerate() == SR and w.getnchannels() == 1
        return np.frombuffer(w.readframes(w.getnframes()), dtype=np.int16).astype(np.float32) / 32768


_edges = np.geomspace(150, 3800, 33)
_bins = np.fft.rfftfreq(WIN, 1 / SR)
_band_of = np.digitize(_bins, _edges) - 1


def features(x):
    """Per 0.1 s frame: 32 log band energies, z-scored across bands; quiet frames -> 0."""
    n = 1 + (len(x) - WIN) // HOP
    if n <= 0:
        return np.zeros((0, 32), np.float32)
    idx = np.arange(WIN)[None, :] + HOP * np.arange(n)[:, None]
    spec = np.abs(np.fft.rfft(x[idx] * np.hanning(WIN), axis=1)) ** 2
    bands = np.zeros((n, 32), np.float32)
    for b in range(32):
        m = _band_of == b
        bands[:, b] = spec[:, m].sum(1)
    energy = bands.sum(1)
    f = np.log(bands + 1e-9)
    f = (f - f.mean(1, keepdims=True)) / (f.std(1, keepdims=True) + 1e-6)
    loud = energy > np.percentile(energy, 20) * 0.5 + 1e-7
    f[~loud] = 0
    return f / np.sqrt(32)


def smooth(v, k=21):
    return np.convolve(v, np.ones(k) / k, mode="same")


def drop_short_runs(mask, min_run):
    """Clear True runs shorter than min_run (a short shared sting like a title-card jingle is not the song)."""
    m = mask.copy()
    padded = np.concatenate([[0], m.astype(np.int8), [0]])
    diff = np.diff(padded)
    for a, b in zip(np.where(diff == 1)[0], np.where(diff == -1)[0]):
        if b - a < min_run:
            m[a:b] = False
    return m


def close_gaps(mask, max_gap):
    """Fill runs of False no longer than max_gap that sit between True runs (a quiet beat inside a song)."""
    m = drop_short_runs(mask, int(8 * FPS))
    idx = np.where(m)[0]
    if len(idx) < 2:
        return m
    gaps = np.where(np.diff(idx) > 1)[0]
    for g in gaps:
        a, b = idx[g], idx[g + 1]
        if b - a - 1 <= max_gap:
            m[a:b] = True
    return m


def shared_song(a, b, min_len=MIN_SONG):
    """Longest diagonal stretch where a[i] ~ b[i+k]. Returns (start_a, start_b, length) in frames or None."""
    S = a @ b.T
    best = None
    na, nb = S.shape
    for k in range(-na + 1, nb):
        d = np.diagonal(S, offset=k)
        if len(d) < min_len * FPS:
            continue
        good = close_gaps(smooth(d) > 0.55, int(4 * FPS))
        # longest run of good
        padded = np.concatenate([[0], good.astype(np.int8), [0]])
        diff = np.diff(padded)
        starts, ends = np.where(diff == 1)[0], np.where(diff == -1)[0]
        if not len(starts):
            continue
        j = np.argmax(ends - starts)
        L = ends[j] - starts[j]
        if L >= min_len * FPS and (best is None or L > best[2]):
            i0 = starts[j]
            sa, sb = (i0, i0 + k) if k >= 0 else (i0 - k, i0)
            best = (sa, sb, L)
    return best


def locate(ref, tgt):
    """Best offset of ref inside tgt and its mean frame similarity."""
    if len(tgt) < len(ref):
        return None, 0.0
    S = ref @ tgt.T
    n, m = S.shape
    scores = np.array([np.trace(S, offset=k) for k in range(m - n + 1)]) / n
    k = int(np.argmax(scores))
    return k, float(scores[k])


def detect(part_feats, label, min_len):
    """part_feats: list of (vid, feats). Returns {vid: (start_frame, len_frames)} with refs built on the fly."""
    refs = []          # list of feature arrays
    out = {}
    for i, (vid, f) in enumerate(part_feats):
        hit = None
        for r in refs:
            k, sc = locate(r, f)
            if k is not None and sc > MIN_SCORE and (hit is None or sc > hit[2]):
                hit = (k, len(r), sc)
        if hit is None:
            # build a new reference from this episode and a neighbour that shares a song with it
            for j in [i + 1, i - 1, i + 2, i + 3]:
                if 0 <= j < len(part_feats):
                    s = shared_song(f, part_feats[j][1], min_len)
                    if s:
                        sa, _, L = s
                        refs.append(f[sa:sa + L])
                        k, sc = locate(refs[-1], f)
                        hit = (k, L, sc) if sc > MIN_SCORE else None
                        print(f"  [{label}] new reference from {vid} + {part_feats[j][0]}: {L / FPS:.1f}s", file=sys.stderr)
                        break
        if hit:
            out[vid] = hit
        print(f"  [{label}] {vid}: " + (f"{hit[0] / FPS:7.1f}s  len {hit[1] / FPS:5.1f}s  score {hit[2]:.2f}" if hit else "none"), file=sys.stderr)
    return out


def main():
    wav_dir = Path(sys.argv[1])
    write = "--write" in sys.argv
    cat = json.loads(CATALOG.read_text(encoding="utf-8"))
    key = next((a.split("=", 1)[1] for a in sys.argv if a.startswith("--series=")), "dr-stone")
    series = next(s for s in cat["series"] if s["key"] == key)
    result = {}
    for season in series["seasons"]:
        vids = [v["id"] for v in season["videos"]]
        heads, tails, durs = [], [], {}
        for vid in vids:
            p = wav_dir / f"{vid}.wav"
            if not p.exists():
                print(f"missing {p}", file=sys.stderr)
                continue
            x = load(p)
            durs[vid] = len(x) / SR
            heads.append((vid, features(x[: HEAD * SR])))
            tails.append((vid, features(x[-TAIL * SR:])))
        print(f"== {season['name']}", file=sys.stderr)
        ops = detect(heads, "OP", MIN_SONG)
        eds = detect(tails, "ED", MIN_ED)
        for vid in vids:
            r = {}
            if vid in ops:
                k, L, _ = ops[vid]
                r["op"] = [int(round(k / FPS)), int(round((k + L) / FPS))]
            if vid in eds:
                k, L, _ = eds[vid]
                tail_start = durs[vid] - TAIL
                before_end = durs[vid] - (tail_start + k / FPS)
                # ED followed only by the next-episode preview -> skip it; a longer tail is a post-credits scene, keep it
                # (ed 0 = wait for the real end instead of the series default)
                r["ed"] = int(round(before_end)) if before_end - L / FPS <= MAX_AFTER_ED else 0
            result[vid] = r
    print(json.dumps(result, indent=1))
    if write:
        for season in series["seasons"]:
            for v in season["videos"]:
                v.pop("op", None)
                v.pop("ed", None)
                v.update(result.get(v["id"], {}))
        text = json.dumps(cat, ensure_ascii=False, indent=1) + "\n"
        CATALOG.write_text(text, encoding="utf-8")
        print(f"wrote {CATALOG}", file=sys.stderr)


if __name__ == "__main__":
    main()
