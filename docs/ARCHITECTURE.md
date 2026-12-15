# Architecture

```
┌──────────────────────── app (Android, runs as uid system) ────────────────────────┐
│  MainActivity + ui/*  ──commands──▶  MachineService  ◀──stop/pause/tare──  MqttBridge │
│        ▲  reads snapshots every 250 ms     │   100 ms loop        │                    │
│        │                                   ▼                      ▼                    │
│   RecipeStore (HTTP + cache)      RecipeRunner (recipe/)     Led (sysfs)               │
│                                           │                                            │
│                                   MachineController (machine/)  ── all safety limits   │
│                                           │                                            │
│                                   Protocol ⇄ SerialPort (JNI) ⇄ /dev/ttyMT0 ⇄ board    │
└────────────────────────────────────────────────────────────────────────────────────┘
```

## Modules

### `machine/`: pure Kotlin, no Android

- `Protocol.kt`: command and status frames (see [PROTOCOL.md](PROTOCOL.md)).
- `TemperatureTable.kt`: °C ↔ level.
- `MachineController.kt`: the only thing that decides what is sent to the board. `start(RunRequest)` validates a
  request against `SafetyLimits` and returns `Started` or `Rejected(code)`. `tick()` runs every 100 ms; it builds
  the next frame and stops on any stop condition. It also owns tare and the empty-bowl reference.
- Tests replay the real captures in `src/test/resources/captures/`.

### `recipe/`: pure Kotlin, no Android

- `Recipe.kt`: the recipe model (one language) and parser ([../recipe-repo/FORMAT.md](../recipe-repo/FORMAT.md));
  `Recipe.parse(text, lang)` reads `mcc-recipe/1` and `mcc-recipe/2`.
- `Multilingual.kt`: `mcc-recipe/2`, one recipe with every language. `LText.pick(lang)` (the language, else English,
  else any), `MultiRecipe.inLanguage(lang)` gives the one-language `Recipe` the rest of the app uses,
  `MultiRecipe.of(versions)` merges versions that differ only in their words, `withLanguage` adds a translation.
- `MachinePlan.kt`: turns a machine step into `RunRequest`s (speed ramps, and the knead and roast presets that
  mirror the stock app).
- `Programs.kt`: the built-in automatic programs (eggs, rice, steaming, cleaning…) as one recipe each with English and Portuguese texts (ids without a language suffix).
- `Soup.kt`: the automatic soup. The cook picks how firm the vegetables are, the texture (chunky, or blended at one
  of three levels) and an optional onion base, and just puts the vegetables in: that weigh step measures them
  (`measure`), and when it ends the runner asks `Generated` for the same recipe worked out for the weighed amount
  (water, cooking time, portions; 300 g to 1.2 kg, at most 2 kg in the bowl), with the same steps.
- `BlurHash.kt`: decodes an index entry's `blurhash` into pixels; `common/`'s `BlurPlaceholder` turns them into the
  blurred photo placeholder both apps show while a photo loads.
- `online/McOnline.kt`: the optional "Monsieur Cuisine online" source: the JSON shapes of the Monsieur Cuisine
  website's public recipe API (`mc-api.tecpal.com`, the calls its recipe pages make) and the conversion of one
  recipe to `mcc-recipe/1`, with the same rules as the repository converters: a heated cook followed by a blend
  becomes two steps, turbo is split into pulses of at most 10 s, reverse above speed 3 is dropped, a temperature
  the machine does not have is not run, and a program the machine does not have (slow cooking, sous-vide, an
  accessory) becomes an instruction that names it and its settings. Photo URLs are moved from the photo CDN, whose
  incomplete certificate chain Android rejects, to the same files on Google Cloud Storage.
- `Accessories.kt`: the original accessories (manual IAN 290976) and what a recipe asks for, worked out from the step
  text with the names Lidl's recipes use (PT and EN): what goes in or comes out at each step, what is fitted while a
  machine step runs, and what the recipe needs overall. A machine step the mixer attachment cannot do (above speed 4,
  Turbo, kneading) means it comes out first: an implied removal, which the Cook screen asks about before Start or
  Remote. No format change, so every source (server, online, imported) gets it.
- `online/Moulinex.kt`: the optional "Moulinex Companion" source: the search and recipe calls of the Moulinex
  website's recipe API (Groupe SEB's platform at `sebplatform.api.groupe-seb.com`, with the key the website sends to
  every browser; recipes of the Companion domain `PRO_COM` on moulinex.pt) and the conversion to `mcc-recipe/1`.
  Accessories go by kitchenware key: the chopping and kneading blades become the blade (speed table 1–12 → 1–10), the
  stirring paddle reverse at speed 1–3, the whisk the mixer attachment (4 at most), the inner steam basket the cooking
  pot and the steamer the deep steamer basket. Programs go by key (the Companion NEO's by name): Manual, Sauce and
  Dessert run as set (speed 3 at most while heating), Slow cook P1 browns (roast), P2/P3 simmer in reverse, Soup P1
  cooks then blends, Pastry P1/P2 knead and P3 mixes at speed 4, Steam P1/P2 use the steaming program, Timer becomes
  "wait", and an alarm ("COUNTDOWN" = time left) splits the step around an "add …" instruction. Step ingredients
  given in g/ml/cl/l become weigh steps. The Companion's words are replaced with this machine's (steam cap → measuring
  beaker, "press Start" dropped, blade swaps removed). Old recipes without settings (all of moulinex.co.uk's) are skipped, and so are
  the "food cooking" guides (steam 100–500 g of one food, one per cut: about 800 of them, none with a web page).
- `Groceries.kt`: the phone's shopping list: the aisle of an ingredient line (English and Portuguese keywords, accents
  ignored), and the same ingredient from several recipes added up when the units match (g/kg, ml/l, spoons).
- `RecipeFit.kt`: fits a recipe from outside (AI import, other machines) to the machine limits and lists each change.
- `RecipeRunner.kt`: the step-by-step state machine (instruction → weigh → machine step → …). `adjustTime` adds time
  to the current machine step or takes it off, before it starts, while it runs or while paused: time is added at the
  end of the step (a roast step gets more stir/heat cycles) and taken off from the end, never below 10 s left. A
  running segment is changed in place through `MachineApi.retime`, so the motor never stops, and nothing goes past
  `MachineApi.maxDurationFor` (the same per-run limits a start checks). `resetTime` puts the recipe's segments back.
  Going to another step drops the change. On the Cook screen this is a stepper under the dial (`ui/NudgeButton.kt`:
  acts on press, repeats while held); the change rises out of the dial (amber added, teal taken off), and the dial
  shows the knob focus ring while a step runs, since the knob then changes its time. A heated step whose
  time runs out before the bowl reaches its temperature keeps heating in 30 s extensions until it does (targets above
  95 °C count as reached at 95 °C, since food with water boils at about 100 °C), at most half the step's time longer
  (2 to 10 min); each extension is a normal start, checked by the machine layer. With hands-free weighing on
  (Settings → Machine), a weigh step moves on once the scale has been steady at 97 % of its amount or more for
  2.5 s; that only changes the step shown. It never starts a
  machine step by itself: the user presses Start. It reports `Event`s; the app turns them into text.

### `link/`: pure Kotlin

`Link.kt`: the MQTT topics and payloads (`MachineState`, `MachineEvent`, `Command`), used by the machine to
publish and by the phone app to read, so the two cannot drift apart ([HOME-ASSISTANT.md](HOME-ASSISTANT.md)).

### `common/`: Android library shared by `app/` and `phone/`

Design tokens (`ui/Theme.kt`), line icons, cover illustrations, the custom Canvas widgets (`ui/Widgets.kt`,
`Glass.kt`, `RoundImage.kt`), `ImageLoader`, `i18n/Strings.kt` (every machine text, from the language files in
`assets/i18n`), `RecipeStore.kt`, the Manrope font and the program photos. The packages are still `mcc.app.*`.

- `AiClient.kt`: recipe import through any OpenAI-compatible chat API: web pages, pasted text, YouTube pages and
  video transcripts; revisions from the user's feedback; translation; `tweak` improves an existing recipe from the
  user's request (an improved copy has source `ai-tweak` with the original's key as `ref`, and `RecipeStore` and
  `tools/build_index.py` show it instead of the original). Every result goes through `Recipe.parse` and `RecipeFit`.
- `Favourites.kt`: favourite recipe keys in the app's preferences (both apps; Home and the Favourites filter).
- `RecipeNotes.kt`: the "How was it?" note of each recipe, in the app's preferences (both apps, each its own).
- `ReadyBy.kt`: "Ready by…": the start time for a time to eat, the default time (the next half hour), and the
  reminder saved in the preferences (the machine calls it out on Home, the phone with a notification).
- `ui/RecipeSearch.kt`: the recipe search of both apps (accents, word starts, Damerau-Levenshtein typos, ranking).
- `Ntfy.kt`: the machine's optional phone alerts ("needs you", "ready") as one POST to an ntfy topic
  ([SETUP.md](SETUP.md#7-phone-alerts-without-home-assistant-optional)), sent from `MachineService` on its own thread.
- `Updates.kt`: the machine's once-a-day update check: the latest GitHub release's machine app
  (`mcc-machine-<version>.apk`) against `BuildConfig.VERSION_NAME`; only shows a notice in Settings.
- `RecipePublisher.kt`: the upload service's client: `POST /v1/recipes` ([RECIPE-UPLOAD.md](RECIPE-UPLOAD.md)) and
  `POST /v1/transcript`.

### `phone/`: the phone companion app

Compose and Material 3, minSdk 29, application id `io.github.brunoaclopes.mcc.phone` (the Kotlin package stays
`mcc.phone`). `Importer.kt` runs the recipe import (transcript, AI, translation, review, publish). See
[PHONE.md](PHONE.md).

### `app/`: Android (minSdk / targetSdk 23)

| File | Role |
|---|---|
| `MachineService.kt` | foreground service; owns the port, runs the 100 ms loop at urgent priority, exposes snapshots and command methods |
| `SerialPort.kt` + `jni/mccserial.c` | opens `/dev/ttyMT0` at 4800 baud; refuses while the stock machine service runs (`PortGuard`) |
| `Led.kt` | RGB LED patterns on their own thread |
| `BootReceiver.kt` | opens the app ~5 s after the tablet starts (Settings → Machine → Open at startup, on by default); the Home button keeps opening the chosen launcher |
| `MqttBridge.kt` | Home Assistant discovery, state and commands ([HOME-ASSISTANT.md](HOME-ASSISTANT.md)) |
| `RecipeStore.kt` (in `common/`) | downloads `index.json` and recipes (sha256-checked) and caches them for offline use; adds the built-in programs and the recipes imported on the machine (`mine/`). Both apps show the cached index first and refresh it in the background (stale-while-revalidate), again when it is older than 15 minutes. With **Monsieur Cuisine online recipes** on (Settings, off by default) it also lists the website's official MC2.0/MC3.0 recipes in the UI language's recipe language (list cached, downloaded again at most once a day, about 12 requests; tagged "Online"; with **Include member recipes** also the recipes members published, source `member`, tagged "Community", cached in a separate list so the switch takes effect at once, and converted with a note that their settings are not checked), hides those whose stock recipe number (in the photo name) matches an `mc2-`/`mc3-` recipe of the server, and downloads and converts a recipe only when it is opened (`online/recipes/`). The ingredient search reads online recipes only once they have been opened |
| `AiClient.kt` (in `common/`) | OpenAI-compatible chat client for the recipe import; output goes through `Recipe.parse` and `RecipeFit` |
| `Prefs.kt` | settings, and the cooking history (recipes finished, newest first; "Cooked lately" in Recipes) |
| `Sounds.kt` | small synthesized sounds (start, stop, step, weighed, done, alerts, knob ticks), generated at start-up and played on the alarm stream |
| `Sun.kt` | sunrise and sunset for the Auto look |
| `i18n/Strings.kt`, `i18n/Texts.kt` (in `common/`) | every user-visible text, read from `assets/i18n/<code>.properties` (one file per language, see [TRANSLATING.md](TRANSLATING.md)); `L` lists the languages and holds the active one |
| `MainActivity.kt` | the shell: rail, top bar with STOP, screen host, dialogs, toasts, sounds |
| `ui/*Screen.kt` | Home, Programs, Manual, Recipes, Cook, Settings, and Soup (the automatic soup's setup, opened from Programs). The Recipes search also matches ingredients: a background thread reads every recipe once and keeps its ingredient text, and comma-separated words must all match ("chicken, rice") |
| `ui/RunOverlay.kt` | the full-screen countdown shown while the machine runs |
| `ui/Widgets.kt`, `Glass.kt`, `RoundImage.kt`, `Theme.kt`, `Icons.kt` (in `common/`) | custom Canvas views and design tokens. No AndroidX or Material: plain Views, for speed on this tablet |

### Outside the apps

- [`recipe-repo/`](../recipe-repo): the template for a recipe repository (format, validator, converters, index
  builder) and the generic recipe server image (`docker/serve.Dockerfile`).
- [`server/`](../server): Python (standard library, plus yt-dlp and Pillow in the image); recipe uploads (commit and push to the recipe repository)
  and video transcripts (yt-dlp, Wyoming speech-to-text). Docker image `ghcr.io/brunoaclopes/mcc-server`.
- [`.github/`](../.github): CI, releases and images ([RELEASING.md](RELEASING.md)).

## Safety

`MachineController` checks everything on every 100 ms tick.

**It stops** when there's no valid board frame for 1.5 s, the lid opens, the board reports any error, or the
maximum runtime or the requested duration is reached.

**It refuses to start** when:

- there's no communication, the lid is open, or the board reports an error;
- the speed is above 3 with heat, or above 3 in reverse;
- the temperature is above 130 °C;
- the duration is above 99 min (15 min above speed 6), except a **long run**: a normal, heated run at 95 °C or less
  and speed 0–1 may last up to 12 h (`SafetyLimits.maxLongRunMillis`), only while `longRunsEnabled` is on
  (Settings → Machine → Long programs, off by default; `LONG_RUNS_OFF` otherwise). Every other check runs for the
  whole time. A manual run without a set time (time 0:00, a stopwatch)
  gets exactly that limit as its duration and ends there (`MAX_RUNTIME`); only normal runs can be open;
- heat is requested without a confirmed empty-bowl reference, or with less than 50 g in the bowl (the stock app has no minimum; the board reports dry heating as error 6, which stops any run);
- the run mode isn't enabled. The controller only enables NORMAL (`01`) by itself (`SafetyLimits.enabledModes`);
  turbo, knead, roast and steam are in `SafetyLimits.userEnableableModes`, and the app enables them
  (`MachineService.applyModes`) because each passed its supervised test ([TEST-PLAN.md](TEST-PLAN.md)). Their own
  limits always apply: turbo only while held, at most 10 s, never with heat, reverse or a bowl at 60 °C or more;
  roast at speed 1 at most. A new mode needs a supervised test before it is added there.

The **tare** shifts the empty-bowl reference, so the content measurement survives a tare. The weight is "unknown"
for 1.5 s after a tare. The board reports 0 g while the motor runs.

**At app level:**

- Controls start locked each time the app starts, and unlocking needs a confirmation. Locking never stops a run,
  and STOP is always visible (dialogs never cover it).
- Start buttons need a 900 ms hold, and the release after a hold-to-start is never taken as a tap on STOP.
- The top-bar weight is calmed by `ScaleFilter` (screen taps press on the load cell); safety checks and the
  weighing gauge use the raw reading. The jog knob never starts anything; over the running view it only pauses (press)
  or changes the time left (turn).
- Any stop other than completion pauses a recipe step and keeps its remaining time.
- Keep warm (offered when a heated recipe finishes) is an ordinary manual run, 30 min at 70 °C, speed 1 in reverse,
  held to start like any other.
- MQTT accepts `stop`, `pause`, `tare` and `start`. `start` only runs what was permitted at the machine (opt-in,
  single use, time-limited, cancelled by lid, weight change, lock or STOP). The AI client can only produce recipe files.
- The service holds a partial wake lock and a Wi-Fi lock for as long as it runs (the machine is mains powered): the
  100 ms command stream never stalls, the lid and scale are watched in standby, and Home Assistant stays connected
  with the screen off.
- `WifiWatchdog` reconnects Wi-Fi by itself. On the tablet a lost IP configuration (seen after the router's address
  or IPv6 announcement changed) drops the connection, and with the screen off the vendor's Wi-Fi code stops trying
  after 12 minutes, whatever the sleep policy says. After 45 s without a connection the watchdog asks for a scan and
  a reconnect, at most once a minute, on its own thread.

## Jog knob

| Screen | Turn | Push |
|---|---|---|
| Home | – | open Cook (or Recipes) |
| Manual | adjust the selected dial | next dial (time → speed → temperature) |
| Recipes | scroll a row | in a recipe: Start cooking |
| Cook | previous / next step; while a step runs, more or less time | Next on preparation and weigh steps |
| Running view | 30 s more or less a detent (not for a stopwatch run) | pause |

## RGB LED

| State | LED |
|---|---|
| idle | steady white (stock value 0,0,50) |
| running | pulsing white; pulsing amber while heating |
| last 10 s of a timed run | a tick each second, in the run's colour (not for turbo, open runs or runs of 20 s or less) |
| recipe step paused | steady amber |
| weighing target reached (≥ 95 %) | steady green |
| run completed | green blink, 3 s |
| a run left the bowl at 50 °C or more | slow amber-to-red breathing, also with the screen off, until the bowl cools below 50 °C, the lid opens or another run starts |
| stopped by lid, board error or lost contact | red blink, 3 s |
| board error present | red blink |
| screen off, or no link to the board | off |
| stock app owns the machine | not touched |

Settings → Light and sound: **Animated light ring** (on by default) follows the blade speed and the heat, fills
green while you weigh and plays a rainbow when a recipe ends; off keeps the plain colours above. **Ring
brightness**: 25, 50 or 100 %. The countdown and the hot bowl show with either setting; `mcc.machine.LedCues`
decides them (tested in `machine/`).

## UI

- **Languages**: all text is in `common/src/main/assets/i18n/<code>.properties`, one file per language, read by
  `i18n/Strings.kt` (and the phone's `PhoneStrings.kt`); the pickers list whatever files the app was built with
  ([TRANSLATING.md](TRANSLATING.md)). `LanguageFilesTest` fails the build when a text the code asks for is missing
  from English or Portuguese, or a translation breaks a placeholder; other languages may lag behind and show the
  missing texts in English. The machine and recipe layers return codes, never sentences. The first-run language
  follows the tablet when there is a file for it, otherwise English. Changing it rebuilds the screens. Recipes follow
  `L.s.recipeLanguage`: the UI language unless its file sets `language.recipes`. Every recipe is listed, in that
  language or else English (`visible()` in `ui/RecipeFilter.kt` keeps one entry per key); favourites, history, notes,
  menus and ready-by keep the key (`recipeKey()`), so they survive the move from `<key>-pt`/`<key>-en` ids.
- **Recipe translations**: *Translate* (machine and phone recipe pages, when the recipe lacks the UI language and the
  AI is set up) sends only the texts (`AiClient.translate`), checks counts and numbers (`applyTranslation`), keeps the
  result in `translations/<lang>/<key>.json` (or in the file itself for "My recipes") and, with the upload service
  set, sends it to `POST /v1/recipes/<key>/translations` (`RecipePublisher.publishTranslation`).
- **Day / night**: `T.apply(night)` swaps the whole palette. Auto follows sunrise and sunset for the location in
  Settings (or an estimate from the time zone) and is checked every 30 s, but never while a field is being edited
  or a dialog is open. A switch re-creates the activity behind a cross-fade; the machine state lives in the
  service, so nothing is interrupted. Text on photos and solid buttons stays light (`T.ON_PHOTO`), and text on
  bright accent fills stays dark (`T.ON_ACCENT`).
- **Glass without blur**: a backdrop rendered once (half resolution, 16-bit, film grain) as the window background;
  `GlassDrawable` panels (translucent tint, sheen, gradient rim); `BackdropSlice` for full-screen overlays.
- **Motion**: screens slide in the direction of travel; tiles, cards and ingredients come in staggered; values
  count and cross-fade; the lid chip shakes when the lid opens; there's confetti when a recipe is finished. Every
  animation is short. The few that repeat (pulsing dot, current step) run only while visible.

## Performance rules

The tablet is an MT6580 (4 × 1.3 GHz) with a Mali-400 GPU. Measured: idle CPU 1–6 %; recipe-grid scrolling at a
90th-percentile frame of 17–22 ms; serial loop average 100 ms, worst 103–115 ms under UI stress; cold start
about 1 s; 42–75 MB of memory.

- Redraw only on change: `TextView.put()` and change-checked setters.
- Endless animators run only while visible (`syncAnim`).
- Photos go through `RoundImage`: one draw pass, no outline clipping, no stacked overlay views.
- The rail and top bar are hardware layers.
- The serial threads run at urgent priority on a fixed-rate schedule. The loop logs any gap over 250 ms, and
  Settings → About this machine → Serial loop shows live figures.
