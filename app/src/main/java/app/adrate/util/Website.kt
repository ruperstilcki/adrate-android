package app.adrate.util

/** The advertiser's website (SPEC §5): the same rules as web/src/lib/website.ts and the SQL check on ads.website_url. */
object Website {
    const val MAX_LENGTH = 500

    /** The SQL check: https, a host with a dot, no "user@" part (https://bank.com@evil.example opens evil.example). */
    private val VALID = Regex("""^https://[^\s/?#@:]+\.[^\s/?#@:]+(:\d{1,5})?([/?#]\S*)?$""")
    private val SCHEME = Regex("""^([a-zA-Z][a-zA-Z\d+.-]*)://""")

    sealed interface Parsed {
        /** Blank: the ad has no website. */
        data object None : Parsed
        data class Valid(val url: String) : Parsed
        data object Invalid : Parsed
    }

    /** "Example.com/offer" becomes "https://example.com/offer" and http becomes https, as it is saved. */
    fun parse(input: String): Parsed {
        val text = input.trim()
        if (text.isEmpty()) return Parsed.None
        val scheme = SCHEME.find(text)
        val rest = when {
            scheme == null -> text
            scheme.groupValues[1].lowercase() in setOf("http", "https") -> text.substring(scheme.value.length)
            else -> return Parsed.Invalid
        }
        val end = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }
        val host = if (end < 0) rest else rest.substring(0, end)
        val url = "https://" + host.lowercase() + (if (end < 0) "" else rest.substring(end))
        return if (url.length <= MAX_LENGTH && VALID.matches(url)) Parsed.Valid(url) else Parsed.Invalid
    }

    /** For the button: "https://www.example.com/offer" → "example.com". */
    fun host(url: String): String =
        url.replaceFirst(Regex("^https?://", RegexOption.IGNORE_CASE), "")
            .split('/', '?', '#', ':').first()
            .removePrefix("www.").removePrefix("WWW.")
}
