package mcc.app

import android.content.Context
import mcc.recipe.MultiRecipe
import mcc.recipe.Programs
import mcc.recipe.Recipe
import mcc.recipe.RecipeIndex
import mcc.recipe.online.McOnline
import mcc.recipe.online.Moulinex
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** A recipe id without its language ending: both languages of a recipe share it (history, favourites, AI improvements). */
fun recipeKey(id: String) = id.replace(Regex("-(pt|en)$"), "")

/**
 * Recipes come from the HTTP repository at [repoUrl] (static files: index.json + recipes/<id>.json).
 * Every downloaded file is cached in the app's external files dir, which is also where recipes can be
 * pushed by hand (adb push … /sdcard/Android/data/mcc.app/files/recipes-repo/). Works offline from the cache.
 *
 * With [online] on, the official recipes of the Monsieur Cuisine website are listed too ([McOnline]): the list is
 * refreshed at most every [ONLINE_MAX_AGE_MS], and a recipe is downloaded and converted only when it is opened,
 * then kept in the cache. Online copies of recipes the repository already has (same stock recipe number) are hidden.
 * With [members] on as well, the recipes members published on the website are listed too (tagged "Community").
 * With [moulinex] on, the Moulinex Companion recipes of moulinex.pt are listed the same way ([Moulinex]):
 * the list is refreshed at most weekly, and a recipe is converted for this machine when it is opened.
 */
class RecipeStore(
    private val context: Context,
    private val online: () -> Boolean = { false },
    private val members: () -> Boolean = { false },
    private val moulinex: () -> Boolean = { false },
    private val repoUrl: () -> String,
) {
    val localDir: File = File(context.getExternalFilesDir(null) ?: context.filesDir, "recipes-repo")

    /** Downloads index.json from the repository (if configured) and returns the index (cached copy on failure). */
    fun loadIndex(refresh: Boolean): Pair<RecipeIndex?, String?> {
        val base = repoUrl()
        var warning: String? = null
        if (refresh && base.isNotBlank()) {
            try {
                val bytes = fetch(join(base, "index.json"))
                RecipeIndex.parse(bytes.toString(Charsets.UTF_8)) // validate before replacing the cache
                File(localDir, "index.json").also { it.parentFile?.mkdirs() }.writeBytes(bytes)
            } catch (e: Exception) {
                warning = mcc.app.i18n.L.s.serverUnreachable
            }
        } else if (base.isBlank()) {
            warning = mcc.app.i18n.L.s.offlineCopy
        }
        val f = File(localDir, "index.json")
        var server: RecipeIndex? = null
        if (f.exists()) {
            try { server = RecipeIndex.parse(f.readText()) } catch (e: Exception) { warning = "local index.json is invalid: ${e.message}" }
        }
        // built-in programs first, then recipes imported on this machine, then the server's, then online ones
        val mineRecipes = mineRecipes()
        // a recipe improved with the AI (a copy in mine/) is shown instead of the one it came from
        val replaced = mineRecipes.mapNotNull { (m, _) -> m.all().first().source?.takeIf { it.kind == AiClient.TWEAK }?.ref }.toSet()
        fun kept(e: RecipeIndex.Entry) = mcc.app.recipeKey(e.id) !in replaced
        val own = mineRecipes.map { (m, f) -> m.entry("mine/" + f.name) } + (server?.recipes ?: emptyList()).filter(::kept)
        var onlineEntries = emptyList<RecipeIndex.Entry>()
        if (online()) {
            val (list, w) = onlineIndex(refresh)
            // without a server the "offline copy" note would be wrong: only the online state matters then
            warning = if (base.isBlank()) w else warning ?: w
            val have = own.mapNotNull { stockNumber.find(it.id)?.groupValues?.get(1) }.toSet()
            onlineEntries = list.filter { McOnline.recipeNumber(it.image)?.let { n -> n in have } != true && kept(it) }
        }
        if (moulinex()) {
            val (list, w) = moulinexIndex(refresh)
            warning = if (base.isBlank() && !online()) w else warning ?: w
            onlineEntries = onlineEntries + list.filter(::kept)
        }
        val all = programs.map { it.entry(PROGRAM + it.id) }.filter(::kept) + own + onlineEntries
        return RecipeIndex(format = "mcc-index/1", generated = server?.generated, recipes = withTranslations(all)) to warning
    }

    // ---- translations made on this device (the Translate button), for recipes that lack the recipe language

    private val translationsDir get() = File(localDir, "translations")
    private fun translationFile(id: String, lang: String) = File(translationsDir, "$lang/${recipeKey(id)}.json")

    /** Titles and tags of the recipes translated on this device, so the list shows them in the recipe language too. */
    private fun withTranslations(entries: List<RecipeIndex.Entry>): List<RecipeIndex.Entry> {
        val lang = mcc.app.i18n.L.s.recipeLanguage
        val files = File(translationsDir, lang).list()?.toSet() ?: return entries
        if (files.isEmpty()) return entries
        return entries.map { e ->
            if (lang in e.availableLanguages || "${recipeKey(e.id)}.json" !in files) e
            else runCatching { Recipe.parse(translationFile(e.id, lang).readText()) }.getOrNull()?.let { t ->
                val base = if (e.titles.isEmpty()) mapOf((e.language ?: "en") to e.title) else e.titles
                val tags = if (e.tagsByLanguage.isEmpty()) mapOf((e.language ?: "en") to e.tags) else e.tagsByLanguage
                e.copy(languages = e.availableLanguages, titles = base + (lang to t.title), tagsByLanguage = tags + (lang to t.tags))
            } ?: e
        }
    }

    /**
     * [r] translated on this device to [lang] (its own language list then includes [lang]), or null. A translation made
     * before the recipe changed (other steps or amounts) is dropped.
     */
    private fun cachedTranslation(r: Recipe, lang: String): Recipe? {
        if (r.hasLanguage(lang)) return null
        val f = translationFile(r.id, lang)
        if (!f.exists()) return null
        val t = runCatching { Recipe.parse(f.readText()) }.getOrNull()
        if (t == null || !MultiRecipe.sameStructure(t, r)) { f.delete(); return null }
        return t.copy(id = r.id, language = lang, languages = r.availableLanguages + lang)
    }

    /**
     * Keeps a translation made with the Translate button ([AiClient.translate]): written into the recipe itself when it
     * is one of mine, else in this device's translation cache. Returns the recipe as it shows now.
     */
    fun saveTranslation(e: RecipeIndex.Entry, original: Recipe, translated: Recipe): Recipe {
        val lang = translated.language ?: return translated
        require(MultiRecipe.sameStructure(original, translated)) { "the translation changed the recipe" }
        if (isMine(e)) {
            val f = File(localDir, e.file)
            val m = MultiRecipe.parse(f.readText())
            val merged = m.withLanguage(translated.copy(id = m.id), lang)
            File(f.path + ".part").apply { writeText(merged.encode()); renameTo(f) }
            return merged.inLanguage(lang)
        }
        val f = translationFile(original.id, lang)
        f.parentFile?.mkdirs()
        File(f.path + ".part").apply { writeText(Recipe.json.encodeToString(Recipe.serializer(), translated.copy(languages = emptyList()))); renameTo(f) }
        return translated.copy(id = original.id, languages = original.availableLanguages + lang)
    }

    /** "mc2-24407-pt" / "mc3-24407-en": recipes converted from the stock apps carry the stock recipe number. */
    private val stockNumber = Regex("^mc[23]-(\\d{5})-")

    private val onlineDir get() = File(localDir, "online")
    private fun onlineLang() = mcc.app.i18n.L.s.recipeLanguage

    /** The online list in the UI language, from the cache, downloaded again when [refresh] and older than a day. */
    private fun onlineIndex(refresh: Boolean): Pair<List<RecipeIndex.Entry>, String?> {
        val lang = onlineLang()
        val withMembers = members()
        // one cached list per choice, so switching members on or off shows the right list at once
        val f = File(onlineDir, if (withMembers) "index-$lang-all.json" else "index-$lang.json")
        var warning: String? = null
        if (refresh && (!f.exists() || System.currentTimeMillis() - f.lastModified() > ONLINE_MAX_AGE_MS)) {
            try {
                val out = ArrayList<RecipeIndex.Entry>()
                // in the UI language (Accept-Language: it-IT…); English when the website has nothing in it
                for (l in listOf(lang, "en").distinct()) {
                    var page = 1
                    do {
                        val data = McOnline.parseList(fetch(McOnline.listUrl(page, withMembers), McOnline.headers(l)).toString(Charsets.UTF_8))
                        out += McOnline.entries(data, l, withMembers, mcc.app.i18n.L.s.tagMember)
                        page++
                    } while (page <= data.totalPage && page <= 50)
                    if (out.isNotEmpty()) break
                }
                if (out.isNotEmpty()) {
                    onlineDir.mkdirs()
                    val idx = RecipeIndex(format = "mcc-index/1", generated = java.util.Date().toString(), recipes = out)
                    File(f.path + ".part").apply { writeText(Recipe.json.encodeToString(RecipeIndex.serializer(), idx)); renameTo(f) }
                }
            } catch (e: Exception) {
                android.util.Log.w("mcc", "Monsieur Cuisine list failed", e)
                warning = mcc.app.i18n.L.s.onlineUnreachable
            }
        }
        val cached: List<RecipeIndex.Entry> = if (f.exists()) runCatching { RecipeIndex.parse(f.readText()).recipes }.getOrDefault(emptyList()) else emptyList()
        val list = cached.map { e -> e.copy(tags = (listOf(mcc.app.i18n.L.s.tagOnline) + e.tags).take(4)) }
        return list to warning
    }

    /**
     * The Moulinex Companion list, from the cache, downloaded again when older than a week: the catalogue of the
     * recipe language (moulinex.it for Italian…), else the English one ([Moulinex.catalogues]). English and Portuguese
     * use the Portuguese catalogue: the English one (moulinex.co.uk) only has old recipes without machine settings.
     */
    private fun moulinexIndex(refresh: Boolean): Pair<List<RecipeIndex.Entry>, String?> {
        val ui = onlineLang()
        val first = Moulinex.catalogues(ui).first()
        // "-2": lists cached before the food guides were left out are fetched again
        File(onlineDir, "moulinex-$first.json").delete()
        val f = File(onlineDir, "moulinex-$first-2.json")
        var warning: String? = null
        if (refresh && (!f.exists() || System.currentTimeMillis() - f.lastModified() > MOULINEX_MAX_AGE_MS)) {
            try {
                val out = ArrayList<RecipeIndex.Entry>()
                val catalogues = Moulinex.catalogues(ui)
                for (lang in catalogues) {
                    try {
                        var page = 0
                        do {
                            val data = Moulinex.parseList(fetch(Moulinex.searchUrl(page, lang), Moulinex.headers(), Moulinex.searchBody(lang)).toString(Charsets.UTF_8), lang)
                            out += data.entries
                            page++
                        } while (page < data.pages && page < 10)
                    } catch (e: Exception) {
                        if (lang == catalogues.last()) throw e // a market the API doesn't know: try the next one
                        out.clear()
                    }
                    if (out.isNotEmpty()) break
                }
                val unique = out.distinctBy { it.id }
                out.clear(); out += unique
                if (out.isNotEmpty()) {
                    onlineDir.mkdirs()
                    val idx = RecipeIndex(format = "mcc-index/1", generated = java.util.Date().toString(), recipes = out)
                    File(f.path + ".part").apply { writeText(Recipe.json.encodeToString(RecipeIndex.serializer(), idx)); renameTo(f) }
                }
            } catch (e: Exception) {
                android.util.Log.w("mcc", "Moulinex list failed", e)
                warning = mcc.app.i18n.L.s.moulinexUnreachable
            }
        }
        val cached: List<RecipeIndex.Entry> = if (f.exists()) runCatching { RecipeIndex.parse(f.readText()).recipes }.getOrDefault(emptyList()) else emptyList()
        return cached.map { e -> e.copy(tags = (listOf(mcc.app.i18n.L.s.tagOnline) + e.tags).distinct().take(4)) } to warning
    }

    /** A recipe read live from a website (Monsieur Cuisine or Moulinex) and converted when opened. */
    fun isOnline(e: RecipeIndex.Entry) = e.file.startsWith(McOnline.FILE_PREFIX) || e.file.startsWith(Moulinex.FILE_PREFIX)

    /** The cooking programs (one entry each, with their titles in every language). */
    private val programs = Programs.multi.filter { !it.id.startsWith("program-clean") }

    /** Recipes made on this device (AI import, AI improvements), newest first, with their files. */
    private fun mineRecipes(): List<Pair<MultiRecipe, File>> =
        (mineDir.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray()).sortedByDescending { it.lastModified() }.mapNotNull { f ->
            runCatching { MultiRecipe.parse(f.readText()) to f }.getOrNull()
        }

    private val mineDir get() = File(localDir, "mine")

    /**
     * Saves an imported recipe, [versions] being the same recipe in each language it was made in (tagged "My recipes" in
     * each), as one mcc-recipe/2 file; returns it in the recipe language. It shows up in the list after [loadIndex].
     */
    fun saveMine(versions: List<Recipe>): Recipe {
        val tagged = versions.map { r ->
            val tag = mcc.app.i18n.L.strings(mcc.app.i18n.L.known(r.language).let { if (it == r.language) it else "en" }).tagMine
            r.copy(tags = (listOf(tag) + r.tags.filter { it != tag }).take(4), languages = emptyList())
        }
        val m = MultiRecipe.of(tagged)
        mineDir.mkdirs()
        File(mineDir, m.id + ".json").writeText(m.encode())
        // the same recipe saved before as one file per language
        listOf("pt", "en").forEach { File(mineDir, "${m.id}-$it.json").delete() }
        return m.inLanguage(mcc.app.i18n.L.s.recipeLanguage)
    }

    fun isMine(e: RecipeIndex.Entry) = e.file.startsWith("mine/")
    /** Deletes one of my recipes, with the other-language copies older versions kept as files of their own. */
    fun deleteMine(e: RecipeIndex.Entry) {
        if (!isMine(e)) return
        File(localDir, e.file).delete()
        val base = recipeKey(e.id)
        listOf("pt", "en").forEach { File(mineDir, "$base-$it.json").delete() }
        File(mineDir, "$base.json").delete()
    }

    /**
     * The recipe behind an index entry, downloading it when it is not cached. With [download] false, an online
     * recipe that has not been opened yet is not fetched (the ingredient search reads every recipe). The recipe comes in
     * [lang] when it has it (or a translation made on this device), else in English or the language it has.
     */
    fun loadRecipe(entry: RecipeIndex.Entry, download: Boolean = true, lang: String = mcc.app.i18n.L.s.recipeLanguage): Recipe {
        val r = load(entry, download, lang)
        return cachedTranslation(r, lang) ?: r
    }

    private fun load(entry: RecipeIndex.Entry, download: Boolean, lang: String): Recipe {
        if (entry.file.startsWith(PROGRAM)) return Programs.byId(entry.file.removePrefix(PROGRAM), lang) ?: error("no program ${entry.id}")
        if (isMine(entry)) return Recipe.parse(File(localDir, entry.file).readText(), lang)
        if (entry.file.startsWith(Moulinex.FILE_PREFIX)) {
            val lang = entry.language ?: Moulinex.LANG
            val f = File(onlineDir, "recipes/${entry.id}.json")
            if (f.exists()) return Recipe.parse(f.readText())
            require(download) { "online recipe not downloaded yet" }
            val id = entry.file.removePrefix(Moulinex.FILE_PREFIX)
            require(id.all { it.isDigit() }) { "bad Moulinex id" }
            val r = Moulinex.convert(fetch(Moulinex.detailUrl(id), Moulinex.headers()).toString(Charsets.UTF_8), lang)
            val problems = r.validate()
            require(problems.isEmpty()) { problems.joinToString("; ") }
            f.parentFile?.mkdirs()
            File(f.path + ".part").apply { writeText(Recipe.json.encodeToString(Recipe.serializer(), r)); renameTo(f) }
            return r
        }
        if (isOnline(entry)) {
            val id = entry.file.removePrefix(McOnline.FILE_PREFIX).toLong()
            val lang = entry.language ?: onlineLang()
            val f = File(onlineDir, "recipes/${entry.id}.json")
            if (f.exists()) return Recipe.parse(f.readText())
            require(download) { "online recipe not downloaded yet" }
            val r = McOnline.convert(McOnline.parseDetail(fetch(McOnline.detailUrl(id), McOnline.headers(lang)).toString(Charsets.UTF_8)), lang)
            val problems = r.validate()
            require(problems.isEmpty()) { problems.joinToString("; ") }
            f.parentFile?.mkdirs()
            File(f.path + ".part").apply { writeText(Recipe.json.encodeToString(Recipe.serializer(), r)); renameTo(f) }
            return r
        }
        val f = File(localDir, entry.file)
        if (!f.exists() || (entry.sha256 != null && sha256(f.readBytes()) != entry.sha256)) {
            val base = repoUrl()
            require(base.isNotBlank()) { "recipe file missing and no repository configured" }
            val bytes = fetch(join(base, entry.file))
            if (entry.sha256 != null) require(sha256(bytes) == entry.sha256) { "checksum mismatch for ${entry.file}" }
            f.parentFile?.mkdirs()
            f.writeBytes(bytes)
        }
        return Recipe.parse(f.readText(), lang)
    }

    /**
     * Local file for a recipe image: a path relative to the repository (cached under [localDir]) or an
     * absolute http(s) URL (cached by hash). Downloads on first use. Call from a background thread.
     */
    fun imageFile(image: String?): File? {
        if (image.isNullOrBlank()) return null
        if (image.startsWith("asset:")) return assetFile(image.removePrefix("asset:"))
        val remote = image.startsWith("http://") || image.startsWith("https://")
        val f = if (remote) File(localDir, "remote/" + sha256(image.toByteArray()).take(20) + ".img") else File(localDir, image)
        if (f.exists() && f.length() > 0) return f
        val url = if (remote) image else repoUrl().takeIf { it.isNotBlank() }?.let { join(it, image) } ?: return null
        return try {
            val bytes = fetch(url)
            f.parentFile?.mkdirs()
            File(f.path + ".part").apply { writeBytes(bytes); renameTo(f) }
            f
        } catch (e: Exception) { null }
    }

    companion object {
        const val PROGRAM = "program:"
        const val ONLINE_MAX_AGE_MS = 24 * 3600_000L
        /** The Moulinex list changes slowly and is bigger (about 1.5 MB in Portuguese): once a week. */
        const val MOULINEX_MAX_AGE_MS = 7 * 24 * 3600_000L
    }

    private val apkUpdated: Long by lazy {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrDefault(0L)
    }

    /** Copies a bundled image out of the APK once per install, so the image loader can decode it like any cached file. */
    private fun assetFile(path: String): File? {
        // a local build may carry nicer photos (tools/fetch_program_photos.py; never committed): prefer them
        val own = path.replaceFirst("programs/", "programs-pixabay/")
        if (own != path && runCatching { context.assets.open(own).close() }.isSuccess) return copyAsset(own)
        return copyAsset(path)
    }

    private fun copyAsset(path: String): File? {
        val f = File(localDir, "assets/$path")
        // a copy older than the installed APK may be a photo an update replaced: copy it again
        if (f.exists() && f.length() > 0 && f.lastModified() >= apkUpdated) return f
        return try {
            f.parentFile?.mkdirs()
            context.assets.open(path).use { input -> File(f.path + ".part").apply { outputStream().use { input.copyTo(it) }; f.delete(); renameTo(f) } }
            f
        } catch (e: Exception) { null }
    }

    /** GET, or POST with [body] (JSON). */
    private fun fetch(url: String, headers: Map<String, String> = emptyMap(), body: String? = null): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 5_000
        c.readTimeout = if (body != null) 30_000 else 10_000
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        try {
            if (body != null) { c.requestMethod = "POST"; c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
            if (c.responseCode != 200) throw java.io.IOException("HTTP ${c.responseCode} for $url")
            return c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }

    private fun join(base: String, path: String) = base.trimEnd('/') + "/" + path.trimStart('/')

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
}
