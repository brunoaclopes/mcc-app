"""POST /v1/recipes: adds a phone-imported recipe (one mcc-recipe/2 file, every language) to the private recipe
repository. POST /v1/recipes/<key>/translations: adds a language to a recipe of the repository (a translation made in
the apps: only its words).

Contract: docs/RECIPE-UPLOAD.md. Checks here first (key, id, languages, texts, machine limits; for a translation the
same shape and numbers as the recipe), then the repository's own tools/build_index.py decides, as the repository build
does. The result is committed and pushed, and MCC_DEPLOY_CMD (if set) runs in the background.

With MCC_STORE=folder (the all-in-one Docker image) there is no git: the recipe folder is checked with the same
build_index.py in a scratch copy, and the files are written into it; the web server picks them up on its next check.
"""
from __future__ import annotations

import copy
import hashlib
import importlib
import io
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import threading
import urllib.request
from pathlib import Path

import recipe_text
from common import Problem, PublicOnlyRedirects, log, public_host

LANGUAGES = ("pt", "en")  # what older apps send: one recipe in each
REQUIRED_LANGUAGE = "en"  # every uploaded recipe has English: the apps show it where a recipe lacks their language
LANG_RE = recipe_text.LANG_RE
# keys a translation may be sent for: any recipe of the repository
ANY_KEY_RE = re.compile(r"^[a-z0-9][a-z0-9._-]{0,100}$")
KEY_RE = re.compile(r"^web-[a-z0-9-]{1,60}$")
MAX_IMAGE = 10 * 1024 * 1024
W, H = 640, 400  # photo size used by the recipe repository (tools/fetch_images.py)

# obvious tag synonyms -> tags the repository may have (one name, or a tuple of names tried in order). A synonym is
# used only when the repository's index already has that tag (written with "&" or "and"/"e", in any case), so every
# repository keeps its own tag names; anything else is matched to the repository's tags case-insensitively, or kept
# as the AI wrote it.
_DIPS_EN = ("Sauces & dips", "Dips and spreads")
TAG_SYNONYMS = {
    "en": {"vegetarian": "Vegetarian & Vegan", "vegan": "Vegetarian & Vegan", "dessert": "Desserts",
           "sauce": _DIPS_EN, "sauces": _DIPS_EN, "dip": _DIPS_EN, "dips": _DIPS_EN, "spread": _DIPS_EN,
           "spreads": _DIPS_EN, "sauces & dips": "Dips and spreads", "soup": "Soups",
           "bread": "Baking", "cake": "Baking", "pastry": "Baking", "seafood": "Fish", "fish & seafood": "Fish",
           "salad": "Salads", "pasta & noodles": "Pasta", "noodles": "Pasta", "beef": "Meat", "pork": "Meat",
           "chicken": "Meat", "lamb": "Meat", "one pot": "One-Pot", "all in one": "All-in-One"},
    "pt": {"vegetariano": "Vegetariano e vegano", "vegano": "Vegetariano e vegano", "sobremesa": "Sobremesas",
           "doces": "Sobremesas", "molho": "Molhos", "pão": "Pastelaria e padaria", "bolos": "Pastelaria e padaria",
           "pastelaria": "Pastelaria e padaria", "marisco": "Peixe", "peixe e marisco": "Peixe", "salada": "Saladas",
           "massa": "Massas", "vaca": "Carne", "porco": "Carne", "frango": "Carne", "borrego": "Carne",
           "sopa": "Sopas", "patê": "Patês e pastas", "patês": "Patês e pastas", "pastas": "Patês e pastas",
           "one pot": "One-Pot", "all in one": "All-in-One"},
}


# ---------------------------------------------------------------- checks (before the repository's own)

def machine_limits(r: dict) -> list[str]:
    """The machine's hard limits (FORMAT.md). The apps fit recipes to them already; this is the second line."""
    out = []
    for i, s in enumerate(r.get("steps") or [], 1):
        if not isinstance(s, dict) or s.get("type") != "machine":
            continue
        for j, g in enumerate(s.get("segments") or [], 1):
            if not isinstance(g, dict):
                continue
            speed, temp, sec = g.get("speed", 0) or 0, g.get("tempC", 0) or 0, g.get("seconds", 0) or 0
            if s.get("mode") == "run" and temp and speed > 3:
                out.append(f"step {i}.{j}: speed {speed} while heating (max 3)")
            if g.get("reverse") and speed > 3:
                out.append(f"step {i}.{j}: speed {speed} in reverse (max 3)")
            if speed > 6 and sec > 900:
                out.append(f"step {i}.{j}: more than 15 min above speed 6")
            if s.get("mode") == "turbo" and sec > 10:
                out.append(f"step {i}.{j}: turbo segments last at most 10 s")
    return out


def structure(r: dict):
    steps = [{k: v for k, v in s.items() if k != "text"} if isinstance(s, dict) else s for s in r.get("steps") or []]
    groups = [len(g.get("items") or []) if isinstance(g, dict) else 0 for g in r.get("ingredients") or []]
    return steps, groups


def repo_validator(repo: Path):
    """The recipe repository's own converters/mcc_format.validate, if the template still has it."""
    if not (repo / "converters" / "mcc_format.py").is_file():
        return None
    sys.path.insert(0, str(repo / "converters"))
    try:
        mod = importlib.reload(importlib.import_module("mcc_format"))
        return getattr(mod, "validate", None)
    except Exception as e:  # noqa: BLE001 - build_index.py still decides
        log(f"repository validator not usable: {e}")
        return None
    finally:
        sys.path.pop(0)


def check_languages(r: dict, repo: Path, what: str = "the recipe"):
    """Every language of mcc-recipe/2 recipe [r] through the repository's validator and the machine limits."""
    shape = recipe_text.shape_problems(r)
    if shape:
        raise Problem(422, f"{what} is not valid: {'; '.join(shape[:3])}")
    validate = repo_validator(repo)
    limits = machine_limits(r)  # the settings are the same in every language
    if limits:
        raise Problem(422, f"{what} is not valid: {'; '.join(limits[:3])}")
    for lang in recipe_text.languages_of(r):
        problems = validate(recipe_text.resolve(r, lang)) if validate else []
        if problems:
            raise Problem(422, f"{what} ({lang}) is not valid: {'; '.join(problems[:3])}")


def check(body, repo: Path):
    """Returns (key, mcc-recipe/2 recipe) or raises Problem(422). The body holds "recipe" (mcc-recipe/2, every language
    in one) or, from older apps, "recipes" (one mcc-recipe/1 recipe in Portuguese and one in English), which become one."""
    if not isinstance(body, dict):
        raise Problem(422, "the body must be a JSON object with key and recipe")
    key, recipe, recipes = body.get("key"), body.get("recipe"), body.get("recipes")
    if not isinstance(key, str) or not KEY_RE.fullmatch(key):
        raise Problem(422, "key must look like web-<lowercase-words-with-dashes> (at most 60 characters)")
    if recipe is None:
        recipe = legacy_pair(key, recipes)
    if not isinstance(recipe, dict) or recipe.get("format") != recipe_text.FORMAT2:
        raise Problem(422, f"recipe must be a {recipe_text.FORMAT2} recipe")
    if recipe.get("id") != key:
        raise Problem(422, f"the recipe's id must be {key}")
    if REQUIRED_LANGUAGE not in recipe_text.languages_of(recipe):
        raise Problem(422, "the recipe must have English among its languages (the apps' fallback)")
    check_languages(recipe, repo)
    return key, recipe


def legacy_pair(key: str, recipes) -> dict:
    """The Portuguese and English mcc-recipe/1 recipes older apps send, as one mcc-recipe/2 recipe."""
    if not isinstance(recipes, list) or len(recipes) != 2 or not all(isinstance(r, dict) for r in recipes):
        raise Problem(422, "recipes must hold exactly two recipes, one in Portuguese and one in English")
    by_lang = {r.get("language"): r for r in recipes}
    if set(by_lang) != set(LANGUAGES):
        raise Problem(422, "recipes must hold exactly one Portuguese (pt) and one English (en) recipe")
    for lang, r in by_lang.items():
        if r.get("id") != f"{key}-{lang}":
            raise Problem(422, f"the {lang} recipe's id must be {key}-{lang}")
    if structure(by_lang["pt"]) != structure(by_lang["en"]):
        raise Problem(422, "the Portuguese and English recipes must have the same steps, amounts and settings")
    if by_lang["pt"].get("image") != by_lang["en"].get("image"):
        raise Problem(422, "both languages must use the same photo")
    try:
        return recipe_text.merge({lang: by_lang[lang] for lang in LANGUAGES}, key)
    except ValueError as e:
        raise Problem(422, str(e)) from None


def _loose(tag: str) -> str:
    """'Vegetarian & Vegan', 'vegetarian and vegan' and 'Vegetariano e vegano' style spellings compare equal."""
    words = re.sub(r"[^\w&]+", " ", tag.casefold()).split()
    return " ".join("&" if w in ("&", "and", "e") else w for w in words)


def _index_tags(e: dict, lang: str) -> list:
    """The tags of an index entry in [lang]: mcc-recipe/2 entries have them per language, older ones have one language."""
    by_lang = e.get("tagsByLanguage")
    if isinstance(by_lang, dict):
        return by_lang.get(lang) or []
    return e.get("tags") or [] if e.get("language") == lang else []


def map_tags(r: dict, repo: Path):
    """The tags of mcc-recipe/2 recipe [r] spelled as the repository already has them, in each language. [repo] is the
    repository folder (its index.json), or the index.json file itself."""
    index_file = repo if repo.suffix == ".json" else repo / "index.json"
    try:
        index = json.loads(index_file.read_text(encoding="utf-8")).get("recipes") or []
    except (OSError, ValueError, AttributeError):
        index = []
    langs = recipe_text.languages_of(r)

    def mapped(t: str, lang: str) -> str:
        known = {_loose(x): x for e in index if isinstance(e, dict)
                 for x in _index_tags(e, lang) if isinstance(x, str) and x.strip()}
        synonyms = TAG_SYNONYMS.get(lang, {}).get(t.strip().casefold()) or ()
        synonyms = (synonyms,) if isinstance(synonyms, str) else synonyms
        return known.get(_loose(t)) or next((known[_loose(x)] for x in synonyms if _loose(x) in known), None) or t.strip()

    out, seen = [], set()
    for t in r.get("tags") or []:
        by_lang = {lang: recipe_text.pick(t, lang) for lang in langs}
        if not all(isinstance(v, str) and v.strip() for v in by_lang.values()):
            continue
        tag = {lang: mapped(v, lang) for lang, v in by_lang.items()}
        if tuple(tag.values()) not in seen:
            seen.add(tuple(tag.values()))
            out.append(tag)
    r["tags"] = out[:12]


# ---------------------------------------------------------------- photo

def store_photo(url: str, repo: Path) -> str:
    """Downloads a public http(s) photo into images/ as a 640x400 JPEG; returns its path in the repository."""
    from PIL import Image  # only needed when a recipe has a photo
    Image.MAX_IMAGE_PIXELS = 40_000_000
    if not public_host(url):
        raise OSError("not a public address")
    req = urllib.request.Request(url, headers={"User-Agent": "mcc-recipes/1"})
    with urllib.request.build_opener(PublicOnlyRedirects).open(req, timeout=20) as resp:
        if not resp.headers.get_content_type().startswith("image/"):
            raise OSError(f"not an image ({resp.headers.get_content_type()})")
        if int(resp.headers.get("Content-Length") or 0) > MAX_IMAGE:
            raise OSError("image too large")
        data = resp.read(MAX_IMAGE + 1)
    if len(data) > MAX_IMAGE:
        raise OSError("image too large")
    Image.open(io.BytesIO(data)).verify()
    im = Image.open(io.BytesIO(data)).convert("RGB")
    scale = max(W / im.width, H / im.height)
    im = im.resize((round(im.width * scale), round(im.height * scale)), Image.Resampling.LANCZOS)
    left, top = (im.width - W) // 2, (im.height - H) // 2
    rel = f"images/{hashlib.sha1(url.encode()).hexdigest()[:16]}.jpg"
    (repo / "images").mkdir(exist_ok=True)
    im.crop((left, top, left + W, top + H)).save(repo / rel, "JPEG", quality=80, optimize=True, progressive=False)
    return rel


def photo(r: dict, repo: Path):
    """Stores the recipe's photo in the repository and points the recipe at it; drops it when that fails."""
    image = r.get("image")
    rel = None
    if isinstance(image, str) and image.startswith(("http://", "https://")):
        try:
            rel = store_photo(image, repo)
        except Exception as e:  # noqa: BLE001 - any failure just means no photo
            log(f"photo dropped: {type(e).__name__}: {str(e)[:120]}")
    elif isinstance(image, str) and re.fullmatch(r"images/[A-Za-z0-9._-]+", image) and (repo / image).is_file():
        rel = image
    r.pop("image", None)
    if rel:
        r["image"] = rel
        if rel != image:
            r["imageSource"] = image
    return rel


# ---------------------------------------------------------------- repository and deploy

def recipe_files(key: str) -> list:
    """The files a recipe key may have: one mcc-recipe/2 file, or one per language from before."""
    return [f"recipes/{key}.json"] + [f"recipes/{key}-{lang}.json" for lang in LANGUAGES]


def answer(key: str) -> dict:
    """The reply to an upload: the key, and the id the apps find it under in index.json."""
    return {"key": key, "ids": [key]}


def dump(r: dict) -> str:
    return json.dumps(r, ensure_ascii=False, indent=1) + "\n"


class Uploader:
    def __init__(self, s):
        self.s = s
        self.lock = threading.Lock()  # one upload at a time; the others wait their turn
        self.deploy_lock = threading.Lock()
        self.deploy_pending = False
        self.deploying = False
        env = {**os.environ, "HOME": "/tmp", "GIT_TERMINAL_PROMPT": "0", "PYTHONDONTWRITEBYTECODE": "1",
               "GIT_AUTHOR_NAME": s.git_name, "GIT_COMMITTER_NAME": s.git_name,
               "GIT_AUTHOR_EMAIL": s.git_email, "GIT_COMMITTER_EMAIL": s.git_email}
        if Path(s.ssh_key).is_file():
            ssh = f"ssh -i {s.ssh_key} -o IdentitiesOnly=yes -o BatchMode=yes"
            if Path(s.ssh_known_hosts).is_file():
                ssh += f" -o StrictHostKeyChecking=yes -o UserKnownHostsFile={s.ssh_known_hosts}"
            env["GIT_SSH_COMMAND"] = ssh
        self.env = env
        sys.dont_write_bytecode = True  # importing the repository's converters must not leave files in it

    def git(self, *args, check=True):
        r = subprocess.run(["git", "-C", str(self.s.repo_dir), *args], env=self.env, capture_output=True,
                           text=True, timeout=120)
        if check and r.returncode:
            raise RuntimeError(f"git {args[0]} failed: {(r.stderr or r.stdout).strip()[-300:]}")
        return r

    def sync(self):
        """Makes the clone exactly the remote branch: nothing left over from an earlier failed upload."""
        repo = self.s.repo_dir
        if self.s.store == "folder":
            if not (repo / "recipes").is_dir():
                raise RuntimeError(f"{repo}/recipes not found: mount the recipe folder (recipes/ and images/) there")
            return
        if not (repo / ".git").exists():
            if not self.s.repo_url:
                raise RuntimeError(f"{repo} is not a git clone and MCC_REPO_URL is not set")
            r = subprocess.run(["git", "clone", "-q", "--branch", self.s.git_branch, self.s.repo_url, str(repo)],
                               env=self.env, capture_output=True, text=True, timeout=600)
            if r.returncode:
                raise RuntimeError(f"git clone failed: {r.stderr.strip()[-300:]}")
        self.git("fetch", "-q", "origin", self.s.git_branch)
        self.git("reset", "-q", "--hard", f"origin/{self.s.git_branch}")
        self.git("clean", "-qfd")

    def add(self, body, upload_key: str | None = None) -> dict:
        """Adds the recipe. With [upload_key] (the client's Idempotency-Key), a request that was already committed
        (its reply lost to a timeout, say) gets the same answer again instead of a second copy."""
        with self.lock:
            try:
                return self._add(body, upload_key)
            finally:
                try:
                    self.sync()
                except Exception as e:  # noqa: BLE001
                    log(f"cleanup sync failed: {e}")

    def earlier(self, upload_key: str) -> dict | None:
        """The answer to an upload already committed with this key (the "Upload-Key:" line of its commit)."""
        if self.s.store == "folder":
            return self.remembered(upload_key)
        h = self.git("log", "-n", "1", "-F", f"--grep=Upload-Key: {upload_key}", "--format=%H",
                     f"origin/{self.s.git_branch}").stdout.strip()
        if not h:
            return None
        names = self.git("show", "--name-only", "--format=", h).stdout.split()
        m = next((re.fullmatch(r"recipes/(.+?)(-pt)?\.json", n) for n in names
                  if re.fullmatch(r"recipes/.+\.json", n) and not n.endswith("-en.json")), None)
        if not m:
            return None
        return answer(m.group(1))

    def taken(self, repo: Path, key: str) -> bool:
        return any((repo / f).exists() for f in recipe_files(key))

    def _add(self, body, upload_key: str | None = None) -> dict:
        if self.s.store == "folder":
            return self._add_folder(body, upload_key)
        repo = self.s.repo_dir
        self.sync()
        if upload_key:
            done = self.earlier(upload_key)
            if done:
                log(f"upload {upload_key[:12]} was already added as {done['key']}")
                return done
        key, original = check(body, repo)
        file = f"recipes/{key}.json"
        for attempt in range(2):
            r = copy.deepcopy(original)  # a retry starts again from the uploaded recipe (photo URL included)
            if attempt:
                self.sync()
            if self.taken(repo, key):
                raise Problem(409, "a recipe with this key already exists")
            map_tags(r, repo)
            rel = photo(r, repo)
            (repo / "recipes").mkdir(exist_ok=True)
            (repo / file).write_text(dump(r), encoding="utf-8")
            problem = self.build(repo)
            if problem:
                for f in [file] + ([rel] if rel else []):
                    (repo / f).unlink(missing_ok=True)
                raise Problem(422, f"the recipe repository rejected it: {problem}")
            self.git("add", file, "index.json", *([rel] if rel else []))
            title = " ".join(str(recipe_text.resolve(r, "en").get("title") or key).split())[:80]
            msg = f"Add {title} (phone import)" + (f"\n\nUpload-Key: {upload_key}" if upload_key else "")
            self.git("commit", "-q", "-m", msg)
            if self.git("push", "-q", "origin", f"HEAD:{self.s.git_branch}", check=False).returncode == 0:
                self.deploy()
                return answer(key)
            log(f"push rejected for {key} (attempt {attempt + 1}), retrying on the new {self.s.git_branch}")
        raise RuntimeError("could not push to the recipe repository")

    def build(self, repo: Path) -> str | None:
        """Runs the repository's tools/build_index.py; None when it passes, else its first complaint."""
        b = subprocess.run([sys.executable, "-I", "tools/build_index.py"], cwd=repo, env=self.env,
                           capture_output=True, text=True, timeout=300)
        if b.returncode:
            first = next((ln.strip() for ln in (b.stderr or b.stdout).splitlines()
                          if ln.strip() and not ln.startswith("note:")), "")
            return first[:200] or "build_index.py failed"
        return None

    # ------------------------------------------------------------ translations

    def add_translation(self, key, body) -> dict:
        """Stores a translation made in the apps (only the words: `{"lang": "it", "texts": {...}}`, AiClient.texts) in
        recipe [key]'s file, as one more of its languages. Same checks as an upload: same shape, same numbers, the
        repository's validator and build. A language the recipe has already is not replaced (409)."""
        if not isinstance(key, str) or not ANY_KEY_RE.fullmatch(key):
            raise Problem(404, "no such recipe")
        if not isinstance(body, dict):
            raise Problem(422, "the body must be a JSON object with lang and texts")
        lang = body.get("lang")
        if not isinstance(lang, str) or not LANG_RE.fullmatch(lang):
            raise Problem(422, "lang must be a language code such as it, de or fr")
        with self.lock:
            try:
                return self._add_translation(key, lang, body.get("texts"))
            finally:
                if self.s.store != "folder":
                    try:
                        self.sync()
                    except Exception as e:  # noqa: BLE001
                        log(f"cleanup sync failed: {e}")

    def _add_translation(self, key: str, lang: str, texts) -> dict:
        repo = self.s.repo_dir
        self.sync()
        path = repo / f"recipes/{key}.json"
        if not path.is_file():
            if any((repo / f"recipes/{key}-{x}.json").is_file() for x in LANGUAGES):
                raise Problem(422, "this recipe is still one file per language: run tools/merge_languages.py on the "
                                   "recipe repository first")
            raise Problem(404, "no such recipe")
        before = path.read_text(encoding="utf-8")
        try:
            r = json.loads(before)
        except ValueError:
            raise Problem(422, "the recipe's file is not valid JSON") from None
        if not isinstance(r, dict) or r.get("format") != recipe_text.FORMAT2:
            raise Problem(422, "the recipe's file is not a mcc-recipe/2 recipe")
        langs = recipe_text.languages_of(r)
        if lang in langs:
            raise Problem(409, f"the recipe has {lang} already")
        source = recipe_text.ENGLISH if recipe_text.ENGLISH in langs else (langs[0] if langs else recipe_text.ENGLISH)
        try:
            version = recipe_text.apply_texts(recipe_text.resolve(r, source), texts, lang)
            merged = recipe_text.add_language(r, lang, version)
        except ValueError as e:
            raise Problem(422, f"the translation is not valid: {e}") from None
        check_languages(merged, self.s.tools_dir if self.s.store == "folder" else repo, "the translated recipe")
        title = " ".join(str(recipe_text.resolve(r, "en").get("title") or key).split())[:80]
        if self.s.store == "folder":
            part = path.with_name(f".{path.name}.part")
            try:
                part.write_text(dump(merged), encoding="utf-8")
                part.replace(path)
            except OSError as e:
                raise RuntimeError(f"could not write to {repo}: {e}") from e
            finally:
                part.unlink(missing_ok=True)
            problem = self.check_folder()
            if problem:
                path.write_text(before, encoding="utf-8")
                raise Problem(422, f"the recipe repository rejected it: {problem[:200]}")
            log(f"added {lang} to {key} in {repo}")
            return {"key": key, "languages": merged["languages"]}
        for attempt in range(2):
            if attempt:
                self.sync()
                if not path.is_file() or path.read_text(encoding="utf-8") != before:
                    raise Problem(409, "the recipe changed meanwhile: try again")
            path.write_text(dump(merged), encoding="utf-8")
            problem = self.build(repo)
            if problem:
                raise Problem(422, f"the recipe repository rejected it: {problem}")
            self.git("add", f"recipes/{key}.json", "index.json")
            self.git("commit", "-q", "-m", f"Add the {lang} translation of {title}")
            if self.git("push", "-q", "origin", f"HEAD:{self.s.git_branch}", check=False).returncode == 0:
                self.deploy()
                return {"key": key, "languages": merged["languages"]}
            log(f"push rejected for the {lang} translation of {key} (attempt {attempt + 1}), retrying")
        raise RuntimeError("could not push to the recipe repository")

    # ------------------------------------------------------------ folder mode (no git)

    def keys_file(self) -> Path:
        return self.s.repo_dir / ".mcc-upload-keys.json"

    def remembered(self, upload_key: str) -> dict | None:
        """Folder mode: the answer to an upload already written with this Idempotency-Key, if its file is still there."""
        try:
            key = json.loads(self.keys_file().read_text(encoding="utf-8")).get(upload_key)
        except (OSError, ValueError, AttributeError):
            return None
        if isinstance(key, str) and self.taken(self.s.repo_dir, key):
            return answer(key)
        return None

    def remember(self, upload_key: str, key: str):
        try:
            try:
                known = json.loads(self.keys_file().read_text(encoding="utf-8"))
            except (OSError, ValueError):
                known = {}
            known = dict(list(known.items())[-199:]) if isinstance(known, dict) else {}
            known[upload_key] = key
            self.keys_file().write_text(json.dumps(known), encoding="utf-8")
        except OSError as e:
            log(f"could not remember the upload key: {e}")  # only a retry after a lost reply would add a second copy

    def check_folder(self) -> str | None:
        """Runs the recipe tools' build_index.py over a scratch copy of the folder (links to recipes/ and images/);
        returns None when everything is valid, else its first complaint. The served index.json is not touched."""
        repo = self.s.repo_dir
        stage = Path(tempfile.mkdtemp(prefix="mcc-check-"))
        try:
            for name in ("recipes", "images"):
                if (repo / name).is_dir():
                    (stage / name).symlink_to(repo / name)
            script = self.s.tools_dir / "tools" / "build_index.py"
            b = subprocess.run([sys.executable, "-I", str(script), str(stage)], env=self.env, capture_output=True,
                               text=True, timeout=300)
            if b.returncode:
                return next((ln.strip() for ln in (b.stderr or b.stdout).splitlines()
                             if ln.strip() and not ln.startswith("note:")), "") or "build_index.py failed"
            return None
        finally:
            shutil.rmtree(stage, ignore_errors=True)

    def _add_folder(self, body, upload_key: str | None = None) -> dict:
        repo = self.s.repo_dir
        self.sync()
        if upload_key:
            done = self.remembered(upload_key)
            if done:
                log(f"upload {upload_key[:12]} was already added as {done['key']}")
                return done
        key, r = check(body, self.s.tools_dir)
        if self.taken(repo, key):
            raise Problem(409, "a recipe with this key already exists")
        f = repo / f"recipes/{key}.json"
        map_tags(r, self.s.index_file)
        before = {p.name for p in (repo / "images").glob("*")} if (repo / "images").is_dir() else set()
        rel = photo(r, repo)
        part = f.with_name(f".{f.name}.part")
        try:
            part.write_text(dump(r), encoding="utf-8")
            part.replace(f)
        except OSError as e:
            raise RuntimeError(f"could not write to {repo}: {e} (is the folder writable by this container's user?)") from e
        finally:
            part.unlink(missing_ok=True)
        problem = self.check_folder()
        if problem:
            f.unlink(missing_ok=True)
            if rel and Path(rel).name not in before:  # a photo another recipe already uses stays
                (repo / rel).unlink(missing_ok=True)
            raise Problem(422, f"the recipe repository rejected it: {problem[:200]}")
        if upload_key:
            self.remember(upload_key, key)
        log(f"added {key} to {repo}; the recipe server shows it at its next check")
        return answer(key)

    def deploy(self):
        """Runs MCC_DEPLOY_CMD in the background. While it runs, later uploads share one more run after it."""
        if not self.s.deploy_cmd:
            return
        with self.deploy_lock:
            if self.deploying:
                self.deploy_pending = True
                return
            self.deploying = True
        threading.Thread(target=self._deploy_loop, daemon=True).start()

    def _deploy_loop(self):
        while True:
            r = subprocess.run(["sh", "-c", self.s.deploy_cmd], cwd=self.s.repo_dir, capture_output=True, text=True)
            if r.returncode:
                log(f"deploy command failed ({r.returncode}): {(r.stderr or r.stdout).strip()[-300:]}")
            else:
                log("deploy command finished")
            with self.deploy_lock:
                if not self.deploy_pending:
                    self.deploying = False
                    return
                self.deploy_pending = False
