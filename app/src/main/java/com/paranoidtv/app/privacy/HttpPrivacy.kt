package com.paranoidtv.app.privacy

import java.net.HttpURLConnection
import java.net.URL

/**
 * Neutralny, stały nagłówek User-Agent dla wszystkich połączeń `HttpURLConnection`.
 *
 * Domyślny stos HTTP Androida wysyła `Dalvik/2.1.0 (Linux; U; Android <wersja>; <model> Build/...)`,
 * ujawniając model urządzenia i wersję systemu. Jawne ustawienie jednej stałej wartości eliminuje
 * ten wyciek oraz charakterystyczne fingerprinty aplikacji (`Paranoid*`).
 */
object HttpPrivacy {
    const val NEUTRAL_USER_AGENT: String = "Mozilla/5.0"

    fun openNeutralHttpConnection(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).applyNeutralUserAgent()

    fun HttpURLConnection.applyNeutralUserAgent(): HttpURLConnection = apply {
        setRequestProperty("User-Agent", NEUTRAL_USER_AGENT)
    }
}
