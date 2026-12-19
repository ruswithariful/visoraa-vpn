package com.kiktor.v2whitelist.ui.visoraa

import android.content.Context
import android.content.res.Configuration
import com.kiktor.v2whitelist.handler.MmkvManager
import java.util.Locale

/**
 * Visoraa VPN — the in-app language.
 *
 * The first screen has to be readable before anything else works, so the choice is stored in the app's
 * own settings store and applied by wrapping the activity context — BaseActivity does that for every
 * screen). Nothing throws: an unknown tag falls back to the system language.
 */
object VsLocale {

    const val EN = "en"
    const val RU = "ru"
    const val DE = "de"

    /** The languages the switcher offers, in the order they are shown. */
    val SUPPORTED = listOf(EN, RU, DE)

    private const val KEY = "vs_locale"

    /**
     * Report VV-8: the choice is kept in memory. Reading it from the encrypted store on every screen
     * creation — and, worse, writing it on the UI thread the moment a language is tapped — goes through
     * the Keystore-derived key and is what made the switch feel slow. Memory answers instantly; the store
     * is only the copy that survives a restart, written off the UI thread.
     */
    @Volatile
    private var cached: String? = null

    /** Called from every screen's context wrapper, so the first read never has to touch storage. */
    fun warm() {
        if (cached != null) return
        try {
            cached = readStored()
        } catch (ignored: Throwable) {
            // the store may not be ready this early in startup: try again on the first real read
        }
    }

    private fun readStored(): String {
        val stored = MmkvManager.decodeSettingsString(KEY).orEmpty()
        return if (SUPPORTED.contains(stored)) stored else ""
    }

    fun current(): String {
        cached?.let { return it }
        return try {
            readStored().also { cached = it }
        } catch (ignored: Throwable) {
            ""
        }
    }

    fun set(context: Context, tag: String) {
        // 1. memory — the next read, on this screen or any other, is immediate
        val value = if (SUPPORTED.contains(tag)) tag else ""
        cached = value
        // 2. disk — off the UI thread, so the tap never waits for the encrypted store
        try {
            Thread {
                try {
                    MmkvManager.encodeSettings(KEY, value)
                } catch (ignored: Throwable) {
                    // a language switch must never break the screen
                }
            }.start()
        } catch (ignored: Throwable) {
            // even the thread could not start: memory still carries the choice for this run
        }
    }

    /**
     * Returns [context] wrapped with the chosen language, or the context itself while the app is on
     * "follow the phone".
     */
    fun wrap(context: Context): Context {
        val tag = current()
        if (tag.isEmpty()) return context
        return try {
            val configuration = Configuration(context.resources.configuration)
            configuration.setLocale(Locale(tag))
            context.createConfigurationContext(configuration)
        } catch (ignored: Throwable) {
            context
        }
    }

    /** The language in force: the chosen one, or what the phone is set to. */
    fun language(): String {
        val chosen = current()
        if (chosen.isNotEmpty()) return chosen
        return try {
            val system = java.util.Locale.getDefault().language
            if (SUPPORTED.contains(system)) system else EN
        } catch (ignored: Throwable) {
            EN
        }
    }

    /**
     * Localised country name. Falls back to whatever the backend sent, so a country we have no
     * translation for still shows a name instead of a code.
     */
    fun countryName(context: Context, countryCode: String, fallback: String): String {
        val key = VsPlace.countryResource(countryCode)
        if (key.isEmpty()) return fallback
        return try {
            val id = context.resources.getIdentifier(key, "string", context.packageName)
            if (id != 0) context.getString(id) else fallback
        } catch (ignored: Throwable) {
            fallback
        }
    }

    /** "Germany · Berlin" / "Германия · Берлин" / "Deutschland · Berlin". */
    fun placeName(context: Context, countryCode: String, country: String, city: String): String {
        val name = countryName(context, countryCode, country.ifEmpty { countryCode })
        val place = VsPlace.city(language(), city)
        return when {
            name.isNotEmpty() && place.isNotEmpty() -> "$name · $place"
            name.isNotEmpty() -> name
            else -> place
        }
    }

    /** "EN / Русский / Deutsch" label for a language tag. */
    fun label(tag: String): String = when (tag) {
        RU -> "Рус"
        DE -> "Deutsch"
        else -> "EN"
    }
}
