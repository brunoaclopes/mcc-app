# Supervised live tests (do these together, in order)

Rules for every test:
- Someone watches the machine.
- Hand ready on the app's red STOP button. The power switch is the last resort.
- Lid on and locked.

Setup: open the app → tap **Unlock** (top right) → confirm. Then **Manual** for T1–T6.

| # | Bowl | Settings | Expected | Checks |
|---|------|----------|----------|--------|
| T1 | empty | speed 1, 10 s | motor turns ~10 s and stops by itself | first motor run from our own app |
| T2 | empty | speed 2, 60 s; press STOP after ~5 s | stops immediately | STOP path |
| T3 | empty | speed 1, 60 s; from the laptop run `adb shell am force-stop mcc.app` after ~5 s | **unknown**: does the board stop when command frames stop, and how fast? | firmware watchdog; decides how much we rely on our own timer |
| T4 | empty | speed 2, reverse, 10 s | turns the other way | direction byte |
| T5 | empty | speed 1, 50 °C | refused: "set the empty-bowl reference" | heat interlock |
| T6 | empty → press "Empty bowl", then add 500 g water | speed 1, 50 °C, 3 min | heats, temperature rises to 50, stops after 3 min | first heat from our app |
| T7 | water | recipe step test: any recipe with only `run` steps | Start → runs → advances to the next step | recipe runner |
| T8 | empty | turbo, held 2 s (the switch has since been removed: turbo is always available) | short burst | turbo frame (C6) speed byte unverified |
| T8b | 500 g water | program "Boiled eggs, soft" (speed 0 with heat) | heats without the blade turning, boils | heat with motor off in normal mode |
| T8c | 1000 g water | program "Clean the bowl" | warm soak, then short bursts up to speed 6, no foam out of the lid | cleaning program |
| T9 | dough / water | knead, roast, steam, one per session, enabled one at a time | like the stock app | compare against stock-app sniffs |
| T10 | empty | Manual, time 0:00, speed 2, 20 s, then STOP | counts up from 0:00, stops on STOP; Pause from the phone keeps the count | stopwatch run |
| T11 | 1500 g cold water | a recipe step "100 °C, 2 min, speed 1" | after 2 min it says "heating on to 100°" and moves on once the bowl reads 95 °C or more | heat extension |
| T12 | vegetables | Programs → Any-vegetable soup, mixed, smooth, onion base; put in ~800 g of vegetables without weighing them | Next works it out: the water step asks for the matching amount, the ingredients show the weight, cooks, blends 4→10 gradually; with 100 g or 1.5 kg it asks to add or take some out | automatic soup |
| T13 | 300 g water | a recipe with a 250 g weigh step, hands-free weighing on | moves on 2–3 s after the amount is in; the next machine step waits for Start | hands-free weighing |
| T14 | none (phone only) | phone: import a recipe with normal cooking steps (a page or video), Add to the recipe server | accepted (no "bad mode"), shows on the machine within about a minute; a failed add shows its reason at the top of the review | phone upload |
| T15 | none (machine screen) | open a recipe from the grid, close it and open it again quickly; open and close the ingredients sheet twice fast | the detail grows out of the tapped card and shrinks back into it; a quick reopen turns around smoothly, no jump; run-screen countdown digits don't shift sideways | machine animations, tabular digits |
| T16 | none (phone) | clear the app's data (or fresh install), open Recipes; then remove a shopping item and Undo; Discard an imported recipe and Undo | card skeletons until the list arrives, photos blurred while loading; the item returns to its place; the recipe comes back in the sheet | phone loading, undo |
| T17 | none (screen off) | with the machine in standby, switch the Wi-Fi access point off for 2 minutes (or restart the router), then on | HA shows the machine unavailable, then online again within about a minute of Wi-Fi being back, without touching the tablet; the log says "wifi back after … s" | Wi-Fi watchdog |
| T18 | none (machine screen, then phone) | Settings → Recipe server → Monsieur Cuisine online recipes on; open Recipes, filter "Online", open two recipes, then switch Wi-Fi off and open them again; on the phone turn it on too and Open on the machine one online recipe | about a thousand recipes appear after the sync, none twice next to the server's; photos load; an opened recipe shows its ingredients and steps (a slow-cooking or sous-vide step is an instruction naming the program); opened recipes still open offline; the machine opens the phone's choice | online recipes |
| T19 | 1500 g water, empty-bowl reference set | Settings → Machine → Long programs off: a recipe step "2 h, 60 °C, speed 0" (or the Sous-vide program) → Start; then Long programs on → Start again, open the lid after ~5 min, close, Start again and let it run 2 h | off: refused with "Long programs are off"; on: runs past 99 min holding about 60 °C, stops on lid open, finishes at 2 h by itself; 60 g of water in an otherwise empty bowl heats, 30 g is refused | long runs, 50 g minimum |
| T20 | Wi-Fi, Monsieur Cuisine online recipes on | Settings → Recipe server → Include member recipes on → Recipes: search "Polvo à lagareiro", open the one tagged Comunidade, read the steps; then switch member recipes off | on: member recipes appear tagged Comunidade, the recipe opens with the member note first and machine steps with sensible settings; off: they disappear at once, official ones stay | member recipes |
| T21 | Empty bowl, mixer attachment | Recipes: a recipe that whips cream then chops (or a recipe step after "Coloque o acessório batedor" at speed 5+), go to the fast step → Start | the step shows "Retire: acessório batedor"; Start asks "Retirou o acessório batedor?" first; Remote asks too; a paused step resumes without asking; earlier mixer steps show "velocidade 4 no máximo" | mixer guard |
| T22 | 1000 g water, deep steamer basket | Programs → Steaming: lock the deep steamer basket onto the bowl in place of the lid → Start | the lid reads closed with the steamer on (same switch) and the steaming program runs; if it reads open, the steam programs need a change | steamer on the lid switch |
| T23 | AI server set | Recipes: open a server recipe → spark → "menos sal" → wait; star it before | an improved copy opens (My recipes), the original is gone from the list, the star carried over; delete the copy → the original is back; Home lists favourites above Programs | improve with AI, favourites |
| T24 | Wi-Fi | Settings → Recipe server → Moulinex Companion recipes on → Recipes: tag Moulinex, open a stew (Slow cook) and a whipped dessert (whisk) and read the steps; cook one simple recipe | the list fills (about 500, photos load; no rows of plain "Cenoura" or "Pastinaga" steaming guides); steps have weigh steps, machine steps with sensible speeds (paddle = reverse 1–3, whisk = mixer attachment 2–4, speed 3 at most while heating), "add …" steps where the Companion beeps, and no Companion words like "tampa reguladora" or "prima Start" | Moulinex source |
| T25 | — | Recipes: open any recipe → swipe the right column left, then tap Ingredientes | Passos shows every step (number, machine settings or grams, accessory chips, text) and scrolls; swiping back and the tabs both switch; changing people updates the grams in both | steps tab |
| T26 | — | Another launcher as Home (Settings → Home); Settings → Machine → Abrir ao ligar on; reboot the tablet; then press Home; then switch it off and reboot again | ~5 s after the boot animation mcc-app is on screen; Home opens the launcher; with the switch off the tablet stays on the launcher | open at startup |
| T27 | 500 g water | a recipe machine step without heat (e.g. speed 3, 1 min): before Start press + twice and − once; Start; while it runs press +, hold + for 2 s, tap "Receita: 1:00", and turn the knob both ways; Pause, press −, Resume; then hold − down to the end | the time changes by the step shown in the middle of the row (±10/30/60 s) and the change rises out of the dial; holding repeats; "Receita" puts the recipe time back; the dial has the knob ring while running; the motor never stops when time is added or taken off while running, the resumed run lasts the new time, − stops at 0:10 with "A step keeps at least 10 s"; on a speed 7+ step + stops at 15 min in all with "This step can't run any longer"; HA `run_total` shows the new length | step time |
| T28 | 500 g water | Manual: 5 min, speed 1 → hold Start; on the running screen tap +1 min twice, −30 s once, turn the knob right 3 detents; then a recipe step: same presets, and −1 min until it stops going down | the motor never stops; the digits jump by the amount and "+2 min" / "−30 s" / "+1:30" shows above them; the bar shrinks back; the minus presets grey out at 0:10; the run then ends by itself at the new time; HA `run_left`/`run_total` follow | time presets while running |

**T3 result (2026-11-21):** the board has its own watchdog. With the app killed mid-run (speed 1), the motor stopped almost
immediately, so a crashed or killed tablet app does not leave the motor running.

## Results 2026-11-21 (real machine, supervised)

| Test | Result |
|------|--------|
| Manual pause from the phone, Continuar, PARAR | pass: `paused` (remote) then `stopped` (stop_button); the Manual screen now shows the paused run |
| Recipe step: phone Pause, Iniciar resumes, PARAR pauses, phone Cancel | pass: `paused` remote, `paused` stop_button, `stopped` recipe_cancelled |
| Open on the machine from the phone at 6 servings | pass: amounts scaled on the machine; fixed the ingredients sheet staying open after a remote cancel |
| Phone "Ready" notification swiped away | pass: stays away until cooking starts |
| T3 watchdog | pass: board stops by itself almost at once |
| T8 turbo | pass: short burst, stops on release |
| T8c cleaning | pass: soak + bursts to speed 6, no foam; program now one wash step + rinse |
| T9a knead | pass: 15 s reverse, 35 s rest, 70 s forward (stock preset) |
| T9d heavy dough (opt-in, supervised, NOT yet run) | switch on Settings "Heavy dough (experimental)"; 700 g dough (e.g. 450 g flour, 250 g water): expect 20 s bursts at speed 2 alternating direction, 20 s rests, same total time; stay next to the machine, stop at once if the motor struggles, smells hot or the bowl base warms; then 1000 g, never above 1200 g (refused). With the switch off, above 600 g is refused |
| T9b roast | pass after fix: the board's roast mode does not stir by itself; the app now repeats 5 s stir + 30 s heat |
| T9c steam | pass: boils and steams at speed 1 (now in reverse, as the stock preset) |

Fixed during these runs: special modes showed "not enabled" on the Cook screen; the empty-bowl weight is kept across app
restarts (same boot only); heated restarts right after a pause no longer fail the weight check; the running view can be
reopened from the status pill; "stopped" only when the recipe ran something; "weighed" only on a steady reading.
