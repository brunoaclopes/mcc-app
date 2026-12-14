# Setup

From a stock Monsieur Cuisine Connect to mcc-app running on it. Allow an afternoon the first time.

## What you need

- The machine (SKMC 1200), a small Torx screwdriver, and a USB-A to USB-A cable (or adapter plus extension).
- A Linux or Windows PC with `adb` and SP Flash Tool. You need these for step 1 only.
- Only to build the app yourself: JDK 17, the Android SDK (platform `android-37.2`, build tools 37) and NDK
  `26.3.11579264`. Android Studio installs all of them, or you can use the command-line tools.

> [!CAUTION]
> The service cover has two USB ports. **Only use the right-hand one, labelled "Android USB".** The left one is
> wired to the power board, and connecting a PC to it can destroy the machine.

## 1. Get ADB on the machine

This is the one step this project doesn't cover itself. Follow the community guide this project builds on:
**[EliasKotlyar/Monsieur-Cuisine-Connect-Hack](https://github.com/EliasKotlyar/Monsieur-Cuisine-Connect-Hack)**
([English](https://github.com/EliasKotlyar/Monsieur-Cuisine-Connect-Hack/blob/master/install_en/readme.md),
[Deutsch](https://github.com/EliasKotlyar/Monsieur-Cuisine-Connect-Hack/blob/master/install_de/readme.md)).
It uses SP Flash Tool to boot TWRP, then adds ADB properties to `/system/build.prop`.

Tips from doing it on firmware 4921 / app v292:

- **Back up first**, as the guide says: at least `boot` and `recovery`, and ideally the whole eMMC. SP Flash Tool's
  readback is slow (about 2 MB/s) but reliable. On Linux, remove `modemmanager` first, or it grabs the port.
- After boot, USB sometimes appears only after you unplug and re-plug the cable. `adb devices` must show the
  machine, and the screen asks you to accept the PC's key the first time.
- Optional, in `/system/build.prop` (from TWRP):
  - `qemu.hw.mainkeys=0` shows the Android navigation bar. mcc-app is full screen; swipe up from the bottom
    edge to reach it.
  - `service.adb.tcp.port=5555` turns on ADB over Wi-Fi (`adb connect <machine-ip>:5555`), so you can close the
    cover. Only do this on a network you trust: anyone on it can then reach ADB.
- Root (e.g. Magisk) is **not** needed for mcc-app. It only helps with debugging.
- The stock updaters (`com.adups.tgifota`, `de.silpion.mcupdater`) can overwrite the system. Consider blocking
  them on your router.

## 2. Download or build the app

**Download**: `mcc-machine-<version>.apk` from the [latest release](https://github.com/brunoaclopes/mcc-app/releases/latest).
Check it against `SHA256SUMS.txt` from the same page: `sha256sum -c SHA256SUMS.txt --ignore-missing`.

**Or build it** (JDK 17 and the Android SDK; the build fetches the NDK it needs):

```sh
git clone https://github.com/brunoaclopes/mcc-app.git && cd mcc-app
echo "sdk.dir=$HOME/Android/Sdk" > local.properties     # or set ANDROID_HOME
./gradlew :machine:test :recipe:test                     # pure Kotlin tests, no device needed
./gradlew :app:assembleRelease                           # app/build/outputs/apk/release/app-release.apk
```

Either way the APK is signed with the **public AOSP platform test key** in `signing/`. The machine's firmware is signed with
the same key, so the app may run as `android.uid.system`, which can open `/dev/ttyMT0` and the LED files
without root. That key is public knowledge and gives no access to anything else; see `signing/README.txt`.

## 3. Install and run

```sh
adb install -r mcc-machine-<version>.apk       # or app/build/outputs/apk/release/app-release.apk
adb shell am force-stop de.silpion.mc2         # the stock app must not hold the serial port
adb shell am start -n mcc.app/.MainActivity
```

If the stock app's machine service starts again, for example after a reboot, mcc-app detects it, shows
"Stock app" in the top bar and does not touch the port. Force-stop the stock app again.

**Make it the home screen** (optional): mcc-app can act as the launcher. Choose it in Android
**Settings → Home**. On this firmware the "complete action using" chooser always picks the stock app, so use the
Settings screen. To go back, pick the stock app there again, or uninstall mcc-app
(`adb uninstall mcc.app`). The stock app itself is never modified.

**Open at startup** (Settings → Machine, on by default): mcc-app opens by itself about 5 s after the tablet starts,
so it lands on top of other apps that open at boot. This works with any launcher as the home screen: the Home button
keeps opening the launcher, and the app stays one tap away.

## 4. First run

1. The app opens **locked**. Tap **Unlock** (top right) and confirm.
2. With the empty bowl and lid in place: **Manual → Empty bowl**. Heating stays refused until the app knows
   the empty-bowl weight.
3. Do the supervised tests in [TEST-PLAN.md](TEST-PLAN.md), in order, before cooking anything.

Settings → **Language** (every language the app has; see [TRANSLATING.md](TRANSLATING.md) to add one) and **Appearance** (Auto / Day / Night). For Auto, enter your
location as `latitude, longitude` so sunrise and sunset are right. Without it, the app estimates them from the
time zone.

## 5. Recipes (optional)

The machine downloads recipes from any static web server: a NAS, a Raspberry Pi, or `python3 -m http.server`.

```sh
cd recipe-repo
python3 tools/build_index.py              # validates recipes/*.json and writes index.json
python3 -m http.server 8088               # quick test from a laptop
```

Without a server of your own, Settings → **Recipe server** → **Monsieur Cuisine online recipes** lists the
official recipes of the Monsieur Cuisine website (downloaded when opened, then cached); it can be combined with a
server, which then wins for recipes both have. **Include member recipes** below it adds the recipes members
published on the website, tagged "Community" (Monsieur Cuisine does not check their settings).
**Moulinex Companion recipes** lists the Companion recipes of moulinex.pt (about 500, in Portuguese), converted for
this machine when opened; check each step before you start it.

On the machine: Settings → **Recipe server** → `http://<server-ip>:8088/` → **Save & sync**. Everything
downloaded is cached, so it keeps working offline: the list shows the cached copy at once and refreshes from the
server in the background (and again when it is older than 15 minutes). To add recipes, write your own or convert them (see
[../recipe-repo/README.md](../recipe-repo/README.md)).

For a permanent server (a ready-made Docker image that serves or pulls your recipes), your own recipes
repository, AI import and adding recipes from the phone, follow [SERVER-SETUP.md](SERVER-SETUP.md).

## 6. Home Assistant (optional)

You need an MQTT broker (e.g. the Mosquitto add-on) and the MQTT integration in Home Assistant. On the machine:
Settings → **Home Assistant** → broker address, port, user, password and, optionally, an **Area** such as
`Kitchen` → turn it on → **Save**. The device appears in Home Assistant by itself (MQTT discovery). Topics and
payloads: [HOME-ASSISTANT.md](HOME-ASSISTANT.md).

## 7. Phone alerts without Home Assistant (optional)

The machine can tell your phone when a recipe **needs you** (a machine step ended and the next step waits for
you) and when it is **ready**, through [ntfy](https://ntfy.sh), a free push service with an Android and iOS app.
No account is needed.

1. Install the ntfy app on the phone and subscribe to a topic. Anyone who knows the topic name can read it, so
   make one up that nobody will guess, e.g. `kitchen-7f3k9q`.
2. On the machine: Settings → **Phone alerts (ntfy)** → the same **Topic** → **Save & send test**. The phone
   should show "Test from the machine" within seconds.

**Server** is `https://ntfy.sh` unless you run your own ntfy server; **Access token** is only for a server or
topic that needs one (sent as `Authorization: Bearer <token>`). An empty topic turns the alerts off. Each alert is
one `POST <server>/<topic>` with the text as the body and the `Title`, `Tags` and `Priority` headers (priority 4,
high); a failure is logged and the alert dropped, never retried. This works alongside Home Assistant and the phone
app, which get the same events over MQTT ([HOME-ASSISTANT.md](HOME-ASSISTANT.md#events)).

## Updates

Settings → Machine → **Check for updates** (on by default): once a day, when the tablet is online, the machine asks
GitHub for the latest release (`api.github.com/repos/brunoaclopes/mcc-app/releases/latest`) and compares the
machine app in it (`mcc-machine-<version>.apk`) with the one installed. A newer one shows a note at the top of
Settings and a dot on the Settings button; a release that changed only the phone app or the server shows nothing.
It never downloads or installs anything: install it with adb as in [step 3](#3-install-and-run).

## Going back to stock

`adb uninstall mcc.app` and reboot. To undo step 1, restore your backups as described in the hack repository.
