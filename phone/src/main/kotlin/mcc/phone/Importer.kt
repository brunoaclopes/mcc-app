package mcc.phone

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mcc.app.AiClient
import mcc.app.RecipePublisher
import mcc.link.Command
import mcc.recipe.Recipe

/**
 * Recipe import on the phone: a web page, a video (transcribed by the upload service) or pasted text becomes a machine recipe through the AI proxy, in the
 * phone's recipe language and translated to Portuguese and English (one mcc-recipe/2 recipe), then goes to the recipe repository through the NAS upload
 * service (or stays on this phone). Same code and machine checks as the import on the machine ([AiClient]).
 * Runs in the app scope, so closing the sheet doesn't stop it.
 */
object Importer {
    enum class Stage { READING, TRANSLATING, PUBLISHING, WAITING, REVISING, VIDEO }

    sealed class State {
        object Idle : State()
        data class Working(val stage: Stage, val since: Long) : State()
        /**
         * [imp] is the recipe in the phone's recipe language (with what the AI was given, for feedback); [others] its
         * translations ([AiClient.importLanguages]); [complete] whether every one of them could be made.
         * [error]: why the last publish or revision failed, shown in the sheet (a snackbar would be hidden behind it).
         */
        data class Ready(val imp: AiClient.Import, val others: List<Recipe>, val complete: Boolean, val revisions: Int = 0, val error: String? = null,
                         /** Idempotency key for the upload: kept by copy(), so retrying this recipe never adds it twice. */
                         val uploadKey: String = java.util.UUID.randomUUID().toString(),
                         /** For an improved recipe ([tweak]): the id of the recipe it improves. */
                         val tweakOf: String? = null) : State() {
            val main get() = imp.recipe
            val changes get() = imp.changes
            /** Every language, the recipe language first. */
            val all get() = listOf(main) + others
        }
        data class Failed(val message: String) : State()
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state
    /** Whether the import sheet is showing. */
    val sheet = MutableStateFlow(false)
    /** Link shared from another app, to fill in. */
    val prefill = MutableStateFlow<String?>(null)
    /** One-off message for the snackbar, and a recipe id to open; the UI clears them. */
    val message = MutableStateFlow<String?>(null)
    val openId = MutableStateFlow<String?>(null)

    private val app get() = PhoneApp.app
    private fun ai() = app.prefs.let { AiClient(it.aiUrl, it.aiModel, it.aiKey) }
    val aiConfigured get() = ai().configured
    val canPublish get() = app.prefs.publishUrl.isNotBlank()
    private fun publisher() = app.prefs.let { RecipePublisher(it.publishUrl, it.publishToken) }

    fun open(link: String? = null) {
        if (link != null) prefill.value = link
        if (_state.value is State.Failed) _state.value = State.Idle
        sheet.value = true
    }

    /** A recipe picked from the user's Mealie or Tandoor: fetched, then imported like a pasted page (same AI import and machine limits). */
    fun startFromManager(ref: String) {
        if (_state.value is State.Working) return
        _state.value = State.Working(Stage.READING, System.currentTimeMillis())
        app.scope.launch {
            val m = withContext(Dispatchers.IO) { runCatching { ManagerClient.fetch(ref) } }
            m.onSuccess { start(it.asSchemaOrg(), it.url, force = true) }
            m.onFailure { _state.value = State.Failed(it.message ?: it.javaClass.simpleName) }
        }
    }

    fun start(input: String, from: String? = null, force: Boolean = false) {
        if ((_state.value is State.Working && !force) || input.isBlank()) return
        val lang = mcc.app.i18n.L.strings(app.prefs.languageCode()).recipeLanguage
        _state.value = State.Working(Stage.READING, System.currentTimeMillis())
        app.scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val c = ai()
                    val link = input.trim()
                    val sourceLink = from
                    val video = if (canPublish && c.isVideo(link)) {
                        _state.value = State.Working(Stage.VIDEO, System.currentTimeMillis())
                        transcript(link).also { _state.value = State.Working(Stage.READING, System.currentTimeMillis()) }
                    } else null
                    val imp = c.importRecipe(link, lang, video, sourceLink)
                    _state.value = State.Working(Stage.TRANSLATING, System.currentTimeMillis())
                    withTranslations(c, imp)
                }
            }
            _state.value = res.getOrElse { State.Failed(it.message ?: it.javaClass.simpleName) }
            if (!sheet.value) message.value = when (val s = _state.value) {
                is State.Ready -> P.s.importReady(s.main.title); is State.Failed -> mcc.app.i18n.L.s.aiFailed(s.message); else -> null
            }
        }
    }

    /**
     * The video's text from the upload service. What it says for the user (not a video, too long, wrong token) ends the
     * import with that message; if the service can't be reached, null, and the recipe comes from the video's page.
     */
    private fun transcript(link: String): AiClient.Video? = try {
        publisher().transcript(link)
    } catch (e: RecipePublisher.VideoProblem) {
        throw IllegalStateException(if (e.badToken) P.s.uploadTokenWrong else e.message)
    } catch (_: java.io.IOException) { null }

    // the repository needs both languages; one retry, as translations sometimes come back short
    private fun translate(c: AiClient, r: Recipe, to: String) = runCatching { c.translate(r, to) }.recoverCatching { c.translate(r, to) }.getOrNull()

    /**
     * The recipe with its translations: to Portuguese and English ([AiClient.importLanguages]) and to every language
     * [also] has (an improved recipe keeps the languages of the one it improves).
     */
    private fun withTranslations(c: AiClient, imp: AiClient.Import, also: List<String> = emptyList(), revisions: Int = 0, tweakOf: String? = null): State.Ready {
        val lang = imp.recipe.language ?: "en"
        val wanted = (AiClient.importLanguages(lang) + also).distinct().drop(1)
        val others = wanted.mapNotNull { translate(c, imp.recipe, it) }
        return State.Ready(imp, others, complete = others.size == wanted.size, revisions = revisions, tweakOf = tweakOf)
    }

    /** The user's corrections after reviewing the recipe: the AI rewrites it with the feedback, then it is translated again. */
    fun revise(feedback: String) {
        val ready = _state.value as? State.Ready ?: return
        if (feedback.isBlank()) return
        _state.value = State.Working(Stage.REVISING, System.currentTimeMillis())
        app.scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val c = ai()
                    val imp = c.revise(ready.imp, feedback.trim())
                    _state.value = State.Working(Stage.TRANSLATING, System.currentTimeMillis())
                    withTranslations(c, imp, ready.others.mapNotNull { it.language }, ready.revisions + 1, ready.tweakOf)
                }
            }
            _state.value = res.getOrElse { e ->
                val why = mcc.app.i18n.L.s.aiFailed(e.message ?: e.javaClass.simpleName)
                if (!sheet.value) message.value = why
                ready.copy(error = why)   // keep the recipe as it was
            }
            if (!sheet.value && res.isSuccess) message.value = P.s.importReady(ready.main.title)
        }
    }

    /**
     * Improves a recipe the user already has ([AiClient.tweak]): the result shows in the sheet like an import, to review,
     * ask for more changes, send to the repository or keep on this phone. An improved copy is shown instead of the
     * original (on this phone when kept here; everywhere once in the repository); one of my recipes is improved in place.
     */
    fun tweak(r: Recipe, request: String, mine: Boolean) {
        if (_state.value is State.Working || request.isBlank()) return
        _state.value = State.Working(Stage.REVISING, System.currentTimeMillis())
        sheet.value = true
        app.scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val c = ai()
                    val imp = c.tweak(r, request.trim(), keepId = mine)
                    _state.value = State.Working(Stage.TRANSLATING, System.currentTimeMillis())
                    withTranslations(c, imp, r.availableLanguages, tweakOf = r.id)
                }
            }
            _state.value = res.getOrElse { State.Failed(it.message ?: it.javaClass.simpleName) }
            if (!sheet.value) message.value = when (val s = _state.value) {
                is State.Ready -> P.s.importReady(s.main.title); is State.Failed -> mcc.app.i18n.L.s.aiFailed(s.message); else -> null
            }
        }
    }

    /** Sends the recipe (every language, one mcc-recipe/2 file) to the repository, asks the machine to re-read the index and waits until the server lists it. */
    fun publish() {
        val ready = _state.value as? State.Ready ?: return
        if (!ready.complete) return
        val pub = publisher()
        _state.value = State.Working(Stage.PUBLISHING, System.currentTimeMillis())
        app.scope.launch {
            val pt = ready.all.firstOrNull { it.language == "pt" } ?: ready.main
            val sent = withContext(Dispatchers.IO) { runCatching { pub.publish(RecipePublisher.keyFor(pt.title), ready.all, ready.uploadKey) } }
            val key = sent.getOrElse { e ->
                val why = P.s.publishFailed(e.message ?: e.javaClass.simpleName)
                _state.value = ready.copy(error = why)
                if (!sheet.value) message.value = why
                return@launch
            }
            _state.value = State.Working(Stage.WAITING, System.currentTimeMillis())
            val id = key
            LinkClient.send(Command.Refresh)
            // the NAS rebuilds and redeploys the server: usually under a minute or two
            var live = false
            for (i in 0 until 30) {
                live = withContext(Dispatchers.IO) { runCatching { app.store.loadIndex(true).first?.recipes?.any { it.id == id } == true }.getOrDefault(false) }
                if (live) break
                delay(10_000)
            }
            ready.tweakOf?.let { if (app.prefs.favourites.has(it)) Recipes.addFavourite(id) }
            Recipes.refresh(force = false)
            if (live) LinkClient.send(Command.Refresh)
            _state.value = State.Idle
            sheet.value = false
            message.value = if (live) P.s.published(ready.main.title) else P.s.publishedPending(ready.main.title)
            if (live) openId.value = id
        }
    }

    /** Keeps the recipe only on this phone ("My recipes"), as the machine does with its own imports. */
    fun keepOnPhone() {
        val ready = _state.value as? State.Ready ?: return
        app.scope.launch {
            val saved = withContext(Dispatchers.IO) { app.store.saveMine(ready.all) }
            ready.tweakOf?.let { if (app.prefs.favourites.has(it)) Recipes.addFavourite(saved.id) }
            Recipes.refresh(force = false)
            _state.value = State.Idle
            sheet.value = false
            message.value = P.s.savedOnPhone(saved.title)
            openId.value = saved.id
        }
    }

    /** The recipe just discarded, for the snackbar's Undo; the UI clears it. */
    val discarded = MutableStateFlow<State.Ready?>(null)

    /** Drops the reviewed recipe and closes the sheet; [undoDiscard] brings it back (minutes of AI work, one tap). */
    fun discard() {
        val s = _state.value
        if (s is State.Working) return
        _state.value = State.Idle
        if (s is State.Ready) { sheet.value = false; discarded.value = s }
    }

    fun undoDiscard(r: State.Ready) {
        if (_state.value !is State.Idle) return
        _state.value = r
        sheet.value = true
    }
}
