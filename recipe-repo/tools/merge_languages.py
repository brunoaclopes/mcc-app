#!/usr/bin/env python3
"""Turns the mcc-recipe/1 files of a recipe folder (one per language: <key>-en.json, <key>-pt.json) into mcc-recipe/2
files (one per recipe, <key>.json, with every language: FORMAT.md). No AI and no translation: the texts are moved,
nothing else changes.

- Each <key>-<language>.json group becomes recipes/<key>.json; the old files are deleted.
- The languages must be the same recipe: same steps, amounts, machine settings, times and photo. A group that differs
  in anything but its words is left as it is and reported (exit code 1).
- A photo only one language has is kept for all of them; two different photos are a difference.
- A recipe with only one language becomes a mcc-recipe/2 file with that language.
- mcc-recipe/2 files are left alone. Run tools/build_index.py afterwards.

usage: merge_languages.py [repo_dir] [--dry-run]
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "converters"))
import mcc_format  # noqa: E402

# the order of the languages in a merged file: English first (the apps' fallback), then these, then the rest
ORDER = ("en", "pt")
PHOTO_FIELDS = ("image", "imageSource")


def order(lang: str):
    return (ORDER.index(lang) if lang in ORDER else len(ORDER), lang)


def share_photo(versions: list):
    """A photo (and its source) only some languages have goes to all of them."""
    for k in PHOTO_FIELDS:
        have = {v.get(k) for v in versions if v.get(k)}
        if len(have) == 1:
            for v in versions:
                v[k] = next(iter(have))


def groups(recipes_dir: Path) -> tuple[dict, list]:
    """{key: [(path, recipe)]} of the mcc-recipe/1 files, and the problems of files that can't be read."""
    out: dict[str, list] = {}
    problems = []
    for p in sorted(recipes_dir.glob("*.json")):
        try:
            r = json.loads(p.read_text(encoding="utf-8"))
        except ValueError as e:
            problems.append(f"{p.name}: not JSON ({e})")
            continue
        if not isinstance(r, dict) or r.get("format") != mcc_format.FORMAT:
            continue
        lang = r.get("language")
        rid = r.get("id") or ""
        if not isinstance(lang, str) or not rid.endswith(f"-{lang}"):
            problems.append(f"{p.name}: id {rid!r} does not end with its language -{lang}")
            continue
        out.setdefault(rid[:-len(lang) - 1], []).append((p, r))
    return out, problems


def merge_group(key: str, files: list) -> dict:
    """The mcc-recipe/2 recipe for one key; ValueError when its languages are not the same recipe."""
    versions = [dict(r) for _, r in sorted(files, key=lambda f: order(f[1]["language"]))]
    share_photo(versions)
    merged = mcc_format.merge(versions, key)
    problems = mcc_format.validate(merged)
    if problems:
        raise ValueError(f"{key}: {'; '.join(problems[:3])}")
    return merged


def main(argv: list) -> int:
    dry = "--dry-run" in argv
    args = [a for a in argv[1:] if not a.startswith("--")]
    repo = Path(args[0] if args else Path(__file__).resolve().parent.parent)
    recipes = repo / "recipes"
    found, problems = groups(recipes)
    merged = 0
    for key, files in sorted(found.items()):
        target = recipes / f"{key}.json"
        if target.exists():
            problems.append(f"{key}: {target.name} exists already; merge by hand")
            continue
        try:
            r = merge_group(key, files)
        except ValueError as e:
            problems.append(str(e))
            continue
        langs = ", ".join(r["languages"])
        print(f"{key}: {langs}" + (" (dry run)" if dry else ""))
        if dry:
            continue
        target.write_text(json.dumps(r, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
        for p, _ in files:
            p.unlink()
        merged += 1
    for p in problems:
        print(f"NOT MERGED {p}", file=sys.stderr)
    print(f"{merged} recipes merged, {len(problems)} left as they were")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
