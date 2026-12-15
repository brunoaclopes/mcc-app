# Recipe upload service (phone → recipe repository)

The phone app imports recipes with the AI server, in English, Portuguese and the language of its interface, then sends them here as one mcc-recipe/2 file. It also sends the recipe translations it makes. The service ([`server/`](../server))
runs next to the recipe server, because it needs write access to your recipes repository (no repository token on
phones). The phone sets its address and token in Settings → Recipe import. Setup: [SERVER-SETUP.md](SERVER-SETUP.md).

## Request

    POST <address>/v1/recipes
    Authorization: Bearer <token>
    Content-Type: application/json
    Idempotency-Key: <optional, 8–100 of A–Z a–z 0–9 - _>

    {"key": "web-legumes-salteados-no-azeite",
     "recipe": <mcc-recipe/2, id "<key>", languages including "en">}

- `key`: `web-<slug>` (lower case, a–z 0–9 and `-`). The phone tries `<key>-2`, `<key>-3`… on 409.
- `recipe`: one mcc-recipe/2 recipe ([FORMAT.md](../recipe-repo/FORMAT.md)) whose id is the key, with every language
  (English is required). It has been parsed and fitted to the machine limits by the app (`Recipe.parse`, `RecipeFit`);
  the service still checks every language, like the repository build. It is written as `recipes/<key>.json`.
- Older apps send `"recipes": [<mcc-recipe/1 "pt", id "<key>-pt">, <mcc-recipe/1 "en", id "<key>-en">]` instead;
  the service merges them into one mcc-recipe/2 file (they must differ only in their words, and have the same photo
  or none).
- `Idempotency-Key` (optional): the phone makes one per reviewed recipe and sends it on every try. When an
  upload with that key is already in the repository (an earlier try went through but its answer was lost to a
  timeout), the service answers 201 with that upload's key and adds nothing. It is kept as an `Upload-Key:` line in
  the commit message, so it still works after a restart (with `MCC_STORE=folder`: in `.mcc-upload-keys.json` in the
  recipe folder). A badly formed key is a 422.
- `image` may be an absolute `http(s)` URL of the source page's photo, or absent. `source` may hold
  `{"kind": "ai-import", "url": "…"}`.

## Responses

| Code | Body | Meaning |
|------|------|---------|
| 201 | `{"key": "…", "ids": ["…"]}` (the id is the key) | committed and pushed (or already there under this `Idempotency-Key`; `key` is then that upload's); the recipe server picks it up within a minute (git mode), or `MCC_DEPLOY_CMD` redeploys it. With `MCC_STORE=folder` (the all-in-one image) the files are written into the served folder instead, and the recipe server lists them at its next check |
| 401 | `{"error": "…"}` | missing or wrong token |
| 409 | `{"error": "…"}` | the key already exists |
| 413 | `{"error": "…"}` | body over 1 MB |
| 422 | `{"error": "…"}` | invalid: the message is shown to the user (and written to the service's log), so make it short and specific |

After a 201, the phone polls `<recipe server>/index.json` every 10 s (up to 5 min) until `<key>` is listed,
then sends `refresh` on `mcc/cmd` so the machine re-reads the index, and opens the recipe.

## Translations

    POST <address>/v1/recipes/<key>/translations
    Authorization: Bearer <token>

    {"lang": "it",
     "texts": {"title": "…", "servings": "…", "tags": ["…"], "ingredients": [{"group": "…", "items": ["…"]}],
               "steps": ["…", ""], "notes": []}}

Sent by the apps after *Translate* on a recipe of the repository, when the upload service is configured. `texts` are
only the words, in the recipe's order (the step list has one entry per step; a step without text has `""`). The
service takes the English version of `recipes/<key>.json`, puts the words in, and checks that nothing else changed:
same number of tags, groups, ingredients, steps and notes, the same numbers in every text, no empty text where the
recipe has one. It then adds `lang` to every text and to `languages`, runs the repository's checks and build (or, with
`MCC_STORE=folder`, the recipe tools' `build_index.py`), and commits "Add the <lang> translation of <title>".

| Code | Body | Meaning |
|------|------|---------|
| 200 | `{"key": "…", "languages": ["en", "pt", "it"]}` | added |
| 404 | `{"error": "…"}` | no `recipes/<key>.json` |
| 409 | `{"error": "…"}` | the recipe has this language already (a translation never replaces one) |
| 422 | `{"error": "…"}` | bad `lang` or `texts`, a check failed, or the recipe is still one file per language (run `tools/merge_languages.py` on the repository) |

The phone keeps its own copy of the translation either way, so a refused upload only means other devices don't get it.

## Video transcripts

`POST <address>/v1/transcript {"url": "…"}` with the same token returns a video's title, description and transcript
(`source`: `subtitles`, `whisper` or `none`; `partial: true` when only the start is done). The full contract is in
[server/README.md](../server/README.md#transcripts).

What the phone does with it:

- Calls it for YouTube links and other video sites (TikTok, Instagram reels, Vimeo, Facebook videos) before asking the
  AI, showing "Reading the video…". It waits up to 660 s, longer than the server's 600 s.
- `partial: true`: asks again (up to twice); the server finishes in the background, so a repeat returns the rest.
  Still partial after that: the review says the end of the recipe may be missing.
- `source: none`: the review says the recipe was made from the title and description only.
- 422 and 504: the server's message is shown as is and the import stops. 401: "the upload token is wrong".
- Server unreachable or any other error (also 501: `MCC_TRANSCRIPTS=0`, as in the all-in-one image): the phone reads the YouTube page itself (title and description), or the link
  as a web page.
