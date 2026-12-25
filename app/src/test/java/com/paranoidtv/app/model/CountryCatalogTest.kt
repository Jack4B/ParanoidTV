package com.paranoidtv.app.model

import org.junit.Assert.assertEquals
import org.junit.Test

class CountryCatalogTest {

    @Test
    fun ordinaryWordsDoNotMatchCountries() {
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("Serwer at home"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("VPN in office"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("No limit box"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("My server by me"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("It is fast"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("SERVER AT HOME"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("Usage profile"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("Badania domowe"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("Climate router"))
    }

    @Test
    fun realServerLabelsAndCountryNamesStillMatch() {
        assertEquals("Niemcy", CountryCatalog.inferCountry("wg-DE-539"))
        assertEquals("Polska", CountryCatalog.inferCountry("polska-PL-267"))
        assertEquals("Austria", CountryCatalog.inferCountry("wg-AT-14"))
        assertEquals("Andora", CountryCatalog.inferCountry("wg-AD-32"))
        assertEquals("Norwegia", CountryCatalog.inferCountry("proton-NO-08"))
        assertEquals("Nowa Zelandia", CountryCatalog.inferCountry("New Zealand"))
        assertEquals("USA", CountryCatalog.inferCountry("US"))
        assertEquals("Wielka Brytania", CountryCatalog.inferCountry("uk-london-14"))
    }
}
