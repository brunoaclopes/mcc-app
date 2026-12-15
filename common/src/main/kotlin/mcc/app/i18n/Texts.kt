package mcc.app.i18n

import java.io.InputStream
import java.util.Locale

/**
 * One language file, `assets/i18n/<code>.properties`, read once. Texts missing from it come from [fallback] (English),
 * so an unfinished translation never crashes the machine; `LanguageFilesTest` fails the build for a missing text.
 */
class Texts(val code: String, private val map: Map<String, String>, private val fallback: Texts? = null) {
    val keys: Set<String> get() = map.keys
    val locale: Locale = Locale.forLanguageTag(get("language.locale"))

    operator fun get(key: String): String =
        map[key] ?: fallback?.get(key) ?: throw IllegalStateException("No text \"$key\" in $code.properties")

    /** This file's own text for [key], without falling back to English (for optional settings such as `language.recipes`). */
    fun own(key: String): String? = map[key]?.trim()?.takeIf { it.isNotEmpty() }

    /** The text with its {placeholders} filled in. */
    fun f(key: String, vararg args: Pair<String, Any?>): String = format(get(key), args)

    /** `key.one` for exactly 1, `key.other` otherwise; {n} is the number. */
    fun plural(key: String, n: Int, vararg args: Pair<String, Any?>) = f(if (n == 1) "$key.one" else "$key.other", "n" to n, *args)

    /** A list of whole numbers separated by spaces. */
    fun ints(key: String): List<Int> = get(key).trim().split(Regex("\\s+")).map { it.toInt() }

    /** `prefix.1`, `prefix.2`, … in order. */
    fun list(prefix: String): List<String> {
        val own = map.keys.filter { it.startsWith("$prefix.") }
        if (own.isEmpty() && fallback != null) return fallback.list(prefix)
        return own.sortedBy { it.substringAfterLast('.').toIntOrNull() ?: Int.MAX_VALUE }.map { map.getValue(it) }
    }

    companion object {
        fun read(code: String, input: InputStream, fallback: Texts? = null): Texts {
            val p = java.util.Properties()
            input.reader(Charsets.UTF_8).use { p.load(it) }
            return Texts(code, p.stringPropertyNames().associateWith { p.getProperty(it) }, fallback)
        }

        private val PLACEHOLDER = Regex("\\{(\\w+)\\}")

        fun placeholders(template: String): Set<String> = PLACEHOLDER.findAll(template).map { it.groupValues[1] }.toSet()

        /** Replaces {name} with its argument; anything else stays as written. */
        fun format(template: String, args: Array<out Pair<String, Any?>>): String {
            if (args.isEmpty() || template.indexOf('{') < 0) return template
            val sb = StringBuilder(template.length + 16)
            var i = 0
            while (i < template.length) {
                val c = template[i]
                if (c == '{') {
                    val end = template.indexOf('}', i)
                    if (end > i) {
                        val name = template.substring(i + 1, end)
                        val arg = args.firstOrNull { it.first == name }
                        if (arg != null) { sb.append(arg.second); i = end + 1; continue }
                    }
                }
                sb.append(c); i++
            }
            return sb.toString()
        }
    }
}

/**
 * The languages and the active one. A language is a file in `common/src/main/assets/i18n`; the apps list whatever files
 * they were built with, so adding a language needs no code (docs/TRANSLATING.md).
 */
object L {
    /** Where the files come from: the app's assets, or (unit tests) the classpath. */
    interface Source { fun list(): List<String>; fun open(name: String): InputStream }

    @Volatile private var source: Source = ClasspathSource
    private val texts = HashMap<String, Texts>()
    private val strings = HashMap<String, Strings>()
    @Volatile private var current: Strings? = null

    /** Called once by each app before anything shows text. */
    fun init(assets: android.content.res.AssetManager) = init(object : Source {
        override fun list() = assets.list(DIR)?.toList() ?: emptyList()
        override fun open(name: String): InputStream = assets.open("$DIR/$name")
    })

    @Synchronized fun init(src: Source) { source = src; texts.clear(); strings.clear(); cachedCodes = null; current = null }

    @Volatile private var cachedCodes: List<String>? = null

    /** Every language the app has a file for. */
    val codes: List<String>
        get() = cachedCodes ?: source.list().filter { it.endsWith(EXT) }.map { it.removeSuffix(EXT) }.sorted().also { cachedCodes = it }

    /** For the language pickers: (code, the language's own name), sorted by name. */
    fun choices(): List<Pair<String, String>> = codes.map { it to texts(it)["language.name"] }.sortedBy { it.second.lowercase(Locale.ROOT) }

    /**
     * The language's name in the active language ("Deutsch" in an English UI: "German"), for the pickers' second
     * line, so a language can be found by someone who can't read its own name; null when it reads the same.
     */
    fun nameInActive(code: String): String? {
        val own = texts(code)["language.name"]
        val there = texts(code).locale.getDisplayLanguage(s.locale).replaceFirstChar { it.titlecase(s.locale) }
        return there.takeIf { it.isNotBlank() && !it.equals(own, ignoreCase = true) }
    }

    /** Up to this many languages, the pickers show one button each; with more, a list. */
    const val BUTTONS_MAX = 3

    @Synchronized fun texts(code: String): Texts = texts.getOrPut(code) {
        source.open(code + EXT).use { Texts.read(code, it, if (code == ENGLISH) null else texts(ENGLISH)) }
    }

    @Synchronized fun strings(code: String): Strings = strings.getOrPut(code) { Strings(texts(code)) }

    /** The active language. */
    val s: Strings get() = current ?: set(systemDefault())

    /** Switches language; a code without a file (say, one removed in an update) falls back to [systemDefault]. */
    fun set(code: String): Strings = strings(if (code in codes) code else systemDefault()).also { current = it }

    /** The device's language when there is a file for it, else English. */
    fun systemDefault(): String = Locale.getDefault().language.takeIf { it in codes } ?: ENGLISH

    /** Normalises a stored language choice: one we have a file for, else the device default. */
    fun known(code: String?): String = code?.takeIf { it in codes } ?: systemDefault()

    const val ENGLISH = "en"
    const val DIR = "i18n"
    private const val EXT = ".properties"

    /** Unit tests: the files are on the test classpath (see common/build.gradle.kts). */
    private object ClasspathSource : Source {
        private fun dir() = java.io.File(
            (L::class.java.classLoader?.getResource("$DIR/$ENGLISH$EXT") ?: error("L.init(assets) was not called")).toURI()
        ).parentFile

        override fun list() = dir().list()?.toList() ?: emptyList()
        override fun open(name: String): InputStream = java.io.File(dir(), name).inputStream()
    }
}
