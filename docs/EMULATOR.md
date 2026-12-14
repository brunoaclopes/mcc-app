# Running the machine app on an emulator

The machine app talks to the power board over `/dev/ttyMT0`. An emulator has no such board, so an **emulator build**
simulates it inside the app (`machine/.../SimulatedBoard.kt`): status frames every 500 ms, the motor and its
direction, a bowl that heats towards the set temperature and cools when off, the scale (0 while the motor runs, as on
the machine), the lid and tare. Everything above the board, the safety checks included, is the real code.

## Build and install

    ./gradlew :app:assembleDebug -PmccEmulator
    adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk

`-PmccEmulator` (debug builds only):

- turns the simulated board on (`BuildConfig.SIMULATED_BOARD`); the app still uses it only when it runs on an emulator;
- adds the x86_64 native library;
- drops `android:sharedUserId` (an emulator has no platform key; `app/src/emulator/AndroidManifest.xml`).

Release builds, and debug builds without the flag, never contain the simulation path. An AVD of about 1024×600
(the machine's screen) shows the layout as on the machine.

## Playing the kitchen

    adb -s emulator-5554 shell am broadcast -a mcc.app.SIM --ez lid true      # open the lid (false: close it)
    adb -s emulator-5554 shell am broadcast -a mcc.app.SIM --ei grams 800     # 800 g in the bowl
    adb -s emulator-5554 shell am broadcast -a mcc.app.SIM --ei error 3       # a board error (0: clear it)
    adb -s emulator-5554 shell am broadcast -a mcc.app.SIM --ef speedUp 20    # heat and cool 20 times faster

Extras can be combined. Each broadcast logs the board's state: `adb logcat -s mcc.sim`.

Heating needs the empty-bowl reference and enough content, as on the machine: set the reference in the app with
0 g, then send `--ei grams 800`.

The bowl heats at about 0.35 °C/s (a litre of water: 4 minutes to 100 °C) and cools at 0.05 °C/s.
