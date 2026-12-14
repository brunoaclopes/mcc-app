# Contributing

Thanks for helping! A few ground rules, because this software drives a motor and a heater.

By sending a pull request you agree that your contribution is published under the project's licence
([PolyForm Noncommercial 1.0.0](LICENSE)) and that the author may also license it to others on other terms.

- **Safety limits live in one place**: `machine/src/main/kotlin/mcc/machine/MachineController.kt` (`SafetyLimits`).
  Changes there need a test in `machine/src/test` and a clear reason in the pull request.
- **No machine command without a person present.** Any change that alters the bytes sent to the power board must
  say how it was tested (see `docs/TEST-PLAN.md`). Enabling a new run mode (turbo, knead, roast, steam) needs a
  supervised live test first.
- **No stock content.** Don't commit code, recipes or images taken from the stock firmware or the stock app.
  Recipes you wrote yourself are welcome in `recipe-repo/recipes/`.
- **Translations**: every text of both apps is in `common/src/main/assets/i18n/<code>.properties`, one plain
  text file per language. A new language is a new file, and both apps list it by themselves; no Kotlin needed.
  See [docs/TRANSLATING.md](docs/TRANSLATING.md) and `python3 tools/i18n.py`.
- Keep the UI cheap: the tablet is a 2015 MT6580 with a Mali-400 GPU. See "Performance rules" in
  `docs/ARCHITECTURE.md`.

`master` is protected: every change is a pull request, and it can only be merged when CI passes. Security or
safety problems: report them privately ([SECURITY.md](SECURITY.md)), not in an issue.

GitHub Actions runs all of this on every pull request ([docs/RELEASING.md](docs/RELEASING.md)); run it locally
first to save a round trip:

    ./gradlew :link:test :machine:test :recipe:test :common:testDebugUnitTest :phone:testDebugUnitTest :app:assembleDebug :phone:assembleRelease
    (cd recipe-repo && python3 -m unittest discover -s tests && python3 tools/build_index.py)
    (cd server && python3 -m unittest)

To try a change in the machine app without a machine, run it on an emulator with the power board simulated:
[docs/EMULATOR.md](docs/EMULATOR.md).
