package com.paranoidtv.app.privacy

/**
 * Redakcja wrażliwych danych (klucze prywatne, hasła, UUID, adresy URI)
 * przed umieszczeniem wpisu w buforze logów RAM.
 */
object LogPrivacy {
    private val keyPattern = Regex("""(?i)(PrivateKey|PresharedKey|password|private_key|pre_shared_key)\s*[:=]\s*["']?[^\s"',}]+["']?""")
    private val uuidPattern = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")
    private val uriSecretPattern = Regex("""(vless|hy2|hysteria2|ss|paranoids?)://\S+""", RegexOption.IGNORE_CASE)

    fun redact(text: String?): String {
        if (text.isNullOrBlank()) return ""
        return text
            .replace(uriSecretPattern) { "${it.groupValues[1]}://<redacted>" }
            .replace(keyPattern) { "${it.groupValues[1]}=<redacted>" }
            .replace(uuidPattern, "<uuid>")
    }
}
