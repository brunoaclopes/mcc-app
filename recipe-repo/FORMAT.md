# mcc-recipe/2 (and mcc-recipe/1)

One recipe per JSON file (UTF-8), with every language it has. The machine app reads `index.json` and the files it lists from a
plain HTTP server (any static file server works). The app caches what it downloads in `/sdcard/Android/data/mcc.app/files/recipes-repo/`.

```json
{
  "format": "mcc-recipe/2",
  "id": "sample-vegetable-soup",
  "languages": ["en", "pt"],
  "title": { "en": "Simple vegetable soup", "pt": "Sopa de legumes simples" },
  "servings": { "en": "4 portions", "pt": "4 porções" },
  "activeMinutes": 15,
  "totalMinutes": 45,
  "difficulty": "easy",
  "tags": [ { "en": "Soups", "pt": "Sopas" }, { "en": "Vegetarian and vegan", "pt": "Vegetariano e vegano" } ],
  "image": "images/vegetable-soup.jpg",
  "imageSource": "https://example.org/photos/soup.jpg",
  "source": { "kind": "original", "ref": null, "url": null },
  "nutritionPerServing": { "kcal": 140, "proteinG": 3, "carbsG": 20, "fatG": 7 },
  "ingredients": [
    { "group": null, "items": [ { "text": { "en": "1 onion (100 g)", "pt": "1 cebola (100 g)" } },
                                { "text": { "en": "700 g water", "pt": "700 g de água" } } ] }
  ],
  "steps": [
    { "type": "instruction", "text": { "en": "Peel the onion and the garlic.", "pt": "Descasque a cebola e o alho." } },
    { "type": "weigh", "text": { "en": "Put the onion and the garlic in the bowl.", "pt": "Coloque a cebola e o alho no copo." },
      "grams": 120 },
    { "type": "machine", "mode": "run",
      "segments": [ { "seconds": 5, "speed": 5, "tempC": 0, "reverse": false } ] },
    { "type": "machine", "text": { "en": "Blend gradually.", "pt": "Triture progressivamente." }, "mode": "run",
      "segments": [ { "seconds": 10, "speed": 4, "tempC": 0, "reverse": false },
                    { "seconds": 30, "speed": 8, "tempC": 0, "reverse": false } ] }
  ],
  "notes": []
}
```

Required: `format`, `id`, `languages`, `title`, `steps`. Everything else is optional.

**Texts.** Every human text — `title`, `servings`, `tags[]`, `ingredients[].group`, `ingredients[].items[].text`,
`steps[].text` and `notes[]` — is either a plain string (the same in every language, e.g. a brand name) or an object
`{"<language>": "…"}` with an entry for every language in `languages`. Everything else (times, grams, machine
settings, photo, source) appears once and is shared by all languages. The text of a `machine` step is optional: the
apps describe the settings themselves.

**Languages.** `languages` lists the language codes the file has (`en`, `pt`, `it`, … lower case). The apps show a
recipe in the language of their interface when the file has it, else in English, else in any language it has, and
offer to translate it (see *Translations* below).

**mcc-recipe/1** (still read by the apps and the tools): the same fields, but one language per file — plain strings,
`"language": "en"` instead of `languages`, and the id `<key>-<language>`. `tools/merge_languages.py` turns such files
into mcc-recipe/2.

Required: `format`, `id`, `title`, `steps`. Everything else is optional.

`image` is a path relative to the repository root (served by the same server; `tools/fetch_images.py` downloads
remote pictures into `images/` as 640x400 JPEGs) or an absolute URL. `imageSource` keeps the original URL.

## Steps

| type | fields | what the app does |
|---|---|---|
| `instruction` | `text` | shows the text, user taps Next |
| `weigh` | `text`, `grams`, optional `measure` | tares the scale, shows a progress bar towards `grams`, user taps Next. With `"measure": true` the amount is up to the cook (`grams` is the most it takes) and the scale measures what goes in; the app's generated programs (the automatic soup) work out the following steps from that weight |
| `machine` | optional `text`, `mode`, `segments[]` | user taps Start; the segments run back to back |

`mode`:

* `run`: normal motor/heater (work command 01). Each segment: `seconds` (> 0), `speed` 0-10,
  `tempC` 0 or 37-130, `reverse`. Several segments = a speed ramp.
* `turbo`: turbo pulse(s). `seconds` per segment; speed/temperature ignored.
* `knead`: `seconds` = total kneading time (the app expands it like the stock preset). With more than 600 g in the
  bowl, which the stock preset refuses, the app kneads for the same total time in bursts of 20 s at speed 2, the
  blade turning one way and then the other, with a 20 s rest between them, up to 1200 g (`SafetyLimits`). This goes past the manufacturer's limit, so the Cook screen shows a notice once when it starts.
* `roast`: `seconds`, `tempC` (default 130).
* `steam`: `seconds` = steaming time after preheat.

A `run` segment heated to 95 °C or less at speed 0 or 1 may last up to 43200 s (12 h): slow cooking, sous-vide,
fermentation. The machine runs it only with **Long programs** on (Settings → Machine); otherwise it says so when the
step starts. Every other segment: 5940 s (99 min) at most.

A heated `run` segment whose time ends before the bowl reaches `tempC` keeps heating until it does (95 °C counts
for targets above that), at most half its time longer (2 to 10 min), so write the time the food needs once hot
plus a normal heat-up, as for the stock app.

The machine layer enforces its own limits whatever the recipe says: speed ≤ 3 while heating,
speed ≤ 3 in reverse, 99 min max, 15 min max above speed 6, and heating only with
≥ 50 g in the bowl. `knead`, `roast` and `steam` use the stock presets with the same limits.

## Accessories

The apps work out which original accessories a recipe uses from its step text (`recipe/Accessories.kt`), so write
them with the names Lidl's own recipes use, in a step of their own when one goes in or comes out:

| accessory | English | Portuguese | rules the apps apply |
|---|---|---|---|
| mixer attachment (Rühraufsatz) | `mixer attachment` | `acessório batedor` | speed 1-4 only, never Turbo or kneading: before a faster step the machine asks whether it is out |
| cooking pot (Kocheinsatz) | `cooking pot` | `acessório de cozer` | in the bowl over at least 500 g of water; "on the lid" means a splash guard, not in the bowl |
| deep steamer basket | `deep steamer basket` | `acessório para vapor fundo` | locks onto the bowl in place of the lid, 1000 g of water in the bowl |
| shallow steamer basket | `shallow steamer basket` | `acessório para vapor plano` | only on top of the deep one |
| measuring beaker | `measuring beaker` | `copo de medição` | shown when a step puts it in or takes it out |

Say "Put in the mixer attachment." / "Coloque o acessório batedor." and "Remove the mixer attachment." / "Retire o
acessório batedor."; the recipe page lists the accessories, and the cook screen shows what to put in or take out at
each step.

## Improved copies

A recipe improved with the AI ("Improve with AI" in the apps) has `"source": {"kind": "ai-tweak", "ref": "<key of the
original>"}`. The apps show it instead of the original, and `tools/build_index.py` leaves the original out of
`index.json` when the improved copy is in the same repository.

## Languages

A recipe is one file, `recipes/<key>.json`, whose id is the key. Keys are free-form (lower case, a–z 0–9 and `-`).
Recipes added from the phone app use `web-<slug>`. English is the fallback language, so recipes should have it;
`tools/build_index.py` only notes the ones without it.

### Merging one-language files

Older repositories have one mcc-recipe/1 file per language (`<key>-pt.json`, `<key>-en.json`).
`python3 tools/merge_languages.py` (no AI, no network) merges each pair into `<key>.json`:

- it checks that the versions differ only in their words (same steps, grams, settings, photo) and refuses a pair
  that does not, leaving its files alone and exiting with 1;
- a photo only one version has is shared by the merged recipe;
- a file without a partner becomes a one-language mcc-recipe/2 file;
- the old files are deleted. `--dry-run` only reports what it would do.

Run `python3 tools/build_index.py` afterwards. Favourites, history, notes and menus kept by the apps under the old
ids follow the recipe, since the apps match recipes by key.

### Translations

The apps translate a recipe into the language of their interface with the AI, on request (*Translate* on the
recipe page). Only the texts are sent; the reply must keep the same number of tags, ingredients, steps and notes and
the same numbers in every text. The translation is kept on the device; when the upload service is configured it is
also added to the recipe's file in the repository (`POST /v1/recipes/<key>/translations`, docs/RECIPE-UPLOAD.md), as
one more entry of every text and of `languages`.

## Repository layout

```
index.json                 generated by tools/build_index.py
recipes/<key>.json        one file per recipe, every language
images/<hash>.jpg          generated by tools/fetch_images.py
```

`index.json`:

```json
{ "format": "mcc-index/1", "generated": "…", "recipes": [
  { "id": "sample-hummus", "key": "sample-hummus", "title": "Hummus", "language": "en",
    "languages": ["en", "pt"], "titles": { "en": "Hummus", "pt": "Húmus" },
    "tags": ["Dips and spreads"], "tagsByLanguage": { "en": ["Dips and spreads"], "pt": ["Patês e pastas"] },
    "totalMinutes": 10, "image": "images/….jpg", "file": "recipes/sample-hummus.json", "sha256": "…",
    "blurhash": "LMKKo.IVI-xG%M8^aM-;-=9s$*xu" } ] }
```

`blurhash` (optional): a [BlurHash](https://blurha.sh) of the photo (4 x 3 components), only for photos stored in
`images/`. The apps paint it blurred while the photo loads. `build_index.py` computes it when Pillow is installed
(kept in `.mcc-blurhash.json` between runs, so a rebuild only works on new or changed photos); without Pillow the
field is left out.

For a mcc-recipe/2 file, `languages`, `titles` and `tagsByLanguage` give the list in every language; `title`,
`tags` and `language` are the English ones (or the first language's), for apps that predate mcc-recipe/2. A
mcc-recipe/1 file gives only `title`, `tags` and `language`. Apps must ignore fields they don't know, and the format stays `mcc-index/1`.
