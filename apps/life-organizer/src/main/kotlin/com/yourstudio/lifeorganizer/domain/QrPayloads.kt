package com.yourstudio.lifeorganizer.domain

/** Builds the text encoded in a QR code for each type, using the formats phone cameras understand. */
object QrPayloads {
    enum class WifiSecurity(val code: String, val label: String) { WPA("WPA", "WPA/WPA2/WPA3"), WEP("WEP", "WEP"), None("nopass", "None (open)") }

    /** Escapes \ ; , : " as the Wi-Fi/MeCard format requires. */
    private fun esc(s: String) = s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace(":", "\\:").replace("\"", "\\\"")

    fun wifi(ssid: String, password: String, security: WifiSecurity, hidden: Boolean): String =
        "WIFI:T:${security.code};S:${esc(ssid)};" + (if (security != WifiSecurity.None) "P:${esc(password)};" else "") + (if (hidden) "H:true;" else "") + ";"

    fun contact(name: String, phone: String, email: String, org: String): String = buildString {
        append("BEGIN:VCARD\nVERSION:3.0\n")
        append("FN:${vEsc(name)}\n")
        if (org.isNotBlank()) append("ORG:${vEsc(org)}\n")
        if (phone.isNotBlank()) append("TEL:${phone.trim()}\n")
        if (email.isNotBlank()) append("EMAIL:${email.trim()}\n")
        append("END:VCARD")
    }
    private fun vEsc(s: String) = s.trim().replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;").replace("\n", "\\n")

    fun email(to: String, subject: String, body: String): String {
        val q = listOfNotNull(subject.takeIf { it.isNotBlank() }?.let { "subject=" + enc(it) }, body.takeIf { it.isNotBlank() }?.let { "body=" + enc(it) })
        return "mailto:${to.trim()}" + if (q.isEmpty()) "" else "?" + q.joinToString("&")
    }
    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    fun phone(number: String) = "tel:" + number.filter { it.isDigit() || it == '+' }

    /** Adds https:// when the user typed a bare domain. */
    fun url(input: String): String {
        val t = input.trim()
        return if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(t)) t else "https://$t"
    }

    fun isValidEmail(s: String) = Regex("""^[^@\s]+@[^@\s]+\.[^@\s]+$""").matches(s.trim())
    fun isValidUrl(s: String) = runCatching { java.net.URI(url(s)).let { it.host != null && it.host.contains('.') } }.getOrDefault(false)
}

/** What a scanned code contains, so the result screen can offer the right action. */
sealed interface ScannedContent {
    val raw: String
    data class Url(override val raw: String) : ScannedContent
    data class Wifi(override val raw: String, val ssid: String, val password: String, val security: String, val hidden: Boolean) : ScannedContent
    data class Email(override val raw: String, val address: String) : ScannedContent
    data class Phone(override val raw: String, val number: String) : ScannedContent
    data class Contact(override val raw: String, val name: String) : ScannedContent
    data class Text(override val raw: String) : ScannedContent

    val kind: String get() = when (this) { is Url -> "URL"; is Wifi -> "Wi-Fi"; is Email -> "Email"; is Phone -> "Phone"; is Contact -> "Contact"; is Text -> "Text" }

    companion object {
        fun parse(raw: String): ScannedContent {
            val t = raw.trim()
            return when {
                t.startsWith("WIFI:", true) -> parseWifi(t)
                t.startsWith("mailto:", true) -> Email(t, t.substring(7).substringBefore('?'))
                t.startsWith("MATMSG:", true) -> Email(t, Regex("TO:([^;]*)").find(t)?.groupValues?.get(1).orEmpty())
                t.startsWith("tel:", true) -> Phone(t, t.substring(4))
                t.startsWith("BEGIN:VCARD", true) -> Contact(t, Regex("(?m)^FN:(.*)$").find(t)?.groupValues?.get(1)?.trim().orEmpty())
                t.startsWith("MECARD:", true) -> Contact(t, Regex("N:([^;]*)").find(t)?.groupValues?.get(1).orEmpty())
                Regex("^https?://\\S+$", RegexOption.IGNORE_CASE).matches(t) -> Url(t)
                else -> Text(raw)
            }
        }

        /** Splits on unescaped ';' and reads T/S/P/H fields. */
        private fun parseWifi(t: String): Wifi {
            val fields = mutableMapOf<String, String>()
            val body = t.substring(5)
            val sb = StringBuilder(); var i = 0
            fun flush() { val f = sb.toString(); sb.clear(); val k = f.substringBefore(':', ""); if (k.isNotEmpty()) fields[k.uppercase()] = f.substringAfter(':') }
            while (i < body.length) {
                val c = body[i]
                when {
                    c == '\\' && i + 1 < body.length -> { sb.append(body[i + 1]); i += 2; continue }
                    c == ';' -> flush()
                    else -> sb.append(c)
                }
                i++
            }
            flush()
            return Wifi(t, fields["S"].orEmpty(), fields["P"].orEmpty(), fields["T"].orEmpty().ifEmpty { "nopass" }, fields["H"].equals("true", true))
        }
    }
}
