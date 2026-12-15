"""The words of a recipe, apart from what the machine does (mcc-recipe/2, recipe-repo/FORMAT.md).

A mcc-recipe/2 recipe is one file with every language: each human text (title, servings, tags, ingredient groups and
items, step texts, notes) is a plain string or {"<language>": "…"}, and everything else appears once. The same rules as
recipe-repo/converters/mcc_format.py (kept here so the service works with any recipe repository) and as the apps'
MultiRecipe.
"""
from __future__ import annotations

import re

FORMAT1 = "mcc-recipe/1"
FORMAT2 = "mcc-recipe/2"
ENGLISH = "en"
LANG_RE = re.compile(r"^[a-z]{2,3}$")
NUMBER = re.compile(r"\d+(?:[.,]\d+)?|[½¼¾⅓⅔]")


def map_texts(r: dict, f) -> dict:
    """A copy of [r] with f(value) for every human text (absent and null ones left alone), in the apps' order."""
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
    found = []
    map_texts(r, lambda v: found.append(v) or v)
    return found


def pick(v, lang: str):
    if isinstance(v, dict):
        return v.get(lang, v.get(ENGLISH, next(iter(v.values()), "")))
    return v


def languages_of(r: dict) -> list:
    if r.get("format") == FORMAT2:
        return [x for x in r.get("languages") or [] if isinstance(x, str)]
    return [r["language"]] if isinstance(r.get("language"), str) else []


def resolve(r: dict, lang: str) -> dict:
    """The mcc-recipe/1 document of a mcc-recipe/2 recipe in [lang] (English, or any it has, where it lacks [lang])."""
    if r.get("format") != FORMAT2:
        return r
    langs = languages_of(r)
    out = map_texts(r, lambda v: pick(v, lang))
    out["format"] = FORMAT1
    out["language"] = lang if lang in langs else ENGLISH if ENGLISH in langs else (langs[0] if langs else lang)
    out.pop("languages", None)
    return out


def structure(r: dict) -> dict:
    """[r] without its words, id and language: steps, amounts, settings and photo, which every language shares."""
    return {k: v for k, v in map_texts(r, lambda _: "·").items() if k not in ("id", "language", "languages", "format")}


def shape_problems(r: dict) -> list[str]:
    """What is wrong with the texts and languages of a mcc-recipe/2 recipe (the rest is checked per language)."""
    langs = r.get("languages")
    if not isinstance(langs, list) or not langs or not all(isinstance(x, str) and LANG_RE.match(x) for x in langs):
        return ['languages must list the language codes the recipe has, e.g. ["pt", "en"]']
    p = []
    if len(set(langs)) != len(langs):
        p.append("a language is listed twice")
    for t in texts(r):
        if isinstance(t, dict):
            if not all(isinstance(k, str) and LANG_RE.match(k) and isinstance(v, str) for k, v in t.items()):
                p.append("a text must be a string or {\"<language>\": \"…\"}")
            elif [x for x in langs if x not in t]:
                p.append(f"a text lacks {', '.join(x for x in langs if x not in t)}, which languages lists")
        elif not isinstance(t, str):
            p.append("a text must be a string or {\"<language>\": \"…\"}")
    return list(dict.fromkeys(p))


def merge(by_lang: dict, key: str) -> dict:
    """One mcc-recipe/2 recipe from {lang: mcc-recipe/1 recipe} of the same recipe; ValueError when they differ in more
    than their words."""
    langs = list(by_lang)
    base = by_lang[langs[0]]
    for lang in langs[1:]:
        if structure(by_lang[lang]) != structure(base):
            raise ValueError(f"the {lang} recipe differs from the {langs[0]} one in more than its words")
    its = {lang: iter(texts(r)) for lang, r in by_lang.items()}
    out = map_texts(base, lambda _: {lang: next(it) for lang, it in its.items()})
    out.pop("language", None)
    merged = {"format": FORMAT2, "id": key, "languages": langs}
    merged.update({k: v for k, v in out.items() if k not in ("format", "id")})
    return merged


def numbers(s: str) -> list:
    return sorted(m.replace(",", ".") for m in NUMBER.findall(s or ""))


def apply_texts(base: dict, t: dict, lang: str) -> dict:
    """[base] (a mcc-recipe/1 recipe) with the words of [t], the shape the apps send a translation in:
    {"title", "servings"?, "tags": [], "ingredients": [{"group"?, "items": []}], "steps": [], "notes": []}. Same number
    of everything, the same numbers in every text, empty texts stay empty. ValueError saying what is wrong."""
    if not isinstance(t, dict):
        raise ValueError("texts must be an object")

    def strings(v, what: str, n: int) -> list:
        if not isinstance(v, list) or not all(isinstance(x, str) for x in v):
            raise ValueError(f"{what} must be a list of texts")
        if len(v) != n:
            raise ValueError(f"{what} must have {n} items")
        return v

    def text(src, new, where: str):
        if not isinstance(src, str) or not src.strip():
            return src
        if not isinstance(new, str) or not new.strip():
            raise ValueError(f"{where} is empty")
        if numbers(src) != numbers(new):
            raise ValueError(f"{where} must keep the numbers {numbers(src)}")
        return new

    out = dict(base)
    out["language"] = lang
    title = t.get("title")
    if not isinstance(title, str) or not title.strip():
        raise ValueError("title is empty")
    out["title"] = title
    if base.get("servings") is not None:
        out["servings"] = text(base["servings"], t.get("servings", base["servings"]), "servings")
    out["tags"] = [x or y for x, y in zip(strings(t.get("tags", []), "tags", len(base.get("tags") or [])),
                                          base.get("tags") or [])]
    groups = t.get("ingredients", [])
    if not isinstance(groups, list) or len(groups) != len(base.get("ingredients") or []):
        raise ValueError(f"ingredients must have {len(base.get('ingredients') or [])} groups")
    new_groups = []
    for i, (g, tg) in enumerate(zip(base.get("ingredients") or [], groups), 1):
        if not isinstance(tg, dict):
            raise ValueError(f"ingredient group {i} must be an object")
        items = strings(tg.get("items"), f"ingredient group {i}", len(g.get("items") or []))
        ng = dict(g)
        if g.get("group") is not None:
            ng["group"] = tg.get("group") if isinstance(tg.get("group"), str) and tg["group"].strip() else g["group"]
        ng["items"] = [dict(it, text=text(it.get("text"), x, f"ingredient {i}.{j}"))
                       for j, (it, x) in enumerate(zip(g.get("items") or [], items), 1)]
        new_groups.append(ng)
    if "ingredients" in base:
        out["ingredients"] = new_groups
    steps = strings(t.get("steps"), "steps", len(base.get("steps") or []))
    out["steps"] = [dict(s, text=text(s.get("text"), x, f"step {i}")) if s.get("text") is not None else s
                    for i, (s, x) in enumerate(zip(base["steps"], steps), 1)]
    if "notes" in base or t.get("notes"):
        notes = strings(t.get("notes", []), "notes", len(base.get("notes") or []))
        out["notes"] = [text(n, x, f"note {i}") for i, (n, x) in enumerate(zip(base.get("notes") or [], notes), 1)]
    if structure(out) != structure(base):
        raise ValueError("the translation changed the recipe")
    return out


def add_language(r: dict, lang: str, version: dict) -> dict:
    """mcc-recipe/2 recipe [r] with the texts of [version] (one language, mcc-recipe/1) as [lang]."""
    langs = languages_of(r)
    new = iter(texts(version))

    def add(v):
        m = dict(v) if isinstance(v, dict) else {x: v for x in langs}
        m[lang] = next(new)
        return m
    out = map_texts(r, add)
    out["languages"] = langs + ([lang] if lang not in langs else [])
    return out
