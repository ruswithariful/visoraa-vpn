package com.kiktor.v2whitelist.ui.visoraa

/**
 * Visoraa VPN — how a place is written in each language.
 *
 * The backend names its servers in English ("Germany · Berlin"). The country is translated from the
 * string resources (`vs_country_<code>`), and only the city names that are genuinely written
 * differently in Russian or German are listed here. Pure data, so it is unit-tested directly.
 */
object VsPlace {

    private val RU_CITIES = mapOf(
        "Berlin" to "Берлин", "Frankfurt" to "Франкфурт", "Tallinn" to "Таллин",
        "Helsinki" to "Хельсинки", "Paris" to "Париж", "Manchester" to "Манчестер",
        "Youghal" to "Югол", "Amsterdam" to "Амстердам", "Warsaw" to "Варшава",
        "Maykop" to "Майкоп", "Moscow" to "Москва", "Alabama" to "Алабама"
    )

    private val DE_CITIES = mapOf(
        "Moscow" to "Moskau", "Warsaw" to "Warschau", "Maykop" to "Maikop"
    )

    /** The city in [language], or the city itself when it is written the same way. */
    fun city(language: String, city: String): String {
        if (city.isEmpty()) return city
        val table = when (language) {
            VsLocale.RU -> RU_CITIES
            VsLocale.DE -> DE_CITIES
            else -> emptyMap()
        }
        return table[city] ?: city
    }

    /** String-resource name for a country code; empty when there is nothing to translate. */
    fun countryResource(countryCode: String): String =
        if (countryCode.isEmpty()) "" else "vs_country_" + countryCode.uppercase()
}
