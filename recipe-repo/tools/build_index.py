#!/usr/bin/env python3
"""Validates every recipes/*.json and writes index.json next to the recipes folder.

A recipe is one mcc-recipe/2 file, <key>.json, with every language it has (FORMAT.md); its index entry lists them,
with the title and tags in each. Older mcc-recipe/1 files (<key>-<language>.json, one per language) still work, each
with an entry of its own; tools/merge_languages.py turns them into mcc-recipe/2 files. A recipe may lack a language:
the apps show it in English (or the language it has) and can translate it.

usage: build_index.py [repo_dir]
"""
from __future__ import annotations

import datetime
import hashlib
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "converters"))
sys.path.insert(0, str(Path(__file__).resolve().parent))
import blurhash  # noqa: E402
import mcc_format  # noqa: E402

try:  # optional: without Pillow the index just has no "blurhash" fields
    from PIL import Image
except ImportError:  # pragma: no cover
    Image = None

# BlurHash of each photo, kept between runs (the recipe server rebuilds the index every minute)
BLURHASH_CACHE = ".mcc-blurhash.json"

def missing_translations(entries: list[dict], languages=("pt", "en")) -> list[str]:
    """'<key>: no <language> version' for every key that lacks one of [languages] (reported, not an error: the apps
    fall back to English)."""
    have: dict[str, set[str]] = {}
    for e in entries:
        have.setdefault(e["key"], set()).update(e.get("languages") or [e["language"]])
    return [f"{k}: no {lang} version" for k, langs in sorted(have.items()) for lang in languages if lang not in langs]


def duplicate_keys(entries: list[dict]) -> list[str]:
    """Keys that are both a mcc-recipe/2 file and mcc-recipe/1 files, or mcc-recipe/1 files with the same language."""
    seen: dict[tuple, str] = {}
    out = []
    for e in entries:
        for lang in e.get("languages") or [e["language"]]:
            k = (e["key"], lang)
            if k in seen:
                out.append(f"{e['key']}: {lang} is in both {seen[k]} and {e['file']}")
            seen[k] = e["file"]
    return out


def entry(r: dict, name: str, raw: bytes) -> dict:
    """The index entry of a valid recipe file: for mcc-recipe/2 also its languages, and title and tags in each."""
    if r.get("format") == mcc_format.FORMAT2:
        langs = mcc_format.languages_of(r)
        main = mcc_format.pick_language(langs, mcc_format.ENGLISH)
        shown = {lang: mcc_format.resolve(r, lang) for lang in langs}
        e = {"id": r["id"], "key": r["id"], "title": shown[main]["title"], "language": main, "languages": langs,
             "titles": {lang: v["title"] for lang, v in shown.items()},
             "tags": shown[main].get("tags", []),
             "tagsByLanguage": {lang: v.get("tags", []) for lang, v in shown.items()}}
    else:
        lang = r["language"]
        e = {"id": r["id"], "key": r["id"][:-len(lang) - 1], "title": r["title"], "language": lang,
             "tags": r.get("tags", [])}
    e.update({"totalMinutes": r.get("totalMinutes"), "image": r.get("image"),
              "file": f"recipes/{name}", "sha256": hashlib.sha256(raw).hexdigest()})
    return e


def photo_blurhash(repo: Path, image, cache: dict) -> str | None:
    """BlurHash of a photo stored in the repository (images/…); None for web addresses, missing files or no Pillow."""
    if Image is None or not isinstance(image, str) or image.startswith(("http://", "https://")):
        return None
    p = repo / image
    try:
        st = p.stat()
    except OSError:
        return None
    stamp = f"{st.st_size}:{st.st_mtime_ns}"
    hit = cache.get(image)
    if isinstance(hit, list) and len(hit) == 2 and hit[0] == stamp:
        return hit[1]
    try:
        with Image.open(p) as im:
            im.draft("RGB", (128, 96))  # JPEG: decode at a fraction of the size, much faster
            # 64 x 48 is plenty for a blur; much smaller and the format's edge bias (about 2/width) shows
            small = im.convert("RGB").resize((64, 48))
            h = blurhash.encode(list(small.getdata()), 64, 48)
    except Exception:  # noqa: BLE001 - a photo that can't be read just gets no placeholder
        return None
    cache[image] = [stamp, h]
    return h


def main() -> int:
    repo = Path(sys.argv[1] if len(sys.argv) > 1 else Path(__file__).resolve().parent.parent)
    entries, bad = [], 0
    # keys of recipes that an improved copy replaces (source kind "ai-tweak", ref = the original's key)
    replaced = set()
    try:
        cache = json.loads((repo / BLURHASH_CACHE).read_text(encoding="utf-8"))
    except (OSError, ValueError):
        cache = {}
    for p in sorted((repo / "recipes").glob("*.json")):
        raw = p.read_bytes()
        r = json.loads(raw)
        problems = mcc_format.validate(r)
        if problems:
            print(f"INVALID {p.name}: {'; '.join(problems)}", file=sys.stderr)
            bad += 1
            continue
        if p.stem != r["id"]:
            print(f"INVALID {p.name}: file name must be <id>.json", file=sys.stderr)
            bad += 1
            continue
        lang = r.get("language")
        if r.get("format") != mcc_format.FORMAT2 and (not isinstance(lang, str) or not mcc_format.LANG_RE.match(lang)
                                                       or not r["id"].endswith(f"-{lang}")):
            print(f"INVALID {p.name}: a mcc-recipe/1 file needs its language (en, pt…) and an id ending with "
                  f"-<language>", file=sys.stderr)
            bad += 1
            continue
        src = r.get("source") or {}
        if src.get("kind") == "ai-tweak" and src.get("ref"):
            replaced.add(src["ref"])
        entries.append(entry(r, p.name, raw))
        bh = photo_blurhash(repo, r.get("image"), cache)
        if bh:
            entries[-1]["blurhash"] = bh
    hidden = [e for e in entries if e["key"] in replaced]
    entries = [e for e in entries if e["key"] not in replaced]
    if hidden:
        print(f"replaced by an improved copy: {', '.join(sorted({e['key'] for e in hidden}))}", file=sys.stderr)
    for m in missing_translations(entries):
        print(f"note: {m} (shown in English or the language it has)", file=sys.stderr)
    twice = duplicate_keys(entries)
    for m in twice:
        print(f"DUPLICATE {m}", file=sys.stderr)
    entries.sort(key=lambda e: (e["language"], e["title"].lower()))
    index = {"format": "mcc-index/1",
             "generated": datetime.datetime.now(datetime.timezone.utc).isoformat(timespec="seconds"),
             "recipes": entries}
    (repo / "index.json").write_text(json.dumps(index, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    try:
        (repo / BLURHASH_CACHE).write_text(json.dumps(cache, sort_keys=True), encoding="utf-8")
    except OSError:
        pass  # read-only folder: computed again next time
    print(f"index.json: {len(entries)} recipes, {bad} invalid, {len(twice)} duplicates")
    return 1 if bad or twice else 0


if __name__ == "__main__":
    sys.exit(main())
