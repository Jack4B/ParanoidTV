package com.paranoidtv.app.model

import org.junit.Assert.assertEquals
import org.junit.Test

class CountryCatalogTest {

    @Test
    fun ordinaryWordsDoNotMatchCountries() {
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("Serwer at home"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("SERVER AT HOME"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("my vpn"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("moj serwer"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("my-vpn"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("my_vpn.conf"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("at-home"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("vpn-no-logs"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("serwer-at-home"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("co-work"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("all-in-one"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("vpn-is-on"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("wg-no-logs"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("VPN in office"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("No limit box"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("My server by me"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("It is fast"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("Usage profile"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("Badania domowe"))
        assertEquals(CountryCatalog.UNKNOWN_COUNTRY, CountryCatalog.inferCountry("Climate router"))
    }

    @Test
    fun realServerLabelsAndCountryNamesStillMatch() {
        assertEquals("Niemcy", CountryCatalog.inferCountry("wg-DE-539"))
        assertEquals("Niemcy", CountryCatalog.inferCountry("wg-de-539"))
        assertEquals("Polska", CountryCatalog.inferCountry("wg-pl-12.conf"))
        assertEquals("Holandia", CountryCatalog.inferCountry("proton_nl_free"))
        assertEquals("USA", CountryCatalog.inferCountry("us-free-5"))
        assertEquals("Szwecja", CountryCatalog.inferCountry("se-ch-01"))
        assertEquals("Niemcy", CountryCatalog.inferCountry("Proton DE"))
        assertEquals("Niemcy", CountryCatalog.inferCountry("DE Proton"))
        assertEquals("Niemcy", CountryCatalog.inferCountry("Serwer DE"))
        assertEquals("USA", CountryCatalog.inferCountry("US Free 12"))
        assertEquals("USA", CountryCatalog.inferCountry("Proton US"))
        assertEquals("Szwecja", CountryCatalog.inferCountry("Proton SE"))
        assertEquals("Polska", CountryCatalog.inferCountry("polska-PL-267"))
        assertEquals("Austria", CountryCatalog.inferCountry("wg-AT-14"))
        assertEquals("Andora", CountryCatalog.inferCountry("wg-AD-32"))
        assertEquals("Norwegia", CountryCatalog.inferCountry("proton-NO-08"))
        assertEquals("Nowa Zelandia", CountryCatalog.inferCountry("New Zealand"))
        assertEquals("USA", CountryCatalog.inferCountry("US"))
        assertEquals("Wielka Brytania", CountryCatalog.inferCountry("uk-london-14"))
    }
}
