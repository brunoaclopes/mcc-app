# mcc-app

[![CI](https://github.com/brunoaclopes/mcc-app/actions/workflows/ci.yml/badge.svg)](https://github.com/brunoaclopes/mcc-app/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/brunoaclopes/mcc-app)](https://github.com/brunoaclopes/mcc-app/releases/latest)

An open replacement app for the **Silvercrest Monsieur Cuisine Connect** (SKMC 1200) kitchen machine.
It runs on the machine's own tablet and talks to the motor, heater and scale directly, without the cloud and
without the stock cooking app.

> [!IMPORTANT]
> **Start here:** this app needs ADB access to the machine's tablet first. That part is the community hack
> **[EliasKotlyar/Monsieur-Cuisine-Connect-Hack](https://github.com/EliasKotlyar/Monsieur-Cuisine-Connect-Hack)**
> ([English guide](https://github.com/EliasKotlyar/Monsieur-Cuisine-Connect-Hack/blob/master/install_en/readme.md),
> [Deutsch](https://github.com/EliasKotlyar/Monsieur-Cuisine-Connect-Hack/blob/master/install_de/readme.md)):
> follow it, with its backups, then come back for [docs/SETUP.md](docs/SETUP.md). Thanks to its authors: this
> project would not exist without their work.

| Day | Night |
|---|---|
| ![Home, day](docs/screenshots/home-day.png) | ![Home, night](docs/screenshots/home-night.png) |
| ![Manual control, day](docs/screenshots/manual-day.png) | ![Manual control, night](docs/screenshots/manual-night.png) |
| ![Automatic programs, day](docs/screenshots/programs-day.png) | ![Automatic programs, night](docs/screenshots/programs-night.png) |

<sub>Screenshots from the machine, in Portuguese. The recipe photo on Home is blurred: it comes from a private recipe collection.</sub>

> [!WARNING]
> This software switches a 1000 W heater and a blade motor. It has **hard safety limits** (below), but it is a
> hobby project: use it only while you are standing at the machine, and at your own risk. Installing it requires
> opening the machine's service cover and modifying its firmware, which may void your warranty.
> Not affiliated with, endorsed by or supported by Lidl, Silvercrest or Silpion. "Monsieur Cuisine" and
> "Silvercrest" are trademarks of their owners and are used here only to say which machine this works with.

## What it does

- **Manual cooking**: time, speed (1–10) and temperature (37–130 °C) on three big dials, reverse, scale and tare.
  Time 0:00 runs as a stopwatch until you stop it. Works with the touch screen or the machine's jog knob.
- **Guided recipes** from a recipe server you control (any static web server). Preparation steps, weighing with a
  live gauge, and machine steps that run only after you hold Start. A machine step's time can be changed with
  − / + under the dial (hold to repeat, or the jog knob while it runs) before it starts, while it runs and while it
  is paused; the middle of that row then shows the recipe's own time, and a tap goes back to it.
- **Change the time while it runs**: the big running screen has −1 min / −30 s and +30 s / +1 min beside the digits
  (and the jog knob turns it 30 s a detent), for recipe steps and manual runs alike. The motor keeps going.
- **Monsieur Cuisine online recipes** (optional, off by default): also list the official recipes of the Monsieur
  Cuisine website, read live from its public recipe API. A recipe is downloaded when you open it and then works
  offline; nothing from it is stored in this repository. A second switch, **Include member recipes**, adds the
  recipes members published on the website (tagged "Community"; their settings are not checked by Monsieur Cuisine).
- **Moulinex Companion recipes** (optional, off by default): the Companion recipes of moulinex.pt (about 500, in
  Portuguese), read live from the recipe API the Moulinex website uses and converted for this machine when you open
  one: blade speeds 1–12 scaled to 1–10, the stirring paddle as gentle reverse, the whisk as the mixer attachment,
  steaming with the cooking pot or the steamer baskets, the Companion programs as machine steps, its alarms as
  "add …" steps, weighed ingredients as weigh steps. Nothing from it is stored in this repository.
- **Automatic programs**: an **any-vegetable soup**: put in as many vegetables as you like, the machine weighs them
  and works out the water, time and portions (firmness, chunky or blended at three levels, optional onion base), boiled eggs, rice, steamed vegetables, melting chocolate, smoothie, purée, proofing dough, slow cooking, sous-vide, yoghurt,
  reheating, and **cleaning** programs. They are ordinary guided recipes, so the same limits apply.
- **Heated steps reach their temperature**: when a step's time runs out before the bowl is hot (a big or cold
  bowl), it keeps heating until it is, within a cap, and says so.
- **Hands-free weighing** (weigh steps move on by themselves at the amount), **keep warm** after a heated
  recipe, **"what can I make?"** (the search matches ingredients: "chicken, rice"), a **cooking history** ("Cooked
  lately") and a **"ready about"** time for the whole recipe, also in Home Assistant. What comes next: [docs/ROADMAP.md](docs/ROADMAP.md).
- **Accessories**: each recipe lists the original accessories it uses (mixer attachment, cooking pot, steamer
  baskets), and the cook screen shows at every step what to put in or take out. The mixer attachment is only for
  speeds 1 to 4, so before a faster step the machine asks whether it is out, even when the recipe forgets to say so.
- **Favourites**: star a recipe; favourites come first on Home and in Recipes, on the machine and the phone.
- **Improve with AI** (optional): ask for a change to any recipe ("less salt", "for 6", "brown the onion longer");
  the improved copy is saved in My recipes and shown instead of the original (delete it to go back).
- **AI recipe import** (optional): point it at any OpenAI-compatible server (OpenAI, or one on your own network)
  and turn a web page, pasted text or a cooking video into a guided recipe. Settings from other machines ("10 min/100°C/speed 1")
  are converted, and anything outside the machine limits is adjusted and listed. The AI only writes recipes.
- **Home Assistant** over MQTT: status, temperature, speed, weight, lid, finish time and a Stop button. Home
  Assistant can stop, pause or tare. With the opt-in remote start, it can start one run you prepared and permitted
  at the machine, and nothing else.
- **Phone app** ([docs/PHONE.md](docs/PHONE.md)): live status, Stop and Pause, notifications when the recipe needs
  you or is ready, a live progress notification, recipes that follow the machine's current step, "open on the
  machine", cook-along pages, a shopping list, recipe import (share a page or video to it), a home-screen widget and
  a Quick Settings tile. Works on phones without Google services and adapts to foldables.
- **The RGB LED** shows the state (idle, running, heating, done, error), as in the stock app.
- **Day and night looks** (Auto follows sunrise and sunset), **English and European Portuguese**, and more languages as plain text files ([how to translate](docs/TRANSLATING.md)).
- **Opens at startup** (on by default), while the Home button keeps opening the launcher you chose.
- Fast on the 2015-era tablet: 1–6 % CPU at idle, a fixed 100 ms machine loop.

## Safety model, in short

- Controls are **locked at every app start**. Unlocking needs a confirmation, and starting needs a **900 ms hold**.
- A red **STOP** is always on screen. The jog knob never starts anything; Home Assistant only with the opt-in remote start.
- The machine layer refuses unsafe requests whatever asks for them: speed > 3 with heat or in reverse,
  more than 130 °C, more than 99 min (15 min above speed 6; up to 12 h only for **long programs**, below), and heat without a known empty-bowl weight or with
  less than 50 g in the bowl (the stock app has no minimum; the power board reports dry heating itself).
- It **stops** when the lid opens, the power board reports an error, or no valid board frame arrives for 1.5 s.
- Every run mode (normal, turbo, knead, roast, steam) passed a supervised live test before it was turned on, and
  each keeps its own limits: turbo runs only while held (10 s at most, never with heat, reverse or a bowl at 60 °C or
  more), roast stirs at speed 1 at most.
- **Long programs** (slow cooking, sous-vide, yoghurt; Settings → Machine, off by default): one run may last up to
  12 h, but only heated to 95 °C or less at speed 0–1; the lid, board errors and lost frames still stop it.
- The app hands the serial port back if the stock machine service is running: never two writers.

Details: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md#safety).

## Getting started

1. **Get ADB access to the machine** with the community hack:
   [EliasKotlyar/Monsieur-Cuisine-Connect-Hack](https://github.com/EliasKotlyar/Monsieur-Cuisine-Connect-Hack)
   ([English guide](https://github.com/EliasKotlyar/Monsieur-Cuisine-Connect-Hack/blob/master/install_en/readme.md)).
   Make the backups it tells you to make. **Only ever connect the right-hand "Android USB" port**; the left port
   belongs to the power board.
2. **Install the app** over ADB: download `mcc-machine-<version>.apk` from the
   [latest release](https://github.com/brunoaclopes/mcc-app/releases/latest), or build it yourself. No root needed:
   the app is signed with the public AOSP test key that the firmware trusts.
3. Optional: the **phone app** (`mcc-phone-<version>.apk` from the same release, [docs/PHONE.md](docs/PHONE.md)).
4. Optional: **serve recipes** and import them from the web and videos, with the ready-made server images
   ([docs/SERVER-SETUP.md](docs/SERVER-SETUP.md)), and **connect Home Assistant**.

The full walk-through is in [docs/SETUP.md](docs/SETUP.md). Using an AI agent? Point it at [AGENTS.md](AGENTS.md).

## Repository map

| Path | What's inside |
|---|---|
| [`machine/`](machine) | Pure Kotlin machine layer: serial frame encoder/decoder, temperature table, `MachineController` with every safety limit. Tests replay real captures. |
| [`recipe/`](recipe) | Pure Kotlin recipe layer: the `mcc-recipe/1` and multilingual `mcc-recipe/2` model, expansion of machine steps, and the step-by-step `RecipeRunner`. |
| [`link/`](link) | Pure Kotlin MQTT contract (state, events, commands) shared by the machine app and the phone app. |
| [`common/`](common) | Android library shared by both apps: design tokens, icons, widgets, translations, recipe store, fonts and program photos. |
| [`app/`](app) | The machine (tablet) app: serial service, UI, LED, jog knob, MQTT bridge. |
| [`phone/`](phone) | The phone companion app (Compose, Material 3): status, notifications, recipes, shopping list. |
| [`recipe-repo/`](recipe-repo) | Template for your own recipes repository: format spec, converters (recipe websites, stock-app JSON), index builder, sample recipes, and the Docker image that serves it. |
| [`server/`](server) | Upload service (Docker): the phone publishes imported recipes to your recipes repository through it, and it transcribes cooking videos (yt-dlp subtitles, Whisper). |
| [`signing/`](signing) | The public AOSP platform test key (why: [signing/README.txt](signing/README.txt)). |
| [`tools/`](tools) | Maintainer scripts: program photos, the phone app's release key, repository protections ([docs/RELEASING.md](docs/RELEASING.md)). |
| [`.github/`](.github) | CI, releases (APKs), server images on `ghcr.io`, Dependabot ([docs/RELEASING.md](docs/RELEASING.md)). |
| [`docs/`](docs) | Setup, architecture, protocol, Home Assistant, test plan. |

## Documentation

- [docs/SETUP.md](docs/SETUP.md): from a stock machine to this app running, step by step
- [AGENTS.md](AGENTS.md): the install and the code rules, written for an AI agent helping you
- [docs/SERVER-SETUP.md](docs/SERVER-SETUP.md): recipe server, AI server, upload service and Whisper, for recipes and phone/video import
- [docs/RELEASING.md](docs/RELEASING.md): CI, releases, server images, versions and the signing keys
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md): how the code fits together, safety, LED, knob, UI and performance rules
- [docs/PROTOCOL.md](docs/PROTOCOL.md): the tablet ↔ power-board serial protocol
- [docs/HOME-ASSISTANT.md](docs/HOME-ASSISTANT.md): MQTT topics, payloads, events and commands
- [docs/PHONE.md](docs/PHONE.md): the phone companion app
- [docs/TEST-PLAN.md](docs/TEST-PLAN.md): the supervised live tests
- [docs/ROADMAP.md](docs/ROADMAP.md): what is done and what comes next
- [recipe-repo/README.md](recipe-repo/README.md) and [recipe-repo/FORMAT.md](recipe-repo/FORMAT.md): recipes

## Status

| Area | State |
|---|---|
| Serial protocol, lid, scale, tare, motor at speed 1 and 3, heat to 50 °C | verified live while the stock app drove the machine (captures in `machine/src/test/resources/captures`) |
| This app driving the motor and heater | tested live and supervised (2026-11-21): manual runs, recipe steps, pause and stop from the phone, the board's own watchdog ([docs/TEST-PLAN.md](docs/TEST-PLAN.md)) |
| Turbo, knead, roast, steam, cleaning | tested live (2026-11-21) and enabled, with the limits above |
| UI, recipes, MQTT, LED, knob, phone app | working on the device |
| Recipe import (web pages, videos) and phone uploads | working with the AI and upload servers ([docs/SERVER-SETUP.md](docs/SERVER-SETUP.md)) |

Tested on power-board firmware 4921 and stock app v292 (Android 6, MT6580).

## Licence

[PolyForm Noncommercial 1.0.0](LICENSE): free to use, study, change and share for any **non-commercial** purpose
(personal use, hobby projects, research, schools, charities). Selling it, or using it in a commercial product or
service, is not allowed without the author's permission; open an issue to ask.

Third-party parts keep their own licences: [THIRD-PARTY.md](THIRD-PARTY.md). Contributions: [CONTRIBUTING.md](CONTRIBUTING.md).
Security and safety problems: [SECURITY.md](SECURITY.md).
