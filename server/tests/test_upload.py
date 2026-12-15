"""Upload checks and the repository flow, against a local bare git repository (no network)."""
import copy
import json
import shutil
import subprocess
import tempfile
import textwrap
import time
import unittest
from pathlib import Path

import recipe_text
import upload
from common import Problem
from settings import Settings


def recipe(lang, key="web-test-soup", speed=1):
    return {"format": "mcc-recipe/1", "id": f"{key}-{lang}", "title": "Sopa" if lang == "pt" else "Soup",
            "language": lang, "tags": ["sopa" if lang == "pt" else "soups"],
            "ingredients": [{"items": [{"text": "500 g água" if lang == "pt" else "500 g water"}]}],
            "steps": [{"type": "weigh", "text": "Água." if lang == "pt" else "Water.", "grams": 500},
                      {"type": "machine", "text": "", "mode": "run",
                       "segments": [{"seconds": 600, "speed": speed, "tempC": 100, "reverse": False}]}]}


def legacy_body(key="web-test-soup", **kw):
    """What older apps send: one mcc-recipe/1 recipe per language."""
    return {"key": key, "recipes": [recipe("pt", key, **kw), recipe("en", key, **kw)]}


def body(key="web-test-soup", **kw):
    """What the apps send: one mcc-recipe/2 recipe with every language."""
    return {"key": key, "recipe": recipe_text.merge({"pt": recipe("pt", key, **kw), "en": recipe("en", key, **kw)}, key)}


# a translation as the apps send it (AiClient.texts): only the words, in the recipe's shape
ITALIAN = {"title": "Zuppa", "tags": ["zuppe"], "ingredients": [{"items": ["500 g acqua"]}], "steps": ["Acqua.", ""],
           "notes": []}


class Checks(unittest.TestCase):
    repo = Path("/nonexistent")

    def problem(self, b):
        with self.assertRaises(Problem) as cm:
            upload.check(b, self.repo)
        return cm.exception

    def test_valid(self):
        key, r = upload.check(body(), self.repo)
        self.assertEqual("web-test-soup", key)
        self.assertEqual(["pt", "en"], r["languages"])
        self.assertEqual({"pt": "Sopa", "en": "Soup"}, r["title"])

    def test_older_apps_two_recipes_become_one(self):
        key, r = upload.check(legacy_body(), self.repo)
        self.assertEqual(("web-test-soup", recipe_text.FORMAT2), (r["id"], r["format"]))
        self.assertEqual("Água.", recipe_text.resolve(r, "pt")["steps"][0]["text"])

    def test_key_pattern(self):
        self.assertEqual(422, self.problem(body(key="Not A Key")).status)

    def test_needs_english(self):
        b = {"key": "web-x", "recipe": recipe_text.merge({"pt": recipe("pt", "web-x")}, "web-x")}
        self.assertIn("English", str(self.problem(b)))

    def test_id_and_texts(self):
        b = body()
        b["recipe"]["id"] = "web-other"
        self.assertIn("id must be web-test-soup", str(self.problem(b)))
        b = body()
        b["recipe"]["title"] = {"pt": "Sopa"}
        self.assertIn("lacks en", str(self.problem(b)))
        b = body()
        b["recipe"]["title"] = 3
        self.assertIn("a text must be", str(self.problem(b)))

    def test_one_language_each(self):
        b = legacy_body()
        b["recipes"][1]["language"] = "pt"
        self.assertIn("exactly one", str(self.problem(b)))

    def test_ids(self):
        b = legacy_body()
        b["recipes"][1]["id"] = "web-other-en"
        self.assertIn("web-test-soup-en", str(self.problem(b)))

    def test_machine_limits(self):
        self.assertIn("speed 5 while heating", str(self.problem(body(speed=5))))
        b = body()
        b["recipe"]["steps"][1]["segments"][0].update(tempC=0, speed=4, reverse=True)
        self.assertIn("in reverse", str(self.problem(b)))

    def test_same_structure(self):
        b = legacy_body()
        b["recipes"][1]["steps"][0]["grams"] = 400
        self.assertIn("same steps", str(self.problem(b)))

    def test_same_photo(self):
        b = legacy_body()
        b["recipes"][0]["image"] = "https://example.org/a.jpg"
        self.assertIn("same photo", str(self.problem(b)))

    def test_tags_mapped_to_repository_tags(self):
        with tempfile.TemporaryDirectory() as d:
            Path(d, "index.json").write_text(json.dumps({"recipes": [
                {"language": "pt", "tags": ["Sopas"]}, {"language": "en", "tags": ["Soups"]}]}))
            r = {"format": recipe_text.FORMAT2, "languages": ["pt", "en"], "tags": [
                {"pt": "SOPAS", "en": "soups"}, {"pt": "sobremesa", "en": "vegan"}, {"pt": "Natal", "en": "Christmas"}]}
            upload.map_tags(r, Path(d))
        # no Sobremesas in this repository
        self.assertEqual([{"pt": "Sopas", "en": "Soups"}, {"pt": "sobremesa", "en": "vegan"},
                          {"pt": "Natal", "en": "Christmas"}], r["tags"])

    def test_synonyms_use_the_repositorys_own_spelling(self):
        for repo_tag in ("Vegetarian & Vegan", "Vegetarian and vegan"):  # private repository, mcc-app's template
            with tempfile.TemporaryDirectory() as d:
                # a mcc-recipe/2 entry has its tags per language
                Path(d, "index.json").write_text(json.dumps({"recipes": [
                    {"language": "en", "languages": ["en", "pt"], "tagsByLanguage": {
                        "en": [repo_tag, "Desserts"], "pt": ["Vegetariano e vegano", "Sobremesas"]}}]}))
                r = {"format": recipe_text.FORMAT2, "languages": ["en", "pt"], "tags": [
                    {"en": "vegan", "pt": "vegano"}, {"en": "VEGETARIAN AND VEGAN", "pt": "vegano"},
                    {"en": "dessert", "pt": "sobremesa"}]}
                upload.map_tags(r, Path(d))
            self.assertEqual([{"en": repo_tag, "pt": "Vegetariano e vegano"}, {"en": "Desserts", "pt": "Sobremesas"}],
                             r["tags"])

    def test_synonyms_with_several_repository_names(self):
        for repo_tag in ("Sauces & dips", "Dips and spreads"):  # private repository, mcc-app's template
            with tempfile.TemporaryDirectory() as d:
                index = Path(d, "served-index.json")  # MCC_INDEX_FILE: the index file itself, any name
                index.write_text(json.dumps({"recipes": [
                    {"language": "en", "tags": [repo_tag, "Soups"]},
                    {"language": "pt", "tags": ["Patês e pastas", "Sopas"]}]}))
                r = {"format": recipe_text.FORMAT2, "languages": ["en", "pt"],
                     "tags": [{"en": "dip", "pt": "patê"}, {"en": "soup", "pt": "sopa"}]}
                upload.map_tags(r, index)
            self.assertEqual([{"en": repo_tag, "pt": "Patês e pastas"}, {"en": "Soups", "pt": "Sopas"}], r["tags"])


class Translations(unittest.TestCase):
    def base(self):
        return recipe_text.resolve(body()["recipe"], "en")

    def test_words_only(self):
        it = recipe_text.apply_texts(self.base(), ITALIAN, "it")
        self.assertEqual("Zuppa", it["title"])
        self.assertEqual(500, it["steps"][0]["grams"])
        merged = recipe_text.add_language(body()["recipe"], "it", it)
        self.assertEqual(["pt", "en", "it"], merged["languages"])
        self.assertEqual({"pt": "Sopa", "en": "Soup", "it": "Zuppa"}, merged["title"])
        self.assertEqual([], recipe_text.shape_problems(merged))

    def test_checks(self):
        for bad, why in ((dict(ITALIAN, ingredients=[{"items": ["600 g acqua"]}]), "numbers"),
                         (dict(ITALIAN, steps=["Acqua."]), "steps must have 2"),
                         (dict(ITALIAN, tags=[]), "tags must have 1"),
                         (dict(ITALIAN, title=""), "title"),
                         (dict(ITALIAN, steps=["", ""]), "step 1 is empty"),
                         ("text", "object")):
            with self.assertRaises(ValueError) as cm:
                recipe_text.apply_texts(self.base(), bad, "it")
            self.assertIn(why, str(cm.exception))


# a stand-in for the template's tools/build_index.py: rejects titles containing REJECT, else writes index.json
BUILD_INDEX = textwrap.dedent('''
    import json, sys
    from pathlib import Path
    bad = [p.name for p in sorted(Path("recipes").glob("*.json")) if "REJECT" in json.dumps(json.loads(p.read_text())["title"])]
    for name in bad:
        print(f"INVALID {name}: rejected by the test", file=sys.stderr)
    ids = [p.stem for p in sorted(Path("recipes").glob("*.json"))]
    Path("index.json").write_text(json.dumps({"format": "mcc-index/1", "recipes": [{"id": i} for i in ids]}))
    sys.exit(1 if bad else 0)
''')


# the same for folder mode, where the folder to check is the first argument and nothing is written
BUILD_INDEX_ARG = textwrap.dedent('''
    import json, sys
    from pathlib import Path
    repo = Path(sys.argv[1])
    bad = [p.name for p in sorted((repo / "recipes").glob("*.json"))
           if "REJECT" in json.dumps(json.loads(p.read_text())["title"])]
    for name in bad:
        print(f"INVALID {name}: rejected by the test", file=sys.stderr)
    sys.exit(1 if bad else 0)
''')


def sh(*args, cwd=None):
    return subprocess.run(args, cwd=cwd, check=True, capture_output=True, text=True).stdout


class RepositoryFlow(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        t = Path(self.tmp.name)
        self.remote = t / "remote.git"
        sh("git", "init", "-q", "--bare", "-b", "main", str(self.remote))
        seed = t / "seed"
        sh("git", "clone", "-q", str(self.remote), str(seed))
        (seed / "tools").mkdir()
        (seed / "tools" / "build_index.py").write_text(BUILD_INDEX)
        (seed / "index.json").write_text("{}")
        sh("git", "add", ".", cwd=seed)
        sh("git", "-c", "user.name=t", "-c", "user.email=t@t", "commit", "-q", "-m", "seed", cwd=seed)
        sh("git", "push", "-q", "origin", "HEAD:main", cwd=seed)
        self.flag = t / "deployed"
        self.s = Settings.from_env({"MCC_TOKEN": "x", "MCC_DATA_DIR": str(t / "data"),
                                    "MCC_REPO_URL": str(self.remote), "MCC_SSH_KEY": str(t / "none"),
                                    "MCC_DEPLOY_CMD": f"touch {self.flag}"})
        self.up = upload.Uploader(self.s)

    def tearDown(self):
        self.tmp.cleanup()

    def remote_files(self):
        return sh("git", "--git-dir", str(self.remote), "ls-tree", "-r", "--name-only", "main").split()

    def remote_json(self, path):
        return json.loads(sh("git", "--git-dir", str(self.remote), "show", f"main:{path}"))

    def test_add_then_409(self):
        self.assertEqual({"key": "web-test-soup", "ids": ["web-test-soup"]}, self.up.add(body()))
        files = self.remote_files()
        self.assertIn("recipes/web-test-soup.json", files)
        self.assertNotIn("recipes/web-test-soup-pt.json", files)
        self.assertEqual(recipe_text.FORMAT2, self.remote_json("recipes/web-test-soup.json")["format"])
        log = sh("git", "--git-dir", str(self.remote), "log", "-1", "--format=%an|%s", "main").strip()
        self.assertEqual("mcc-upload|Add Soup (phone import)", log)
        for _ in range(50):  # the deploy command runs in the background
            if self.flag.exists():
                break
            time.sleep(0.05)
        self.assertTrue(self.flag.exists())
        with self.assertRaises(Problem) as cm:
            self.up.add(body())
        self.assertEqual(409, cm.exception.status)

    def test_older_apps_upload_is_one_file_too(self):
        self.assertEqual("web-test-soup", self.up.add(legacy_body())["key"])
        self.assertIn("recipes/web-test-soup.json", self.remote_files())

    def test_same_upload_key_is_added_once(self):
        first = self.up.add(body(), "k-0123456789")
        self.assertEqual("web-test-soup", first["key"])
        msg = sh("git", "--git-dir", str(self.remote), "log", "-1", "--format=%B", "main")
        self.assertIn("Upload-Key: k-0123456789", msg)
        # the reply was lost and the phone sends it again: same answer, nothing new in the repository
        before = sh("git", "--git-dir", str(self.remote), "rev-parse", "main")
        self.assertEqual(first, self.up.add(body(), "k-0123456789"))
        self.assertEqual(before, sh("git", "--git-dir", str(self.remote), "rev-parse", "main"))
        # another upload of the same recipe (a new key) is still a conflict
        with self.assertRaises(Problem) as cm:
            self.up.add(body(), "k-9999999999")
        self.assertEqual(409, cm.exception.status)

    def test_rejected_by_build_index(self):
        b = body()
        b["recipe"]["title"] = {"pt": "REJECT me", "en": "REJECT me"}
        with self.assertRaises(Problem) as cm:
            self.up.add(copy.deepcopy(b))
        self.assertEqual(422, cm.exception.status)
        self.assertIn("INVALID web-test-soup.json: rejected by the test", str(cm.exception))
        self.assertNotIn("recipes/web-test-soup.json", self.remote_files())
        self.assertEqual("", sh("git", "status", "--porcelain", cwd=self.s.repo_dir))  # clone left clean

    def test_translation_goes_into_the_recipes_file(self):
        self.up.add(body())
        self.assertEqual({"key": "web-test-soup", "languages": ["pt", "en", "it"]},
                         self.up.add_translation("web-test-soup", {"lang": "it", "texts": ITALIAN}))
        r = self.remote_json("recipes/web-test-soup.json")
        self.assertEqual({"pt": "Sopa", "en": "Soup", "it": "Zuppa"}, r["title"])
        self.assertEqual(500, r["steps"][0]["grams"])
        log = sh("git", "--git-dir", str(self.remote), "log", "-1", "--format=%s", "main").strip()
        self.assertEqual("Add the it translation of Soup", log)
        with self.assertRaises(Problem) as cm:  # a language it has is not replaced
            self.up.add_translation("web-test-soup", {"lang": "it", "texts": ITALIAN})
        self.assertEqual(409, cm.exception.status)

    def test_bad_translations(self):
        self.up.add(body())
        before = sh("git", "--git-dir", str(self.remote), "rev-parse", "main")
        for key, b, status in (("web-nothing", {"lang": "it", "texts": ITALIAN}, 404),
                               ("../etc", {"lang": "it", "texts": ITALIAN}, 404),
                               ("web-test-soup", {"lang": "Italian", "texts": ITALIAN}, 422),
                               ("web-test-soup", {"lang": "it", "texts": dict(ITALIAN, steps=["Acqua 2.", ""])}, 422)):
            with self.assertRaises(Problem) as cm:
                self.up.add_translation(key, b)
            self.assertEqual(status, cm.exception.status, key)
        self.assertEqual(before, sh("git", "--git-dir", str(self.remote), "rev-parse", "main"))
        self.assertEqual("", sh("git", "status", "--porcelain", cwd=self.s.repo_dir))


REPO_TEMPLATE = Path(__file__).resolve().parents[2] / "recipe-repo"


class FolderFlow(unittest.TestCase):
    """MCC_STORE=folder (the all-in-one Docker image): a plain folder, checked with the recipe tools' build_index.py."""

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        t = Path(self.tmp.name)
        self.folder = t / "recipes-folder"
        self.folder.mkdir()
        for name in ("recipes", "images"):
            shutil.copytree(REPO_TEMPLATE / name, self.folder / name)
        self.s = Settings.from_env({"MCC_TOKEN": "x", "MCC_DATA_DIR": str(t / "data"), "MCC_STORE": "folder",
                                    "MCC_REPO_DIR": str(self.folder), "MCC_TOOLS_DIR": str(REPO_TEMPLATE)})
        self.up = upload.Uploader(self.s)

    def tearDown(self):
        self.tmp.cleanup()

    def real_body(self, key="web-test-hummus"):
        r = json.loads((self.folder / "recipes" / "sample-hummus.json").read_text(encoding="utf-8"))
        r["id"] = key
        r.pop("image", None)
        return {"key": key, "recipe": r}

    def names(self):
        return sorted(p.name for p in (self.folder / "recipes").iterdir())

    def test_add_writes_one_file_and_no_leftovers(self):
        self.assertEqual({"key": "web-test-hummus", "ids": ["web-test-hummus"]}, self.up.add(self.real_body()))
        self.assertIn("web-test-hummus.json", self.names())
        self.assertFalse([n for n in self.names() if n.endswith(".part")])
        self.assertFalse((self.folder / "index.json").exists())  # the web server writes the index, not the upload
        with self.assertRaises(Problem) as cm:
            self.up.add(self.real_body())
        self.assertEqual(409, cm.exception.status)

    def test_same_upload_key_is_added_once(self):
        first = self.up.add(self.real_body(), "k-0123456789")
        before = self.names()
        self.assertEqual(first, self.up.add(self.real_body(), "k-0123456789"))
        self.assertEqual(before, self.names())
        with self.assertRaises(Problem) as cm:
            self.up.add(self.real_body(), "k-9999999999")
        self.assertEqual(409, cm.exception.status)

    def test_rejected_recipe_leaves_the_folder_as_it_was(self):
        stub = Path(self.tmp.name) / "stub"
        (stub / "tools").mkdir(parents=True)
        (stub / "tools" / "build_index.py").write_text(BUILD_INDEX_ARG)
        s = Settings.from_env({"MCC_TOKEN": "x", "MCC_DATA_DIR": str(Path(self.tmp.name) / "data"),
                               "MCC_STORE": "folder", "MCC_REPO_DIR": str(self.folder), "MCC_TOOLS_DIR": str(stub)})
        before = self.names()
        b = self.real_body()
        b["recipe"]["title"] = {"en": "REJECT me", "pt": "REJECT me"}
        with self.assertRaises(Problem) as cm:
            upload.Uploader(s).add(b)
        self.assertEqual(422, cm.exception.status)
        self.assertIn("rejected by the test", str(cm.exception))
        self.assertEqual(before, self.names())

    def test_translation_of_a_sample(self):
        f = self.folder / "recipes" / "sample-hummus.json"
        en = recipe_text.resolve(json.loads(f.read_text(encoding="utf-8")), "en")
        texts = {"title": "Hummus all'italiana", "tags": ["Salse", "Vegetariano", "Esempio"],
                 "ingredients": [{"items": [i["text"].replace("chickpeas", "ceci") for i in g["items"]]}
                                 for g in en["ingredients"]],
                 "steps": [s.get("text", "") + " (it)" if s.get("text") else "" for s in en["steps"]],
                 "notes": [n + " (it)" for n in en.get("notes", [])]}
        if en.get("servings"):
            texts["servings"] = en["servings"].replace("portions", "porzioni")
        out = self.up.add_translation("sample-hummus", {"lang": "it", "texts": texts})
        self.assertEqual(["en", "pt", "it"], out["languages"])
        r = json.loads(f.read_text(encoding="utf-8"))
        self.assertEqual("Hummus all'italiana", r["title"]["it"])
        self.assertEqual("Húmus", r["title"]["pt"])
        self.assertFalse([n for n in self.names() if n.endswith(".part")])
        # numbers changed: refused, file as it was
        before = f.read_text(encoding="utf-8")
        bad = dict(texts, ingredients=[{"items": ["1 kg ceci"] + g["items"][1:]} for g in texts["ingredients"]])
        with self.assertRaises(Problem) as cm:
            self.up.add_translation("sample-hummus", {"lang": "de", "texts": bad})
        self.assertEqual(422, cm.exception.status)
        self.assertEqual(before, f.read_text(encoding="utf-8"))

    def test_folder_without_recipes_is_reported(self):
        shutil.rmtree(self.folder / "recipes")
        with self.assertRaises(RuntimeError):
            self.up.sync()


if __name__ == "__main__":
    unittest.main()
