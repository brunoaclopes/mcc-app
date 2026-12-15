"""Shared helpers for writing and validating mcc-recipe/1 documents (no third-party dependencies)."""
from __future__ import annotations

import json
import re
from pathlib import Path

FORMAT = "mcc-recipe/1"
MODES = {"run", "turbo", "knead", "roast", "steam"}
TEMPS_C = {0, 37, 45, 50, 55, 60, 65, 70, 75, 80, 85, 90, 95, 100, 105, 110, 115, 120, 125, 130}


def slug(text: str) -> str:
    s = re.sub(r"[^a-z0-9]+", "-", text.lower()).strip("-")
    return s[:60] or "recipe"


MAX_SECONDS = 99 * 60
MAX_LONG_SECONDS = 12 * 3600  # long low-temperature segments: slow cooking, sous-vide, fermentation
LONG_MAX_TEMP_C = 95


def max_seconds(mode: str | None, seg: dict) -> int:
    """A run segment heated to 95 degC or less at speed 0-1 may last 12 h (the machine runs it only with long
    programs switched on); everything else 99 min. Mirrors Recipe.maxSeconds in the app."""
    t, sp = seg.get("tempC", 0) or 0, seg.get("speed", 0) or 0
    if mode == "run" and 0 < t <= LONG_MAX_TEMP_C and sp <= 1:
        return MAX_LONG_SECONDS
    return MAX_SECONDS


# ---------------------------------------------------------------- mcc-recipe/2: one file, every language

FORMAT2 = "mcc-recipe/2"
ENGLISH = "en"
LANG_RE = re.compile(r"^[a-z]{2,3}$")
# what must match across languages leaves these out (and every text)
LANGUAGE_FIELDS = ("id", "language", "languages", "format")


def map_texts(r: dict, f) -> dict:
    """A copy of recipe [r] with f(value) for every human text: title, servings, tags, ingredient group names and items,
    step texts and notes (absent and null ones left alone). Same fields and order as MultiRecipe.mapTexts in the app."""
    out = dict(r)

    def field(d: dict, k: str):
        if d.get(k) is not None:
            d[k] = f(d[k])

    def lst(d: dict, k: str):
        if isinstance(d.get(k), list):
            d[k] = [v if v is None else f(v) for v in d[k]]

    field(out, "title")
    field(out, "servings")
    lst(out, "tags")
    if isinstance(out.get("ingredients"), list):
        groups = []
        for g in out["ingredients"]:
            if isinstance(g, dict):
                g = dict(g)
                field(g, "group")
                if isinstance(g.get("items"), list):
                    g["items"] = [dict(i, **({"text": f(i["text"])} if i.get("text") is not None else {}))
                                  if isinstance(i, dict) else i for i in g["items"]]
            groups.append(g)
        out["ingredients"] = groups
    if isinstance(out.get("steps"), list):
        out["steps"] = [dict(s, **({"text": f(s["text"])} if s.get("text") is not None else {}))
                        if isinstance(s, dict) else s for s in out["steps"]]
    lst(out, "notes")
    return out


def texts(r: dict) -> list:
    """Every text of [r], in map_texts order."""
    found = []
    map_texts(r, lambda v: found.append(v) or v)
    return found


def pick(v, lang: str):
    """A text in [lang]: a plain string is the same in every language; a {lang: text} map gives [lang], else English,
    else any language it has."""
    if isinstance(v, dict):
        return v.get(lang, v.get(ENGLISH, next(iter(v.values()), "")))
    return v


def pick_language(languages: list, lang: str) -> str | None:
    if lang in languages:
        return lang
    if ENGLISH in languages:
        return ENGLISH
    return languages[0] if languages else None


def languages_of(r: dict) -> list:
    if r.get("format") == FORMAT2:
        return [x for x in r.get("languages") or [] if isinstance(x, str)]
    return [r["language"]] if isinstance(r.get("language"), str) else []


def resolve(r: dict, lang: str) -> dict:
    """The mcc-recipe/1 document of [r] in [lang] (what the apps show): a mcc-recipe/1 recipe is returned as it is."""
    if r.get("format") != FORMAT2:
        return r
    out = map_texts(r, lambda v: pick(v, lang))
    out["format"] = FORMAT
    out["language"] = pick_language(languages_of(r), lang) or lang
    out.pop("languages", None)
    return out


def structure(r: dict) -> dict:
    """[r] without its words, id and language: what every language of a recipe shares (steps, amounts, settings, photo)."""
    return {k: v for k, v in map_texts(r, lambda _: "·").items() if k not in LANGUAGE_FIELDS}


def merge(versions: list, key: str) -> dict:
    """One mcc-recipe/2 recipe from the same recipe in several languages (mcc-recipe/1 documents, one per language);
    ValueError when they differ in anything but their words."""
    if not versions:
        raise ValueError(f"{key}: no recipe")
    langs = [v.get("language") for v in versions]
    if len(set(langs)) != len(langs) or not all(isinstance(x, str) and LANG_RE.match(x) for x in langs):
        raise ValueError(f"{key}: every version needs its own language")
    base = versions[0]
    for v in versions[1:]:
        if structure(v) != structure(base):
            diff = sorted(k for k in set(structure(v)) | set(structure(base)) if structure(v).get(k) != structure(base).get(k))
            raise ValueError(f"{key}: the {v['language']} version differs from the {base['language']} one in more "
                             f"than its words ({', '.join(diff)})")
    its = [iter(texts(v)) for v in versions]
    out = map_texts(base, lambda _: {lang: next(it) for lang, it in zip(langs, its)})
    out.pop("language", None)
    merged = {"format": FORMAT2, "id": key, "languages": langs}
    merged.update({k: v for k, v in out.items() if k not in ("format", "id")})
    return merged


def add_language(r: dict, lang: str, version: dict) -> dict:
    """mcc-recipe/2 recipe [r] with the texts of [version] (a mcc-recipe/1 document) as language [lang]."""
    langs = languages_of(r)
    if structure(version) != structure(resolve(r, langs[0] if langs else ENGLISH)):
        raise ValueError(f"{r.get('id')}: the {lang} texts do not match the recipe")
    new = iter(texts(version))

    def add(v):
        m = dict(v) if isinstance(v, dict) else {x: v for x in langs}
        m[lang] = next(new)
        return m
    out = map_texts(r, add)
    out["languages"] = langs + ([lang] if lang not in langs else [])
    return out


def _validate_v2(r: dict) -> list[str]:
    p: list[str] = []
    langs = r.get("languages")
    if not isinstance(langs, list) or not langs or not all(isinstance(x, str) and LANG_RE.match(x) for x in langs):
        return ['languages must list the language codes the recipe has, e.g. ["en", "pt"]']
    if len(set(langs)) != len(langs):
        p.append("a language is listed twice")
    if "language" in r:
        p.append("a mcc-recipe/2 recipe has languages, not language")
    for t in texts(r):
        if isinstance(t, dict):
            if not all(isinstance(k, str) and LANG_RE.match(k) and isinstance(v, str) for k, v in t.items()):
                p.append(f"a text must be a string or {{\"<language>\": \"…\"}}: {str(t)[:60]}")
            elif missing := [x for x in langs if x not in t]:
                p.append(f"no {', '.join(missing)} text for {str(next(iter(t.values()), ''))[:40]!r} (languages lists it)")
        elif not isinstance(t, str):
            p.append(f"a text must be a string or {{\"<language>\": \"…\"}}: {str(t)[:60]}")
    if p:
        return p[:5]
    for lang in langs:
        p += [f"{lang}: {x}" for x in validate(resolve(r, lang))]
    return p


def validate(r: dict) -> list[str]:
    """Returns a list of problems (empty = valid). Mirrors what the app's parser accepts."""
    if isinstance(r, dict) and r.get("format") == FORMAT2:
        return _validate_v2(r)
    p: list[str] = []
    if r.get("format") != FORMAT:
        p.append(f"format must be {FORMAT} or {FORMAT2}")
    for k in ("id", "title"):
        if not isinstance(r.get(k), str) or not r[k].strip():
            p.append(f"{k} missing")
    if not re.fullmatch(r"[A-Za-z0-9._-]+", r.get("id", "") or ""):
        p.append("id may only contain letters, digits, . _ -")
    steps = r.get("steps")
    if not isinstance(steps, list) or not steps:
        p.append("steps missing")
        return p
    for i, s in enumerate(steps, 1):
        t = s.get("type")
        if t == "instruction":
            if not s.get("text"):
                p.append(f"step {i}: instruction without text")
        elif t == "weigh":
            g = s.get("grams")
            if not isinstance(g, int) or g <= 0 or g > 5000:
                p.append(f"step {i}: grams must be 1..5000")
        elif t == "machine":
            if s.get("mode") not in MODES:
                p.append(f"step {i}: bad mode {s.get('mode')}")
            segs = s.get("segments")
            if not isinstance(segs, list) or not segs:
                p.append(f"step {i}: segments missing")
                continue
            for j, g in enumerate(segs, 1):
                sec = g.get("seconds")
                mx = max_seconds(s.get("mode"), g)
                if not isinstance(sec, int) or sec <= 0 or sec > mx:
                    p.append(f"step {i}.{j}: seconds must be 1..{mx}")
                if not 0 <= g.get("speed", 0) <= 10:
                    p.append(f"step {i}.{j}: speed must be 0..10")
                if g.get("tempC", 0) not in TEMPS_C:
                    p.append(f"step {i}.{j}: tempC {g.get('tempC')} is not a machine level")
        else:
            p.append(f"step {i}: unknown type {t}")
    return p


def write(r: dict, out_dir: Path) -> Path:
    problems = validate(r)
    if problems:
        raise ValueError(f"{r.get('id')}: " + "; ".join(problems))
    out_dir.mkdir(parents=True, exist_ok=True)
    path = out_dir / f"{r['id']}.json"
    path.write_text(json.dumps(r, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    return path
