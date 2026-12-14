# AGENTS.md

For an AI agent (Claude, ChatGPT, Copilot…) pointed at this repository, either with a request such as *"install
mcc-app on my Monsieur Cuisine"* or to change the code. Humans: the same install by hand is
[docs/SETUP.md](docs/SETUP.md); contributing is [CONTRIBUTING.md](CONTRIBUTING.md).

## Part 1: installing mcc-app on a machine

### Rules

- Talk to the person in their language, in short messages. Before anything, tell them what they need (below), that
  it voids the warranty, and that a mistake can leave the machine's tablet unusable. Get a clear *yes*.
- **Check the model first.** Ask the person to read the label under the machine. mcc-app runs on the
  **Monsieur Cuisine Connect, SKMC 1200** (Android 6 tablet). Repeat the model back and wait for confirmation. A
  Monsieur Cuisine **Smart** (SKMS…) or anything else: stop, it is not supported.
- **The service cover has two USB ports. Only the right-hand one, labelled "Android USB", may be connected to a PC.**
  The left one is wired to the power board; a PC on it can destroy the machine. Say this to the person before they
  plug anything in, and ask them to confirm which port they used.
- Ask before every step that writes to the machine (flashing, editing `/system`, installing), saying what it does
  in one sentence.
- Download the app only from this repository's releases, and check it against `SHA256SUMS.txt`. If it doesn't
  match, stop.
- Never type passwords for the person, never change their computer's security settings yourself.
- Never send commands to the machine's motor or heater yourself (no `am broadcast`, no serial port writes): the
  app does that, with its safety checks, once the person is in front of it.

### What the person needs

- The machine, a small Torx screwdriver (service cover underneath), a USB-A to USB-A data cable.
- A Linux or Windows PC with Internet. You install `adb` (Android platform-tools) and, for step 1, SP Flash Tool.

### Steps

1. **ADB on the machine.** If `adb devices` already lists it (`adb shell getprop ro.build.version.release` gives
   `6.0`, and `adb shell pm list packages` lists `de.silpion.mc2`), skip to step 2. Otherwise follow
   [EliasKotlyar/Monsieur-Cuisine-Connect-Hack](https://github.com/EliasKotlyar/Monsieur-Cuisine-Connect-Hack)
   with the person, with the tips in [docs/SETUP.md](docs/SETUP.md#1-get-adb-on-the-machine). **The backup of `boot`
   and `recovery` (better: the whole eMMC) is not optional.** It is the only way back.
2. **Download** `mcc-machine-<version>.apk` and `SHA256SUMS.txt` from
   <https://github.com/brunoaclopes/mcc-app/releases/latest>; `sha256sum -c SHA256SUMS.txt --ignore-missing`.
   (The phone app, `mcc-phone-<version>.apk`, is optional and goes on the person's phone.)
3. **Install and start:**

       adb install -r mcc-machine-<version>.apk
       adb shell am force-stop de.silpion.mc2
       adb shell am start -n mcc.app/.MainActivity

   The stock app is not removed or changed. If its machine service starts again, mcc-app shows "Stock app" and
   leaves the serial port alone; force-stop it again.
4. **Hand over to the person** for the first run ([docs/SETUP.md](docs/SETUP.md#4-first-run)): Unlock, then with
   the empty bowl and lid on, **Manual → Empty bowl**. Then the supervised tests in
   [docs/TEST-PLAN.md](docs/TEST-PLAN.md), in order, with the person watching the machine. Don't run them for
   them.
5. Optional, if the person asks: home screen ([SETUP §3](docs/SETUP.md#3-install-and-run)), recipes server
   ([SETUP §5](docs/SETUP.md#5-recipes-optional), [docker/README.md](docker/README.md)), Home Assistant
   ([docs/HOME-ASSISTANT.md](docs/HOME-ASSISTANT.md)), the phone app ([docs/PHONE.md](docs/PHONE.md)).

**Going back to stock:** `adb uninstall mcc.app` and reboot. If something went wrong at step 1, the backup and the
hack guide's restore instructions.

## Part 2: working on the code

- Read [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) first. Modules: `machine` (protocol and safety, pure Kotlin),
  `recipe`, `link`, `common` (shared Android code and the texts), `app` (machine tablet, API 23), `phone`
  (Compose), `server` and `recipe-repo` (Python).
- **Safety code** (`machine/`, `SafetyLimits`, anything that decides what the motor or heater does) needs a test in
  `machine/src/test` and a clear reason in the PR. Never loosen a limit without the maintainer asking.
- **Texts:** every user-visible text is a key in `common/src/main/assets/i18n/en.properties` and `pt.properties`
  (both kept complete) plus one line in `Strings.kt` or `PhoneStrings.kt`. See
  [docs/TRANSLATING.md](docs/TRANSLATING.md). For recipes use `L.s.recipeLanguage`, not the UI language.
- **Checks** (what CI runs):

      ./gradlew :link:test :machine:test :recipe:test :common:testDebugUnitTest :phone:testDebugUnitTest :app:assembleDebug :phone:assembleRelease
      (cd recipe-repo && python3 -m unittest discover -s tests && python3 tools/build_index.py)
      (cd server && python3 -m unittest)

- **Without a machine:** `./gradlew :app:assembleDebug -PmccEmulator` runs the machine app on an emulator with the
  power board simulated ([docs/EMULATOR.md](docs/EMULATOR.md)). Never point test commands at a real machine
  unless the person asks and is in front of it.
- Releases: [docs/RELEASING.md](docs/RELEASING.md). Only maintainers tag releases.
