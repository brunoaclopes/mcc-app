package mcc.app.i18n

import mcc.machine.BoardError
import mcc.machine.RejectCode
import mcc.machine.StartResult
import mcc.machine.StopReason
import mcc.recipe.Mode
import mcc.recipe.RecipeRunner
import mcc.recipe.Step

/**
 * Every user-visible text of the machine (and the ones the phone shares), in the active language [L.s]. The wording
 * lives in the language files, `common/src/main/assets/i18n/<code>.properties`; this class only picks the right text
 * and fills in its {placeholders}. A new text is a key in en.properties (and the other files) plus a line here.
 */
class Strings(private val tx: Texts) {
    val code: String get() = tx.code
    val locale: java.util.Locale get() = tx.locale
    /** The language's own name, for the pickers. */
    val languageName = tx["language.name"]
    /**
     * Language the recipes are shown in: the UI language, unless the file sets `language.recipes`. Every recipe shows;
     * one without this language shows in English (or any language it has), with a Translate button when the AI is set up.
     */
    val recipeLanguage = tx.own("language.recipes") ?: tx.code
    // navigation / chrome
    val navHome = tx["navHome"]; val navManual = tx["navManual"]; val navRecipes = tx["navRecipes"]
    val navCook = tx["navCook"]; val navSettings = tx["navSettings"]
    val keepRecipe = tx["keepRecipe"]; val cancelRecipe = tx["cancelRecipe"]; val cancelRecipeTitle = tx["cancelRecipeTitle"]; fun cancelRecipeBody(title: String) = tx.f("cancelRecipeBody", "title" to title)
    val continueLabel = tx["continueLabel"]; val manualPausedInfo = tx["manualPausedInfo"]; val switchRecipeTitle = tx["switchRecipeTitle"]; fun switchRecipeBody(old: String, step: Int, new: String) = tx.f("switchRecipeBody", "old" to old, "step" to step, "new" to new); val switchRecipeOk = tx["switchRecipeOk"]
    val navPrograms = tx["navPrograms"]; val programsSubtitle = tx["programsSubtitle"]
    val emptyBowlNeeded = tx["emptyBowlNeeded"]
    val stop = tx["stop"]; val stopped = tx["stopped"]
    val ready = tx["ready"]; val running = tx["running"]; val offline = tx["offline"]; val stockApp = tx["stockApp"]
    val lidOpen = tx["lidOpen"]; val lidClosed = tx["lidClosed"]
    val lidShortOpen = tx["lidShortOpen"]; val lidShortClosed = tx["lidShortClosed"]
    val locked = tx["locked"]; val unlocked = tx["unlocked"]
    val controlsLocked = tx["controlsLocked"]; val controlsUnlocked = tx["controlsUnlocked"]
    val unlockTitle = tx["unlockTitle"]; val unlockBody = tx["unlockBody"]; val unlock = tx["unlock"]
    val cancel = tx["cancel"]
    fun greeting(hour: Int): String {
        val h = tx.ints("greeting.hours")
        return tx[if (hour >= h[0] && hour < h[1]) "greeting.morning" else if (hour >= h[1] && hour < h[2]) "greeting.afternoon" else "greeting.evening"]
    }
    val brand = tx["brand"]

    // home
    val homeTitle = tx["homeTitle"]; val machine = tx["machine"]; val manualControl = tx["manualControl"]
    val scale = tx["scale"]; val tare = tx["tare"]; val scaleZeroed = tx["scaleZeroed"]; val cannotTare = tx["cannotTare"]
    val bowl = tx["bowl"]; val cooking = tx["cooking"]; val quickStart = tx["quickStart"]; val ideas = tx["ideas"]
    val presetChop = tx["presetChop"]; val presetBlend = tx["presetBlend"]; val presetStir = tx["presetStir"]; val presetWarm = tx["presetWarm"]
    val stockAppUsing = tx["stockAppUsing"]; val waitingBoard = tx["waitingBoard"]; val attention = tx["attention"]
    fun machineReports(e: String) = tx.f("machineReports", "e" to e)
    val paused = tx["paused"]; val closeLidToCook = tx["closeLidToCook"]
    val readyUnlocked = tx["readyUnlocked"]; val readyLocked = tx["readyLocked"]
    val left = tx["left"]
    val notWhileRunning = tx["notWhileRunning"]
    fun foodInBowl(g: Int) = tx.f("foodInBowl", "g" to g)
    val setEmptyBowlHint = tx["setEmptyBowlHint"]
    fun heatingTo(c: Int) = tx.f("heatingTo", "c" to c)
    val hotCareful = tx["hotCareful"]; val cool = tx["cool"]; val warm = tx["warm"]
    val finishedEnjoy = tx["finishedEnjoy"]
    fun stepOfTap(a: Int, b: Int) = tx.f("stepOfTap", "a" to a, "b" to b)
    val whatCooking = tx["whatCooking"]
    fun recipesTapBrowse(n: Int) = tx.f("recipesTapBrowse", "n" to n)
    fun speedN(n: Int) = tx.f("speedN", "n" to n)

    // manual
    val manualSubtitle = tx["manualSubtitle"]; val runningTapStop = tx["runningTapStop"]
    val time = tx["time"]; val speed = tx["speed"]; val temperature = tx["temperature"]
    val reverse = tx["reverse"]; val emptyBowl = tx["emptyBowl"]
    val reverseLimit = tx["reverseLimit"]; val heatLimit = tx["heatLimit"]
    val tagMine = tx["tagMine"]; val aiTitle = tx["aiTitle"]; val aiAddress = tx["aiAddress"]; val aiAddressHint = tx["aiAddressHint"]
    val aiModel = tx["aiModel"]; val aiModelHint = tx["aiModelHint"]; val aiKey = tx["aiKey"]; val aiKeyHint = tx["aiKeyHint"]
    val aiHelp = tx["aiHelp"]; val aiTest = tx["aiTest"]; fun aiOk(models: Int) = tx.f("aiOk", "models" to models); val aiSaved = tx["aiSaved"]
    val aiImport = tx["aiImport"]; val aiImportBody = tx["aiImportBody"]; val aiImportHint = tx["aiImportHint"]; val aiImportGo = tx["aiImportGo"]
    val aiWorking = tx["aiWorking"]; fun aiDone(title: String) = tx.f("aiDone", "title" to title); fun aiFailed(why: String) = tx.f("aiFailed", "why" to why)
    /** A language's name in this language ("Italian", "italiano"), from its code. */
    fun languageNamed(code: String): String =
        java.util.Locale.forLanguageTag(code).getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }.ifBlank { code }
    // the Translate button of a recipe that lacks the recipe language
    fun translateTo(code: String) = tx.f("translateTo", "language" to languageNamed(code))
    fun translating(code: String) = tx.f("translating", "language" to languageNamed(code))
    fun translatedTo(code: String) = tx.f("translatedTo", "language" to languageNamed(code))
    fun translateFailed(why: String) = tx.f("translateFailed", "why" to why)
    fun translationNotShared(why: String) = tx.f("translationNotShared", "why" to why)
    val aiNotSet = tx["aiNotSet"];val aiNoTranslation = tx["aiNoTranslation"]; fun aiChanges(n: Int) = tx.plural("aiChanges", n); val deleteRecipe = tx["deleteRecipe"]; val deleteRecipeBody = tx["deleteRecipeBody"]
    val remote = tx["remote"]; val remoteOffHint = tx["remoteOffHint"]; val remoteNoStep = tx["remoteNoStep"]; val remoteTitle = tx["remoteTitle"]
    fun remoteBody(what: String, minutes: Int) = tx.f("remoteBody", "what" to what, "minutes" to minutes); val remoteAllow = tx["remoteAllow"]; fun remoteLeft(min: Int) = tx.f("remoteLeft", "min" to min)
    val remoteCancelled = tx["remoteCancelled"]; val remoteSetting = tx["remoteSetting"]; val remoteSettingHelp = tx["remoteSettingHelp"]; val remoteWindow = tx["remoteWindow"]
    fun remoteArmed(minutes: Int) = tx.f("remoteArmed", "minutes" to minutes)
    val remoteLoadSetting = tx["remoteLoadSetting"]; val remoteLoadHelp = tx["remoteLoadHelp"]; fun remoteLoaded(title: String) = tx.f("remoteLoaded", "title" to title)
    val standbyTitle = tx["standbyTitle"]; fun standbyBody(s: Int) = tx.f("standbyBody", "s" to s); val standbyNow = tx["standbyNow"]
    val lightSound = tx["lightSound"]; val soundSetting = tx["soundSetting"]; val soundOff = tx["soundOff"]; val soundQuiet = tx["soundQuiet"]; val soundNormal = tx["soundNormal"]
    val ledAnimSetting = tx["ledAnimSetting"]; val ledAnimHelp = tx["ledAnimHelp"]; val ledBrightness = tx["ledBrightness"]
    val bootSetting = tx["bootSetting"]; val bootHelp = tx["bootHelp"]
    val standbySetting = tx["standbySetting"]; val standbyHelp = tx["standbyHelp"]; val standbyAfter = tx["standbyAfter"]
    val turbo = tx["turbo"]
    val emptyBowlTitle = tx["emptyBowlTitle"]; val emptyBowlBody = tx["emptyBowlBody"]; val emptyBowlOk = tx["emptyBowlOk"]; val emptyBowlSaved = tx["emptyBowlSaved"]
    val scaleNotReady = tx["scaleNotReady"]
    val lockedHint = tx["lockedHint"]
    val seconds = tx["seconds"]; val minutes = tx["minutes"]
    val stirringOff = tx["stirringOff"]; val off = tx["off"]; val noHeat = tx["noHeat"]
    val remaining = tx["remaining"]; val target = tx["target"]
    fun bowlTemp(c: Int) = tx.f("bowlTemp", "c" to c); val bowlBelow37 = tx["bowlBelow37"]
    // stopwatch runs (Manual, time 0:00) and heated steps still heating after their time
    val stopwatch = tx["stopwatch"]; val elapsed = tx["elapsed"]; fun waitingForHeat(c: Int) = tx.f("waitingForHeat", "c" to c)
    /** Shown under the timer when a kneading step runs in bursts with pauses because the bowl holds a lot of dough. */
    val gentleKnead = tx["gentleKnead"]
    val heavyDoughTitle = tx["heavyDoughTitle"]; val heavyDoughBody = tx["heavyDoughBody"]; val heavyDoughOk = tx["heavyDoughOk"]
    // the automatic soup
    val soupTitle = tx["soupTitle"]; val soupSubtitle = tx["soupSubtitle"]; val soupVeg = tx["soupVeg"]; val soupVegHelp = tx["soupVegHelp"]
    val soupKind = tx["soupKind"]; val soupTender = tx["soupTender"]; val soupMixed = tx["soupMixed"]; val soupFirm = tx["soupFirm"]; val soupKindHelp = tx["soupKindHelp"]
    val soupTexture = tx["soupTexture"]; val soupChunky = tx["soupChunky"]; val soupRustic = tx["soupRustic"]; val soupSmooth = tx["soupSmooth"]; val soupVelvety = tx["soupVelvety"]
    val soupOnion = tx["soupOnion"]; val soupOnionHelp = tx["soupOnionHelp"]; val soupSaute = tx["soupSaute"]; val soupSauteHelp = tx["soupSauteHelp"]; val soupStart = tx["soupStart"]; val soupTile = tx["soupTile"]; val soupTileMeta = tx["soupTileMeta"]
    fun soupExample(veg: Int, water: Int, minutes: Int, portions: Int) = tx.f("soupExample", "veg" to veg, "water" to water, "minutes" to minutes, "portions" to portions)
    fun wrongAmount(g: Int?, min: Int, max: Int) = when {
        g == null -> tx["wrongAmount.unsteady"]
        g < min -> tx.f("wrongAmount.tooLittle", "g" to g, "min" to min, "max" to max)
        else -> tx.f("wrongAmount.tooMuch", "g" to g, "min" to min, "max" to max)
    }; fun upTo(g: Int) = tx.f("upTo", "g" to g)
    fun recipeReadyAt(t: String) = tx.f("recipeReadyAt", "t" to t); val tagCooked = tx["tagCooked"]
    val autoWeighSetting = tx["autoWeighSetting"]; val autoWeighHelp = tx["autoWeighHelp"]; val keepWarm = tx["keepWarm"]; val keepWarmOn = tx["keepWarmOn"]
    val holdToStart = tx["holdToStart"]; val holdToResume = tx["holdToResume"]; val pause = tx["pause"]
    val waitingMachine = tx["waitingMachine"]; val closeLidToStart = tx["closeLidToStart"]
    val unlockToStart = tx["unlockToStart"]
    val heatNeedsReference = tx["heatNeedsReference"]
    fun heatNeedsContent(now: Int) = tx.f("heatNeedsContent", "now" to now)
    fun pressHold(summary: String) = tx.f("pressHold", "summary" to summary)
    fun runningAt(speed: Int) = tx.f("runningAt", "speed" to speed)
    /** Short time, the same in every language: "45 s", "2 min", "2 min 5 s". */
    fun duration(sec: Int) = when { sec < 60 -> "$sec s"; sec % 60 == 0 -> "${sec / 60} min"; else -> "${sec / 60} min ${sec % 60} s" }

    // recipes
    val recipesTitle = tx["recipesTitle"]
    fun recipesCount(n: Int) = tx.plural("recipesCount", n)
    fun stepsCount(n: Int) = tx.f("stepsCount", "n" to n)
    val offlineCopy = tx["offlineCopy"]; val serverUnreachable = tx["serverUnreachable"]
    val longRunsSetting = tx["longRunsSetting"]; val longRunsHelp = tx["longRunsHelp"]
    val onlineUnreachable = tx["onlineUnreachable"]; val onlineSetting = tx["onlineSetting"]; val onlineHelp = tx["onlineHelp"]; val tagOnline = tx["tagOnline"]
    val memberSetting = tx["memberSetting"]; val memberHelp = tx["memberHelp"]; val tagMember = tx["tagMember"]
    // favourites, accessories, improving a recipe with the AI
    val tagFavourites = tx["tagFavourites"]; val favAdded = tx["favAdded"]; val favRemoved = tx["favRemoved"]; val favourite = tx["favourite"]
    val accessories = tx["accessories"]; fun accPut(name: String) = tx.f("accPut", "name" to name); fun accRemove(name: String) = tx.f("accRemove", "name" to name)
    val mixerIn = tx["mixerIn"]; val removeMixerTitle = tx["removeMixerTitle"]; val removeMixerBody = tx["removeMixerBody"]; val removeMixerGo = tx["removeMixerGo"]
    val aiTweak = tx["aiTweak"]; val aiTweakBody = tx["aiTweakBody"]; val aiTweakHint = tx["aiTweakHint"]; val aiTweakGo = tx["aiTweakGo"]
    fun aiTweakDone(title: String) = tx.f("aiTweakDone", "title" to title); val aiTweakMine = tx["aiTweakMine"]
    fun stepsTab(n: Int) = tx.f("stepsTab", "n" to n)
    val moulinexSetting = tx["moulinexSetting"]; val moulinexHelp = tx["moulinexHelp"]; val moulinexUnreachable = tx["moulinexUnreachable"]
    val searchHint = tx["searchHint"]; val syncing = tx["syncing"]; val all = tx["all"]
    val noRecipes = tx["noRecipes"]
    fun nothingMatches(q: String) = tx.f("nothingMatches", "q" to q)
    val nothingInFilter = tx["nothingInFilter"]; fun aiImporting(s: Int) = tx.f("aiImporting", "s" to s); fun heatAdd(missing: Int) = tx.f("heatAdd", "missing" to missing); val autoLocked = tx["autoLocked"]
    fun opening(t: String) = tx.f("opening", "t" to t)
    fun cannotOpen(m: String) = tx.f("cannotOpen", "m" to m)
    /** "45 min", "2 h", "2 h 15": the same in every language. */
    fun minutesShort(m: Int) = if (m < 90) "$m min" else if (m % 60 == 0) "${m / 60} h" else "${m / 60} h ${m % 60}"
    fun ofMax(n: Int) = tx.f("ofMax", "n" to n)
    fun kcal(n: Int) = tx.f("kcal", "n" to n)
    fun machineSteps(n: Int) = tx.f("machineSteps", "n" to n)
    val ingredients = tx["ingredients"]; val converterNotes = tx["converterNotes"]
    val startCooking = tx["startCooking"]; val nothingMoves = tx["nothingMoves"]; val scaledNote = tx["scaledNote"]

    // cook
    val cookTitle = tx["cookTitle"]; val guidedCooking = tx["guidedCooking"]
    fun stepOf(a: Int, b: Int) = tx.f("stepOf", "a" to a, "b" to b)
    fun aboutMinutes(m: Int) = tx.f("aboutMinutes", "m" to m)
    val kindPrepare = tx["kindPrepare"]; val kindWeigh = tx["kindWeigh"]; val kindMachine = tx["kindMachine"]
    val reZero = tx["reZero"]; val back = tx["back"]; val next = tx["next"]; val skip = tx["skip"]; val finish = tx["finish"]
    val nothingCooking = tx["nothingCooking"]; val nothingCookingBody = tx["nothingCookingBody"]; val browseRecipes = tx["browseRecipes"]
    val cleanShort = tx["cleanShort"]
    val youNeed = tx["youNeed"]; val notesWord = tx["notesWord"]
    fun ingredientsFor(r: mcc.recipe.Recipe?) = ingredients
    fun notesFor(r: mcc.recipe.Recipe?) = if (kind(r) == 0) converterNotes else notesWord
    // notes after cooking ("How was it?")
    val noteTitle = tx["noteTitle"]; val noteBody = tx["noteBody"]; val noteHint = tx["noteHint"]; val noteSave = tx["noteSave"]
    val noteSaved = tx["noteSaved"]; val noteDeleted = tx["noteDeleted"]; fun noteYours(date: String) = tx.f("noteYours", "date" to date)
    val noteDelete = tx["noteDelete"]; val noteDeleteBody = tx["noteDeleteBody"]; val noteEdit = tx["noteEdit"]; val noteAdd = tx["noteAdd"]
    fun noteChip(c: mcc.app.RecipeNotes.Chip) = tx["note." + c.code]
    /** A note's date, short: "12 Dec". */
    fun noteDate(at: Long) = java.text.SimpleDateFormat("d MMM", locale).format(java.util.Date(at))
    // "Ready by…"
    val readyBy = tx["readyBy"]; fun readyByBody(time: String) = tx.f("readyByBody", "time" to time); fun readyByStart(t: String) = tx.f("readyByStart", "t" to t)
    fun readyByLate(t: String) = tx.f("readyByLate", "t" to t); val readyByRemind = tx["readyByRemind"]
    fun readyBySet(recipe: String, t: String) = tx.f("readyBySet", "recipe" to recipe, "t" to t); val readyByCancel = tx["readyByCancel"]; val readyByCancelled = tx["readyByCancelled"]
    fun readyByLine(start: String, ready: String) = tx.f("readyByLine", "start" to start, "ready" to ready)
    fun readyByNow(recipe: String, t: String) = tx.f("readyByNow", "recipe" to recipe, "t" to t); fun readyByLabel(t: String) = tx.f("readyByLabel", "t" to t)
    val readyByOpen = tx["readyByOpen"]
    val startProgram = tx["startProgram"]; val startCleaning = tx["startCleaning"]; val doneProgram = tx["doneProgram"]; val doneCleaning = tx["doneCleaning"]
    val finishedProgram = tx["finishedProgram"]; val finishedCleaning = tx["finishedCleaning"]
    /** Wording by what is loaded: the cleaning program, another program, or a recipe. */
    private fun kind(r: mcc.recipe.Recipe?) = when { r == null || r.source?.kind != "program" -> 0; r.id.startsWith("program-clean") -> 2; else -> 1 }
    fun startFor(r: mcc.recipe.Recipe?) = when (kind(r)) { 2 -> startCleaning; 1 -> startProgram; else -> startCooking }
    fun doneFor(r: mcc.recipe.Recipe?) = when (kind(r)) { 2 -> doneCleaning; 1 -> doneProgram; else -> bomApetite }
    fun finishedFor(r: mcc.recipe.Recipe?) = when (kind(r)) { 2 -> finishedCleaning; 1 -> finishedProgram; else -> finishedEnjoy }
    val bomApetite = tx["bomApetite"]; val allDone = tx["allDone"]; val cookElse = tx["cookElse"]; val backToLast = tx["backToLast"]
    val lastStep = tx["lastStep"]
    fun upNext(s: String) = tx.f("upNext", "s" to s)
    fun weighGrams(g: Int) = tx.f("weighGrams", "g" to g)
    fun ofGrams(g: Int) = tx.f("ofGrams", "g" to g)
    val tapNextMachine = tx["tapNextMachine"]; val tapNextDone = tx["tapNextDone"]
    val stepDone = tx["stepDone"]
    /** Adding time to, or taking it off, a recipe's machine step. */
    val stepTimeMax = tx["stepTimeMax"]; fun stepTimeMin(sec: Int) = tx.f("stepTimeMin", "sec" to sec)
    /** Middle of the time stepper: how much a press changes, or (once changed) going back to the recipe's time. */
    fun stepTimeHint(delta: String) = tx.f("stepTimeHint", "delta" to delta); fun stepTimeReset(clock: String) = tx.f("stepTimeReset", "clock" to clock)
    val moreTime = tx["moreTime"]; val lessTime = tx["lessTime"]
    /** A change of time: "+30 s", "−2 min", "+6:30". */
    fun timeDelta(sec: Int): String = (if (sec < 0) "−" else "+") + kotlin.math.abs(sec).let {
        when { it < 60 -> "$it s"; it % 60 == 0 -> "${it / 60} min"; else -> "%d:%02d".format(it / 60, it % 60) }
    }
    val yourTurn = tx["yourTurn"]
    fun modeName(m: Mode, heat: Int, speed: Int, ramp: Boolean) = when (m) {
        Mode.RUN -> tx["modeName." + when { ramp -> "ramp"; heat > 0 -> "cook"; speed >= 6 -> "blend"; speed >= 4 -> "chop"; else -> "stir" }]
        else -> tx["modeName." + m.name]
    }
    fun modeUnit(m: Mode) = when (m) { Mode.TURBO, Mode.KNEAD, Mode.STEAM -> tx["modeUnit." + m.name]; else -> "" }
    fun notEnabled(mode: String) = tx.f("notEnabled", "mode" to mode)
    fun notEnabledHint(mode: String) = tx.f("notEnabledHint", "mode" to mode)
    fun stepSentence(s: Step.Machine): String {
        val time = longTime(s.segments.sumOf { it.seconds }); val s0 = s.segments.first()
        val reverse = if (s0.reverse) tx["stepSentence.reverse"] else ""
        return when (s.mode) {
            Mode.TURBO, Mode.KNEAD, Mode.STEAM -> tx.f("stepSentence." + s.mode.name, "time" to time)
            Mode.ROAST -> tx.f("stepSentence.ROAST", "time" to time, "temp" to (if (s0.tempC > 0) s0.tempC else 130))
            Mode.RUN -> when {
                s.segments.size > 1 -> tx.f("stepSentence.ramp", "from" to s0.speed, "to" to s.segments.last().speed, "time" to time)
                s0.tempC > 0 -> tx.f("stepSentence.cook", "temp" to s0.tempC, "time" to time, "reversePart" to reverse,
                    "speedPart" to (if (s0.speed > 0) tx.f("stepSentence.cookSpeed", "speed" to s0.speed) else ""))
                s0.speed >= 6 -> tx.f("stepSentence.blend", "time" to time, "speed" to s0.speed)
                s0.speed >= 4 -> tx.f("stepSentence.chop", "time" to time, "speed" to s0.speed)
                else -> tx.f("stepSentence.stir", "time" to time, "speed" to s0.speed, "reversePart" to reverse)
            }
        }
    }
    private fun longTime(sec: Int) = when {
        sec < 60 -> tx.f("longTime.seconds", "n" to sec); sec == 60 -> tx["longTime.oneMinute"]
        sec % 60 == 0 -> tx.f("longTime.minutes", "n" to sec / 60); else -> tx.f("longTime.minutesSeconds", "min" to sec / 60, "s" to sec % 60)
    }
    fun stepShort(s: Step.Machine): String {
        val time = duration(s.segments.sumOf { it.seconds }); val s0 = s.segments.first()
        return when (s.mode) {
            Mode.RUN -> if (s.segments.size > 1) tx.f("stepShort.ramp", "from" to s0.speed, "to" to s.segments.last().speed, "time" to time)
                else tx.f("stepShort.run", "time" to time, "speed" to s0.speed) + (if (s0.tempC > 0) " · ${s0.tempC} °C" else "") +
                    (if (s0.reverse) " · " + tx["stepShort.reverse"] else "")
            Mode.TURBO, Mode.KNEAD, Mode.STEAM -> tx.f("stepShort." + s.mode.name, "time" to time)
            Mode.ROAST -> tx.f("stepShort.ROAST", "time" to time, "temp" to (if (s0.tempC > 0) s0.tempC else 130))
        }
    }
    val revShort = tx["revShort"]

    // settings
    val settingsTitle = tx["settingsTitle"]; val settingsSubtitle = tx["settingsSubtitle"]
    val recipeServer = tx["recipeServer"]; val recipeServerHelp = tx["recipeServerHelp"]; val address = tx["address"]; val saveSync = tx["saveSync"]
    fun recipesAvailable(n: Int) = tx.f("recipesAvailable", "n" to n)
    val link = tx["link"]; val powerBoard = tx["powerBoard"]; val serialLoop = tx["serialLoop"]; val app = tx["app"]
    fun firmware(v: String) = tx.f("firmware", "v" to v)
    val saved = tx["saved"]; val notSet = tx["notSet"]
    val homeAssistant = tx["homeAssistant"]; val broker = tx["broker"]; val port = tx["port"]; val user = tx["user"]; val password = tx["password"]
    val passwordHint = tx["passwordHint"]; val save = tx["save"]; val haSaved = tx["haSaved"]; val haHelp = tx["haHelp"]
    val on = tx["on"]; val notConnected = tx["notConnected"]; val connectedWord = tx["connectedWord"]; val connecting = tx["connecting"]
    val safetyTitle = tx["safetyTitle"]; val safetyLines = tx.list("safetyLines"); val fontCredit = tx["fontCredit"]
    val language = tx["language"]; val about = tx["about"]
    val location = tx["location"]; val locationHint = tx["locationHint"]; val haArea = tx["haArea"]; val haAreaHint = tx["haAreaHint"]
    val appearance = tx["appearance"]; val themeAuto = tx["themeAuto"]; val themeDay = tx["themeDay"]; val themeNight = tx["themeNight"]
    fun themeHelp(auto: Boolean, day: Boolean, sunrise: String, sunset: String) =
        tx.f(if (auto) "themeHelp.auto" else "themeHelp.fixed", "sunrise" to sunrise, "sunset" to sunset, "now" to tx[if (day) "themeHelp.day" else "themeHelp.night"])
    fun loopStats(avg: Long, max: Long, late: Int) = tx.f("loopStats", "avg" to avg, "max" to max, "late" to late)
    val ntfyTitle = tx["ntfyTitle"]; val ntfyHelp = tx["ntfyHelp"]; val ntfyServer = tx["ntfyServer"]; val ntfyTopic = tx["ntfyTopic"]
    val ntfyTopicHint = tx["ntfyTopicHint"]; val ntfyToken = tx["ntfyToken"]; val ntfyTokenHint = tx["ntfyTokenHint"]; val ntfyTest = tx["ntfyTest"]
    val ntfySaved = tx["ntfySaved"]; val ntfySending = tx["ntfySending"]; val ntfySent = tx["ntfySent"]; fun ntfyFailed(why: String) = tx.f("ntfyFailed", "why" to why)
    val alertTestTitle = tx["alertTestTitle"]; val alertTestText = tx["alertTestText"]; val alertFinished = tx["alertFinished"]
    fun alertFinishedText(recipe: String) = tx.f("alertFinishedText", "recipe" to recipe); fun alertNeedsYou(recipe: String) = tx.f("alertNeedsYou", "recipe" to recipe)
    val updateSetting = tx["updateSetting"]; val updateHelp = tx["updateHelp"]; val updates = tx["updates"]
    val updateUpToDate = tx["updateUpToDate"]; val updateUnknown = tx["updateUnknown"]; fun updateAvailable(v: String) = tx.f("updateAvailable", "v" to v)
    fun updateAvailableHelp(tag: String, url: String) = tx.f("updateAvailableHelp", "tag" to tag, "url" to url)

    // service / machine messages
    val notificationTitle = tx["notificationTitle"]; val notificationText = tx["notificationText"]
    val recipeRunning = tx["recipeRunning"]; val stopMachineFirst = tx["stopMachineFirst"]
    fun reject(r: StartResult.Rejected) = when (r.code) {
        RejectCode.MODE_DISABLED -> notEnabled(runMode(r.value))
        RejectCode.OTHER -> r.reason
        else -> tx.f("reject." + r.code.name, "value" to r.value)
    }
    fun stopReason(r: StopReason?) = when (r) { null -> stopped; StopReason.COMPLETED -> stepDone; else -> tx["stopReason." + r.name] }
    fun boardError(e: BoardError?) = tx["boardError." + (e?.name ?: "none")]
    val modeTurbo = tx["modeTurbo"]; val modeKnead = tx["modeKnead"]; val modeRoast = tx["modeRoast"]; val modeSteam = tx["modeSteam"]

    /** Runner event as a sentence for the Cook screen. */
    fun event(e: RecipeRunner.Event?): String? = when (e) {
        null -> null
        RecipeRunner.Event.Finished -> finishedEnjoy
        RecipeRunner.Event.StepDone -> "✓ $stepDone"
        RecipeRunner.Event.Paused -> paused
        is RecipeRunner.Event.Stopped -> stopReason(e.reason)
        is RecipeRunner.Event.CannotStart -> reject(e.rejected)
        is RecipeRunner.Event.WrongAmount -> wrongAmount(e.grams, e.min, e.max)
    }

    private fun runMode(ordinal: Int) = when (mcc.machine.RunMode.values().getOrNull(ordinal)) {
        mcc.machine.RunMode.TURBO -> modeTurbo; mcc.machine.RunMode.KNEAD -> modeKnead
        mcc.machine.RunMode.ROAST -> modeRoast; mcc.machine.RunMode.STEAM -> modeSteam
        else -> "?"
    }
}
