package app.adrate.util

import app.adrate.util.Website.Parsed
import org.junit.Assert.assertEquals
import org.junit.Test

class WebsiteTest {
    @Test fun `adds https and lowercases the host only`() {
        assertEquals(Parsed.Valid("https://example.com/Summer?Ref=AdRate"), Website.parse("  Example.com/Summer?Ref=AdRate "))
        assertEquals(Parsed.Valid("https://shop.example.co.uk:8443/a#b"), Website.parse("https://shop.example.co.uk:8443/a#b"))
    }

    @Test fun `http becomes https`() {
        assertEquals(Parsed.Valid("https://example.com"), Website.parse("http://example.com"))
    }

    @Test fun `blank means no website`() {
        assertEquals(Parsed.None, Website.parse("   "))
    }

    @Test fun `refuses what is not a public https address`() {
        listOf(
            "ftp://example.com", "javascript:alert(1)", "mailto:ana@example.com", "localhost", "https://localhost",
            "https://bank.com@evil.example", "example .com", "https://", ".com", "https://example.com/" + "a".repeat(500),
        ).forEach { assertEquals(it, Parsed.Invalid, Website.parse(it)) }
    }

    @Test fun `host without www`() {
        assertEquals("example.com", Website.host("https://www.example.com/offer?x=1"))
        assertEquals("shop.example.com", Website.host("https://shop.example.com:8443"))
    }
}
