package mcc.phone

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mcc.recipe.Recipe
import mcc.recipe.RecipeIndex
import mcc.app.ui.visible

/** The recipe index from the repository (shared [mcc.app.RecipeStore]: same files and cache rules as the machine). */
object Recipes {
    data class State(val index: List<RecipeIndex.Entry> = emptyList(), val loading: Boolean = false, val warning: String? = null)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private val opened = HashMap<String, Recipe>()
    /** A recipe file may hold several languages: what was opened is kept per recipe language. */
    private fun openedKey(e: RecipeIndex.Entry) = e.id + "|" + mcc.app.i18n.L.s.recipeLanguage
    /** How many people each recipe was last set to on this phone (while the app runs); cook along uses it too. */
    val people = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /** Favourite recipe keys, most recently added first (kept in the phone's preferences). */
    private val _favourites = MutableStateFlow(PhoneApp.app.prefs.favourites.keys)
    val favourites: StateFlow<List<String>> = _favourites

    /** Adds or removes a favourite; returns whether it is one now. */
    fun toggleFavourite(id: String): Boolean = PhoneApp.app.prefs.favourites.toggle(id).also { _favourites.value = PhoneApp.app.prefs.favourites.keys }
    fun addFavourite(id: String) { PhoneApp.app.prefs.favourites.add(id); _favourites.value = PhoneApp.app.prefs.favourites.keys }

    /** When the index was last asked from the server (elapsedRealtime). */
    @Volatile private var fetchedAt = 0L

    /**
     * Reads the index; [force] asks the server. Stale-while-revalidate: the copy on the phone shows at once (when the
     * list is still empty), and the server's answer replaces it when it comes.
     */
    fun refresh(force: Boolean = false) {
        val app = PhoneApp.app
        if (_state.value.loading) return
        _state.value = _state.value.copy(loading = true)
        if (force) fetchedAt = android.os.SystemClock.elapsedRealtime()
        app.scope.launch {
            if (force && _state.value.index.isEmpty()) {
                val (cached, _) = withContext(Dispatchers.IO) { app.store.loadIndex(false) }
                visible(cached).takeIf { it.isNotEmpty() }?.let { _state.value = State(it, loading = true) }
            }
            val (idx, warn) = withContext(Dispatchers.IO) { app.store.loadIndex(force) }
            _state.value = State(visible(idx), false, warn ?: if (app.prefs.repoUrl.isBlank() && !app.prefs.onlineRecipes && !app.prefs.moulinexRecipes) P.s.noRepo else null)
            indexIngredients()
        }
    }

    /** Recipe id -> the words of its ingredients ([mcc.app.ui.RecipeSearch.words]), so the search finds "chicken, rice". */
    private val _ingredients = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val ingredients: StateFlow<Map<String, List<String>>> = _ingredients
    @Volatile private var indexing = false

    /** Reads every recipe once in the background, as the machine does (online ones only once opened: never the whole catalogue). */
    private fun indexIngredients() {
        if (indexing) return
        indexing = true
        val entries = _state.value.index.visible(mcc.app.i18n.L.s.recipeLanguage)
        PhoneApp.app.scope.launch(Dispatchers.IO) {
            val found = HashMap(_ingredients.value)
            var fresh = 0
            for (e in entries) {
                if (e.id in found) continue
                val r = runCatching { PhoneApp.app.store.loadRecipe(e, download = false) }.getOrNull() ?: continue
                found[e.id] = mcc.app.ui.RecipeSearch.words(r.ingredients.flatMap { g -> g.items.map { it.text } }.joinToString(" | "))
                // publish now and then, so a search typed meanwhile improves as the recipes are read
                if (++fresh % 100 == 0) _ingredients.value = HashMap(found)
            }
            _ingredients.value = found
            indexing = false
        }
    }

    /** Asks the server again when the list is older than 15 minutes: at start and whenever the app comes back. */
    fun revalidate() {
        if (android.os.SystemClock.elapsedRealtime() - fetchedAt > 15 * 60_000L || fetchedAt == 0L) refresh(force = true)
    }

    // the machine's cleaning program makes no sense to browse on the phone
    private fun visible(idx: RecipeIndex?) = idx?.recipes.orEmpty().filterNot { it.id.startsWith("program-clean") }

    suspend fun load(e: RecipeIndex.Entry): Result<Recipe> = opened[openedKey(e)]?.let { Result.success(it) } ?: withContext(Dispatchers.IO) {
        runCatching { PhoneApp.app.store.loadRecipe(e) }.onSuccess { opened[openedKey(e)] = it }
    }

    /**
     * Translates [r] (opened from [e]) to the recipe language with the AI: only its words, checked against the original
     * ([mcc.app.AiClient.translate]). Kept on this phone, and stored in the recipe's file on the recipe server when the
     * upload service is set up and the recipe comes from the repository as a mcc-recipe/2 file, so every device gets
     * it. Success holds a message when the server did not take it (the translation is then only on this phone).
     */
    suspend fun translate(e: RecipeIndex.Entry, r: Recipe): Result<String?> = withContext(Dispatchers.IO) {
        runCatching {
            val app = PhoneApp.app
            val lang = mcc.app.i18n.L.s.recipeLanguage
            val t = mcc.app.AiClient(app.prefs.aiUrl, app.prefs.aiModel, app.prefs.aiKey).translate(r, lang)
            opened[openedKey(e)] = app.store.saveTranslation(e, r, t)
            val shareable = e.file.startsWith("recipes/") && e.languages.isNotEmpty()
            val shared = if (app.prefs.publishUrl.isBlank() || !shareable) null
                else runCatching { mcc.app.RecipePublisher(app.prefs.publishUrl, app.prefs.publishToken).publishTranslation(mcc.app.recipeKey(e.id), t) }
            refresh(force = false)
            shared?.exceptionOrNull()?.let { mcc.app.i18n.L.s.translationNotShared(it.message ?: it.javaClass.simpleName) }
        }
    }

    suspend fun byId(id: String): Recipe? = find(id)?.let { load(it).getOrNull() }

    /** The entry for [id], or for the same recipe under another id (older versions: one id per language, "-pt" / "-en"). */
    fun find(id: String): RecipeIndex.Entry? = _state.value.index.let { l -> l.firstOrNull { it.id == id } ?: l.firstOrNull { mcc.app.recipeKey(it.id) == mcc.app.recipeKey(id) } }

    /**
     * A recipe that may be open on the machine: from this phone's list, or else the machine's own copy (the soup, worked
     * out on the machine from the weighed vegetables, and recipes saved only there are not in the list).
     */
    suspend fun forMachine(id: String, machine: Recipe?): Recipe? = byId(id) ?: machine?.takeIf { it.id == id }
}
