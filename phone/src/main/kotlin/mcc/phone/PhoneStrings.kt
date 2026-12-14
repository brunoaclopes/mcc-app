package mcc.phone

import mcc.app.i18n.L
import mcc.app.i18n.Texts

/**
 * Phone-only texts: the `phone.` keys of the language files in common/src/main/assets/i18n. Everything the machine
 * also says (step sentences, board errors, stop reasons, units) comes from the shared [mcc.app.i18n.Strings], so both
 * apps word things the same way.
 */
class PhoneStrings(private val tx: Texts) {
    val tabMachine = tx["phone.tabMachine"]; val tabRecipes = tx["phone.tabRecipes"]; val tabList = tx["phone.tabList"]; val tabSettings = tx["phone.tabSettings"]
    val connecting = tx["phone.connecting"]; val notConfigured = tx["phone.notConfigured"]; val machineOffline = tx["phone.machineOffline"]
    fun brokerError(m: String) = tx.f("phone.brokerError", "m" to m)
    val idle = tx["phone.idle"]; val runningWord = tx["phone.runningWord"]; val pausedWord = tx["phone.pausedWord"]; val finished = tx["phone.finished"]
    val errorWord = tx["phone.errorWord"]; val disconnected = tx["phone.disconnected"]
    val manualRun = tx["phone.manualRun"]; fun readyAt(t: String) = tx.f("phone.readyAt", "t" to t); val idleDetail = tx["phone.idleDetail"]
    val remoteReady = tx["phone.remoteReady"]; fun remoteUntil(t: String) = tx.f("phone.remoteUntil", "t" to t); val holdToStart = tx["phone.holdToStart"]
    val openOnMachine = tx["phone.openOnMachine"]; val openedOnMachine = tx["phone.openedOnMachine"]; val notOpened = tx["phone.notOpened"]
    val cookingNow = tx["phone.cookingNow"]; val addToList = tx["phone.addToList"]; fun addedToList(n: Int) = tx.plural("phone.addedToList", n)
    val listTitle = tx["phone.listTitle"]; val listEmpty = tx["phone.listEmpty"]; val clearChecked = tx["phone.clearChecked"]; val share = tx["phone.share"]
    val connection = tx["phone.connection"]; val tls = tx["phone.tls"]; val saveConnect = tx["phone.saveConnect"]; val repoHint = tx["phone.repoHint"]
    val notifications = tx["phone.notifications"]; val notifNeedsYou = tx["phone.notifNeedsYou"]; val notifFinished = tx["phone.notifFinished"]
    val notifWeighed = tx["phone.notifWeighed"]; val notifProblems = tx["phone.notifProblems"]; val notifLive = tx["phone.notifLive"]; val notifLiveHelp = tx["phone.notifLiveHelp"]
    val idleNotifHelp = tx["phone.idleNotifHelp"]; val idleNotifButton = tx["phone.idleNotifButton"]
    val background = tx["phone.background"]; val backgroundHelp = tx["phone.backgroundHelp"]; val battery = tx["phone.battery"]; val batteryDone = tx["phone.batteryDone"]
    val huaweiHelp = tx["phone.huaweiHelp"]; val safetyNote = tx["phone.safetyNote"]; val about = tx["phone.about"]
    val evFinished = tx["phone.evFinished"]; fun evFinishedText(r: String?) = if (r != null) tx.f("phone.evFinishedText", "recipe" to r) else tx["phone.evFinishedText.noName"]; val evNeedsYou = tx["phone.evNeedsYou"]
    val evWeighed = tx["phone.evWeighed"]; fun evWeighedText(g: Int?) = if (g != null) tx.f("phone.evWeighedText", "g" to g) else tx["phone.evWeighedText.noWeight"]; val evRunDone = tx["phone.evRunDone"]; val pauseExpired = tx["phone.pauseExpired"]; val evRunDoneText = tx["phone.evRunDoneText"]
    val evStopped = tx["phone.evStopped"]; val evError = tx["phone.evError"]
    val channelLive = tx["phone.channelLive"]; val channelAlerts = tx["phone.channelAlerts"]; val channelLink = tx["phone.channelLink"]
    val retry = tx["phone.retry"]; val noRepo = tx["phone.noRepo"]; val steps = tx["phone.steps"]; fun servings(s: String) = if (s.all { it.isDigit() }) tx.f("phone.servings", "n" to s) else s; val servingsOnMachine = tx["phone.servingsOnMachine"]
    val machineIsOn = tx["phone.machineIsOn"]; val stopSent = tx["phone.stopSent"]; val pauseSent = tx["phone.pauseSent"]; val tareSent = tx["phone.tareSent"]
    val testConnection = tx["phone.testConnection"]; val connectedOk = tx["phone.connectedOk"]; val stepNow = tx["phone.stepNow"]
    val machineHere = tx["phone.machineHere"]; val noRecipeLoaded = tx["phone.noRecipeLoaded"]; val saved = tx["phone.saved"]
    val language = tx["phone.language"]; val systemDefault = tx["phone.systemDefault"]
    val greetMorning = tx["phone.greetMorning"]; val greetAfternoon = tx["phone.greetAfternoon"]; val greetEvening = tx["phone.greetEvening"]
    val readyByNoNotif = tx["phone.readyByNoNotif"]
    val cookMode = tx["phone.cookMode"]; val cookModeHelp = tx["phone.cookModeHelp"]; fun bought(n: Int, total: Int) = tx.f("phone.bought", "n" to n, "total" to total); val featured = tx["phone.featured"]
    val look = tx["phone.look"]; val wallpaperColors = tx["phone.wallpaperColors"]; val wallpaperColorsHelp = tx["phone.wallpaperColorsHelp"]
    val keepRecipe = tx["phone.keepRecipe"]; val cancelRecipe = tx["phone.cancelRecipe"]; val cancelRecipeTitle = tx["phone.cancelRecipeTitle"]; val cancelRecipeText = tx["phone.cancelRecipeText"]
    val stopConfirm = tx["phone.stopConfirm"]; val stopConfirmText = tx["phone.stopConfirmText"]; val cancel = tx["phone.cancel"]
    val nothingCooking = tx["phone.nothingCooking"]; val whatsCooking = tx["phone.whatsCooking"]; val temperature = tx["phone.temperature"]; val scale = tx["phone.scale"]
    val next = tx["phone.next"]; val previous = tx["phone.previous"]; fun removed(t: String) = tx.f("phone.removed", "t" to t); val undo = tx["phone.undo"]
    fun clearedN(n: Int) = tx.plural("phone.clearedN", n); fun discarded(t: String) = tx.f("phone.discarded", "t" to t)
    val goToMachineStep = tx["phone.goToMachineStep"]
    val importTitle = tx["phone.importTitle"]; val importHelp = tx["phone.importHelp"]; val importGo = tx["phone.importGo"]; fun importStage(n: Int, sec: Int) = tx["phone.importStage.$n"] + " $sec s"
    fun importReady(t: String) = tx.f("phone.importReady", "t" to t); fun importSummary(ingredients: Int, steps: Int, machine: Int) = tx.f("phone.importSummary", "ingredients" to ingredients, "steps" to steps, "machine" to machine)
    val publish = tx["phone.publish"]; val keepOnPhone = tx["phone.keepOnPhone"]; val discard = tx["phone.discard"]; val publishHelp = tx["phone.publishHelp"]; val publishOff = tx["phone.publishOff"]
    fun publishFailed(m: String) = tx.f("phone.publishFailed", "m" to m); fun published(t: String) = tx.f("phone.published", "t" to t); fun publishedPending(t: String) = tx.f("phone.publishedPending", "t" to t)
    fun savedOnPhone(t: String) = tx.f("phone.savedOnPhone", "t" to t); val noSecondLanguage = tx["phone.noSecondLanguage"]; val importNotSet = tx["phone.importNotSet"]; val openSettings = tx["phone.openSettings"]
    val managerTitle = tx["phone.managerTitle"]; val managerHelp = tx["phone.managerHelp"]; val managerOff = tx["phone.managerOff"]; val managerAddress = tx["phone.managerAddress"]; val managerToken = tx["phone.managerToken"]; val managerNoResults = tx["phone.managerNoResults"]; val managerBack = tx["phone.managerBack"]
    fun managerFrom(n: String) = tx.f("phone.managerFrom", "name" to n); fun managerSearch(n: String) = tx.f("phone.managerSearch", "name" to n); fun managerFailed(m: String) = tx.f("phone.managerFailed", "message" to m)
    val importSettings = tx["phone.importSettings"]; val importSettingsHelp = tx["phone.importSettingsHelp"]; val publishAddress = tx["phone.publishAddress"]; val publishToken = tx["phone.publishToken"]
    val testAi = tx["phone.testAi"]
    val feedbackLabel = tx["phone.feedbackLabel"]; val feedbackHint = tx["phone.feedbackHint"]; val feedbackSend = tx["phone.feedbackSend"]; fun revised(n: Int) = tx.plural("phone.revised", n)
    val videoWait = tx["phone.videoWait"]; val videoDescriptionOnly = tx["phone.videoDescriptionOnly"]; val videoPartial = tx["phone.videoPartial"]; val uploadTokenWrong = tx["phone.uploadTokenWrong"]
    val adjustedTitle = tx["phone.adjustedTitle"]
    fun aisle(a: mcc.recipe.Groceries.Aisle) = tx["phone.aisle.${a.name}"]
    val segList = tx["phone.segList"]; val segMenu = tx["phone.segMenu"]; val menuTitle = tx["phone.menuTitle"]; val menuEmpty = tx["phone.menuEmpty"]
    val menuDayEmpty = tx["phone.menuDayEmpty"]; val addToMenu = tx["phone.addToMenu"]; val addToMenuTitle = tx["phone.addToMenuTitle"]
    fun addedToMenu(day: String) = tx.f("phone.addedToMenu", "day" to day); val weekToList = tx["phone.weekToList"]
    val today = tx["phone.today"]; val tomorrow = tx["phone.tomorrow"]
}

/** Active phone language; [set] also switches the shared texts ([L]). */
object P {
    @Volatile private var current: PhoneStrings? = null
    val s: PhoneStrings get() = current ?: PhoneStrings(L.texts(L.s.code)).also { current = it }
    fun set(code: String) {
        current = PhoneStrings(L.texts(L.set(code).code))
    }
}
