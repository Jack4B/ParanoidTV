package com.paranoidtv.app.model

/**
 * Katalog państw VPN (kod ISO-2 -> polska nazwa + flaga emoji + aliasy angielskie/polskie).
 * Zapewnia automatyczne rozpoznawanie ponad 50 państw przy imporcie dowolnych plików `.conf`.
 */
object CountryCatalog {

    const val UNKNOWN_COUNTRY = "Własny serwer"
    const val FALLBACK_FLAG = "🌐"

    data class Entry(
        val iso2: String,
        val polishName: String,
        val aliases: List<String> = emptyList(),
    ) {
        val flag: String get() = isoToFlagEmoji(iso2)
    }

    private val ENTRIES: List<Entry> = listOf(
        Entry("PL", "Polska", listOf("poland", "warsaw", "warszawa")),
        Entry("DE", "Niemcy", listOf("germany", "deutschland", "frankfurt", "berlin", "munich")),
        Entry("CH", "Szwajcaria", listOf("switzerland", "schweiz", "zurich", "geneva")),
        Entry("NL", "Holandia", listOf("netherlands", "holland", "amsterdam")),
        Entry("SE", "Szwecja", listOf("sweden", "sverige", "stockholm")),
        Entry("IS", "Islandia", listOf("iceland", "reykjavik")),
        Entry("NO", "Norwegia", listOf("norway", "oslo")),
        Entry("DK", "Dania", listOf("denmark", "copenhagen")),
        Entry("FI", "Finlandia", listOf("finland", "helsinki")),
        Entry("AT", "Austria", listOf("vienna", "wien")),
        Entry("CZ", "Czechy", listOf("czech", "czechia", "prague", "praga")),
        Entry("SK", "Słowacja", listOf("slovakia", "bratislava")),
        Entry("FR", "Francja", listOf("france", "paris", "paryz")),
        Entry("GB", "Wielka Brytania", listOf("uk", "united kingdom", "britain", "england", "london", "londyn")),
        Entry("ES", "Hiszpania", listOf("spain", "espana", "madrid", "barcelona")),
        Entry("IT", "Włochy", listOf("italy", "italia", "milan", "rome")),
        Entry("PT", "Portugalia", listOf("portugal", "lisbon")),
        Entry("US", "USA", listOf("united states", "america", "new york", "miami", "los angeles")),
        Entry("CA", "Kanada", listOf("canada", "toronto", "montreal", "vancouver")),
        Entry("JP", "Japonia", listOf("japan", "tokyo")),
        Entry("SG", "Singapur", listOf("singapore")),
        Entry("AU", "Australia", listOf("sydney", "melbourne")),
        Entry("NZ", "Nowa Zelandia", listOf("new zealand", "auckland")),
        Entry("RO", "Rumunia", listOf("romania", "bucharest")),
        Entry("BG", "Bułgaria", listOf("bulgaria", "sofia")),
        Entry("HU", "Węgry", listOf("hungary", "budapest")),
        Entry("HR", "Chorwacja", listOf("croatia", "zagreb")),
        Entry("SI", "Słowenia", listOf("slovenia", "ljubljana")),
        Entry("LT", "Litwa", listOf("lithuania", "vilnius")),
        Entry("LV", "Łotwa", listOf("latvia", "riga")),
        Entry("EE", "Estonia", listOf("tallinn")),
        Entry("GR", "Grecja", listOf("greece", "athens")),
        Entry("UA", "Ukraina", listOf("ukraine", "kyiv", "kiev")),
        Entry("MD", "Mołdawia", listOf("moldova", "chisinau")),
        Entry("RS", "Serbia", listOf("belgrade")),
        Entry("BA", "Bośnia i Hercegowina", listOf("bosnia", "sarajevo")),
        Entry("MK", "Macedonia Północna", listOf("macedonia", "skopje")),
        Entry("AL", "Albania", listOf("tirana")),
        Entry("ME", "Czarnogóra", listOf("montenegro")),
        Entry("TR", "Turcja", listOf("turkey", "turkiye", "istanbul")),
        Entry("LU", "Luksemburg", listOf("luxembourg")),
        Entry("BE", "Belgia", listOf("belgium", "brussels")),
        Entry("IE", "Irlandia", listOf("ireland", "dublin")),
        Entry("CY", "Cypr", listOf("cyprus")),
        Entry("MT", "Malta", listOf()),
        Entry("BR", "Brazylia", listOf("brazil", "brasil", "sao paulo")),
        Entry("MX", "Meksyk", listOf("mexico")),
        Entry("AR", "Argentyna", listOf("argentina")),
        Entry("CL", "Chile", listOf("santiago")),
        Entry("KR", "Korea Południowa", listOf("south korea", "korea", "seoul")),
        Entry("HK", "Hongkong", listOf("hong kong")),
        Entry("TW", "Tajwan", listOf("taiwan", "taipei")),
        Entry("ZA", "RPA", listOf("south africa", "johannesburg")),
        Entry("IL", "Izrael", listOf("israel", "tel aviv")),
        Entry("AE", "ZEA", listOf("uae", "dubai", "emirates")),
        Entry("IN", "Indie", listOf("india", "mumbai")),
        Entry("GE", "Gruzja", listOf("georgia", "tbilisi")),
        Entry("AD", "Andora", listOf("andorra")),
        Entry("AM", "Armenia", listOf("yerevan")),
        Entry("AZ", "Azerbejdżan", listOf("azerbaijan", "baku")),
        Entry("BY", "Białoruś", listOf("belarus", "minsk")),
        Entry("CO", "Kolumbia", listOf("colombia", "bogota")),
        Entry("CR", "Kostaryka", listOf("costa rica")),
        Entry("EC", "Ekwador", listOf("ecuador")),
        Entry("EG", "Egipt", listOf("egypt", "cairo")),
        Entry("ID", "Indonezja", listOf("indonesia", "jakarta")),
        Entry("KH", "Kambodża", listOf("cambodia")),
        Entry("KZ", "Kazachstan", listOf("kazakhstan")),
        Entry("LI", "Liechtenstein", listOf("vaduz")),
        Entry("MC", "Monako", listOf("monaco")),
        Entry("MY", "Malezja", listOf("malaysia", "kuala lumpur")),
        Entry("NG", "Nigeria", listOf("lagos")),
        Entry("PE", "Peru", listOf("lima")),
        Entry("PH", "Filipiny", listOf("philippines", "manila")),
        Entry("PK", "Pakistan", listOf("karachi")),
        Entry("PR", "Portoryko", listOf("puerto rico")),
        Entry("SM", "San Marino", listOf("san marino")),
        Entry("TH", "Tajlandia", listOf("thailand", "bangkok")),
        Entry("VN", "Wietnam", listOf("vietnam", "hanoi")),
    )

    private val BY_ISO: Map<String, Entry> = buildMap {
        ENTRIES.forEach { put(it.iso2, it) }
        // Alias UK -> Wielka Brytania (flaga GB)
        ENTRIES.firstOrNull { it.iso2 == "GB" }?.let { put("UK", it) }
    }

    private val BY_POLISH_LOWER: Map<String, Entry> =
        ENTRIES.associateBy { it.polishName.lowercase() }

    // Tokeny ISO-2 wielkimi literami (np. "Proton DE", "US Free 12", "wg-DE-539").
    private val UPPER_ISO_TOKEN_REGEX = Regex("""(?<![A-Za-z])([A-Z]{2})(?![A-Za-z])""")

    // Tokeny ISO-2 małymi literami w nazwach technicznych z separatorem (np. "wg-de-539", "wg-pl-12.conf", "proton_nl_free", "us-free-5").
    private val STRUCTURED_LOWER_ISO_REGEX = Regex("""(?<![A-Za-z])([a-z]{2})(?![A-Za-z])""")

    // Dwuliterowe kody ISO, które w zdaniach mogą być zwykłymi słowami (np. "SERVER AT HOME").
    private val AMBIGUOUS_PROSE_ISO = setOf(
        "AD", "AL", "AM", "AT", "BE", "BY", "CO", "DE", "ID", "IL", "IN", "IS", "IT", "ME", "MY", "NO", "PE", "SE", "SI", "US",
    )

    private val STRUCTURED_DELIMS = setOf('-', '_', '#', '.', '/', ':')
    private val LOWER_STRUCTURED_DELIMS = setOf('-', '_', '#')
    private val VPN_PREFIX_TOKENS = setOf("wg", "proton", "protonvpn", "amnezia", "awg", "mullvad")
    private val SERVER_TIER_TOKENS = setOf("free", "plus", "core", "p2p", "tor", "udp", "tcp", "pro", "vip")
    private val FILE_EXT_REGEX = Regex("""(?i)\.(conf|wg|txt|json|pconf)$""")

    private fun isValidLowercaseAmbiguousIso(haystack: String, matchRange: IntRange): Boolean {
        val stripped = haystack.trim().replace(FILE_EXT_REGEX, "")
        // Wyodrębnij pojedynczy token bez spacji zawierający dopasowanie
        var tokStart = matchRange.first.coerceAtMost(stripped.length)
        while (tokStart > 0 && !stripped[tokStart - 1].isWhitespace()) tokStart--
        var tokEnd = (matchRange.last + 1).coerceAtMost(stripped.length)
        while (tokEnd < stripped.length && !stripped[tokEnd].isWhitespace()) tokEnd++
        val token = stripped.substring(tokStart, tokEnd)
        val parts = token.split('-', '_', '#', '.').filter { it.isNotEmpty() }
        if (parts.size < 2) return false

        // Znajdź indeks naszego dwuliterowego segmentu w obrębie tokena
        var offset = tokStart
        var partIdx = -1
        for ((i, p) in parts.withIndex()) {
            val foundAt = stripped.indexOf(p, offset)
            if (foundAt == matchRange.first && p.length == 2) {
                partIdx = i
                break
            }
            if (foundAt >= 0) offset = foundAt + p.length
        }
        if (partIdx < 0) return false

        val prev = parts.getOrNull(partIdx - 1)?.lowercase()
        val next = parts.getOrNull(partIdx + 1)?.lowercase()
        val hasServerNumber = parts.any { it.all(Char::isDigit) }
        val nextIsServerToken = next == null ||
            next.all(Char::isDigit) ||
            next in SERVER_TIER_TOKENS ||
            (next.length == 2 && BY_ISO.containsKey(next.uppercase()))

        if (!nextIsServerToken) return false
        if (hasServerNumber) return true
        return prev in VPN_PREFIX_TOKENS && next != null && next in SERVER_TIER_TOKENS
    }

    private fun isWordBoundaryMatch(textLower: String, termLower: String): Boolean {
        var idx = textLower.indexOf(termLower)
        while (idx >= 0) {
            val beforeOk = idx == 0 || !textLower[idx - 1].isLetter()
            val afterIdx = idx + termLower.length
            val afterOk = afterIdx >= textLower.length || !textLower[afterIdx].isLetter()
            if (beforeOk && afterOk) return true
            idx = textLower.indexOf(termLower, idx + 1)
        }
        return false
    }

    private fun isLikelyProseWord(haystack: String, range: IntRange, code: String): Boolean {
        if (code !in AMBIGUOUS_PROSE_ISO) return false
        val trimmed = haystack.trim()
        if (trimmed.equals(code, ignoreCase = false)) return false
        val before = haystack.getOrNull(range.first - 1)
        val after = haystack.getOrNull(range.last + 1)
        // Jeśli kod styka się z separatorem technicznym (-, _, #, ., /, :) lub cyfrą, to jest identyfikatorem serwera.
        if (before in STRUCTURED_DELIMS || after in STRUCTURED_DELIMS) return false
        if (before?.isDigit() == true || after?.isDigit() == true) return false

        // Cały napis WIELKIMI LITERAMI (np. "SERVER AT HOME", "VPN IN OFFICE") — traktuj niejednoznaczny kod jako słowo.
        val isAllCapsText = haystack.any { it.isLetter() } && haystack.none { it.isLowerCase() }
        if (isAllCapsText) return true

        // Niejednoznaczny kod w środku zdania, otoczony spacjami i literowymi słowami z obu stron (np. "Serwer AT home").
        val leftTrimmed = haystack.substring(0, range.first).trimEnd()
        val rightTrimmed = haystack.substring(range.last + 1).trimStart()
        val hasWordBefore = leftTrimmed.lastOrNull()?.isLetter() == true
        val hasWordAfter = rightTrimmed.firstOrNull()?.isLetter() == true
        if (hasWordBefore && hasWordAfter) return true

        return false
    }

    fun countryNameForIso(iso2: String): String? =
        BY_ISO[iso2.trim().uppercase()]?.polishName

    fun isoToFlagEmoji(iso2: String): String {
        val code = if (iso2.equals("UK", ignoreCase = true)) "GB" else iso2.uppercase()
        if (code.length != 2 || code.any { it !in 'A'..'Z' }) return FALLBACK_FLAG
        val first = 0x1F1E6 + (code[0].code - 'A'.code)
        val second = 0x1F1E6 + (code[1].code - 'A'.code)
        return String(Character.toChars(first)) + String(Character.toChars(second))
    }

    fun inferEntry(haystack: String): Entry? {
        if (haystack.isBlank()) return null

        // 1. Tokeny ISO-2 wielkimi literami (np. "polska-PL-267", "wg-DE-539", "Proton DE", "US Free 12", "Proton SE")
        for (m in UPPER_ISO_TOKEN_REGEX.findAll(haystack)) {
            val code = m.groupValues[1]
            if (isLikelyProseWord(haystack, m.range, code)) continue
            BY_ISO[code]?.let { return it }
        }

        // 2. Tokeny ISO-2 małymi literami przy separatorach technicznych (-, _, #):
        //    dla niejednoznacznych kodów (my, at, no, co, in, is, de, us, se...) wymagamy kontekstu serwera
        //    (numer serwera lub prefiks wg/proton + tier jak free/plus, ale nie "wg-no-logs").
        for (m in STRUCTURED_LOWER_ISO_REGEX.findAll(haystack)) {
            val before = haystack.getOrNull(m.range.first - 1)
            val after = haystack.getOrNull(m.range.last + 1)
            if (before in LOWER_STRUCTURED_DELIMS || after in LOWER_STRUCTURED_DELIMS) {
                val code = m.groupValues[1].uppercase()
                if (code in AMBIGUOUS_PROSE_ISO && !isValidLowercaseAmbiguousIso(haystack, m.range)) {
                    continue
                }
                BY_ISO[code]?.let { return it }
            }
        }

        // 3. Pełna polska nazwa kraju z zachowaniem granic słów
        val lower = haystack.lowercase()
        ENTRIES.firstOrNull { isWordBoundaryMatch(lower, it.polishName.lowercase()) }?.let { return it }

        // 4. Alias angielski / miasto z zachowaniem granic słów (np. "switzerland", "germany", "amsterdam")
        ENTRIES.firstOrNull { entry ->
            entry.aliases.any { alias ->
                alias.length >= 4 && isWordBoundaryMatch(lower, alias)
            }
        }?.let { return it }

        return null
    }

    fun inferCountry(name: String, comments: List<String> = emptyList()): String {
        val haystack = (listOf(name) + comments).joinToString(" ")
        return inferEntry(haystack)?.polishName ?: UNKNOWN_COUNTRY
    }

    fun flagForCountry(country: String, fallbackHint: String = ""): String {
        BY_POLISH_LOWER[country.trim().lowercase()]?.let { return it.flag }
        inferEntry("$country $fallbackHint")?.let { return it.flag }
        return FALLBACK_FLAG
    }
}
