package com.kiktor.v2whitelist.ui.visoraa

import org.junit.Assert.assertEquals
import org.junit.Test

/** The server list follows the language switcher (report VV-5). */
class VsPlaceTest {

    @Test
    fun russianCityNamesAreWrittenInRussian() {
        assertEquals("Берлин", VsPlace.city(VsLocale.RU, "Berlin"))
        assertEquals("Париж", VsPlace.city(VsLocale.RU, "Paris"))
        assertEquals("Майкоп", VsPlace.city(VsLocale.RU, "Maykop"))
    }

    @Test
    fun germanKeepsItsOwnSpellings() {
        assertEquals("Moskau", VsPlace.city(VsLocale.DE, "Moscow"))
        assertEquals("Warschau", VsPlace.city(VsLocale.DE, "Warsaw"))
        assertEquals("Berlin", VsPlace.city(VsLocale.DE, "Berlin"))
    }

    @Test
    fun englishAndUnknownNamesAreLeftAlone() {
        assertEquals("Berlin", VsPlace.city(VsLocale.EN, "Berlin"))
        assertEquals("Nowhere", VsPlace.city(VsLocale.RU, "Nowhere"))
        assertEquals("", VsPlace.city(VsLocale.RU, ""))
    }

    @Test
    fun theCountryKeyMatchesTheResourceName() {
        assertEquals("vs_country_DE", VsPlace.countryResource("de"))
        assertEquals("vs_country_GB", VsPlace.countryResource("GB"))
        assertEquals("", VsPlace.countryResource(""))
    }
}
