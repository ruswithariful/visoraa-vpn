package com.kiktor.v2whitelist.ui.visoraa

import android.content.Context
import android.content.res.Configuration
import com.kiktor.v2whitelist.handler.MmkvManager
import java.util.Locale

/**
 * Visoraa VPN — the in-app language.
 *
 * The first screen has to be readable before anything else works, so the choice is stored in the app's
 * own settings store and applied by wrapping the activity context ([BaseActivity] does that for every
 * screen). Nothing throws: an unknown tag falls back to the system language.
 */
object VsLocale {

    const val EN = "en"
    const val RU = "ru"
    const val DE = "de"

    /** The languages the switcher offers, in the order they are shown. */
    val SUPPORTED = listOf(EN, RU, DE)

    private const val KEY = "vs_locale"

    fun current(): String = try {
        val stored = MmkvManager.decodeSettingsString(KEY).orEmpty()
        if (SUPPORTED.contains(stored)) stored else ""
    } catch (ignored: Throwable) {
        ""
    }

    fun set(context: Context, tag: String) {
        try {
            MmkvManager.encodeSettings(KEY, if (SUPPORTED.contains(tag)) tag else "")
        } catch (ignored: Throwable) {
            // a language switch must never break the screen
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

    /** "EN / Русский / Deutsch" label for a language tag. */
    fun label(tag: String): String = when (tag) {
        RU -> "Рус"
        DE -> "Deutsch"
        else -> "EN"
    }
}
