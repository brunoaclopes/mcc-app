package mcc.phone

import java.net.HttpURLConnection
import java.net.URL
import mcc.recipe.online.RecipeManagers
import mcc.recipe.online.RecipeManagers.Kind

/** Calls the user's Mealie or Tandoor server (blocking: run it off the main thread). The JSON is read by [RecipeManagers]. */
object ManagerClient {
    fun kind(): Kind? = Kind.values().firstOrNull { it.name == PhoneApp.app.prefs.managerKind }
    val configured get() = PhoneApp.app.prefs.let { kind() != null && it.managerUrl.startsWith("http") && it.managerToken.isNotBlank() }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000; c.readTimeout = 15_000
            RecipeManagers.headers(PhoneApp.app.prefs.managerToken).forEach { (k, v) -> c.setRequestProperty(k, v) }
            val code = c.responseCode
            if (code !in 200..299) throw java.io.IOException("HTTP $code")
            return c.inputStream.use { it.readBytes().take(MAX_BYTES).toByteArray().toString(Charsets.UTF_8) }
        } finally { c.disconnect() }
    }

    fun search(q: String): List<RecipeManagers.Summary> {
        val p = PhoneApp.app.prefs
        return RecipeManagers.parseList(kind()!!, get(RecipeManagers.searchUrl(kind()!!, p.managerUrl, q)))
    }

    fun fetch(ref: String): RecipeManagers.Mapped {
        val p = PhoneApp.app.prefs
        return RecipeManagers.parseRecipe(get(RecipeManagers.detailUrl(kind()!!, p.managerUrl, ref))) ?: throw java.io.IOException("?")
    }

    private const val MAX_BYTES = 2_000_000
}
