package app.adrate.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JSON shapes as the SQL functions return them (see supabase/migrations). */
class ModelsDecodingTest {
    // Same settings as Backend.createClient.
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

    @Test fun `my_status`() {
        val s = json.decodeFromString<MyStatus>(
            """{"user_id":"u1","display_name":"Ana","avatar_url":null,"role":"admin","banned":false,"terms_ok":true,
               "terms_version":1,"balance":120,"lifetime_earned":340,"rated_today":3,"daily_cap":30,"ratings_total":34,
               "pause_ends_at":"2026-12-04T18:30:00.123456+00:00","min_app_version":0,"new_field":1}""",
        )
        assertTrue(s.isAdmin)
        assertEquals(120L, s.balance)
        assertEquals(1_796_409_000_123L, s.pauseEndsAtMs)
    }

    @Test fun `feed row with pending view`() {
        val ads = json.decodeFromString<List<FeedAd>>(
            """[{"id":"a1","title":"T","brand":"B","category":"food","description":null,"thumbnail_path":"a1/thumb.jpg",
               "video_path":"a1/video.mp4","duration_ms":30000,"points_reward":10,"pending_view_id":"v1",
               "created_at":"2026-12-01T10:00:00+00:00"}]""",
        )
        assertEquals("v1", ads.single().pendingViewId)
        assertNull(ads.single().description)
    }

    @Test fun `website in the summary, my ratings and the admin details`() {
        val s = json.decodeFromString<AdSummary>(
            """{"ratings":1,"avg_stars":4,"like_ratio":1,"histogram":[0,0,0,1,0],"website_url":"https://example.com"}""",
        )
        assertEquals("https://example.com", s.websiteUrl)
        // A server without the website column (before the migration) still decodes.
        assertNull(json.decodeFromString<AdSummary>("""{"ratings":0,"avg_stars":0,"like_ratio":0,"histogram":[0,0,0,0,0]}""").websiteUrl)
        val r = json.decodeFromString<MyRating>(
            """{"rating_id":"r1","ad_id":"a1","title":"T","brand":"B","thumbnail_path":"a1/thumb.jpg","stars":4,"liked":true,
               "tags":[],"reason":null,"points_awarded":10,"created_at":"2026-12-06T10:00:00+00:00","website_url":null}""",
        )
        assertNull(r.websiteUrl)
        assertEquals(3, json.decodeFromString<AdDetails>("""{"site_visits":3}""").siteVisits)
    }

    @Test fun `summary numbers may come as integers`() {
        val s = json.decodeFromString<AdSummary>("""{"ratings":0,"avg_stars":0,"like_ratio":0,"histogram":[0,0,0,0,0]}""")
        assertEquals(0.0, s.avgStars, 0.0)
        assertEquals(5, s.histogram.size)
    }

    @Test fun `admin details with empty objects`() {
        val d = json.decodeFromString<AdDetails>(
            """{"summary":{"ratings":2,"avg_stars":4.50,"like_ratio":0.500,"histogram":[0,0,0,1,1]},
               "views":{"started":5,"completed":3,"abandoned":1},"tags":{"funny":2},
               "age_bands":{"25-34":{"ratings":2,"avg_stars":4.5}},"genders":{},"reasons":[]}""",
        )
        assertEquals(4.5, d.summary.avgStars, 1e-9)
        assertEquals(2, d.tags["funny"])
        assertEquals(2, d.ageBands["25-34"]?.ratings)
        assertTrue(d.genders.isEmpty())
    }

    @Test fun `comments`() {
        val c = json.decodeFromString<List<Comment>>(
            """[{"id":"c1","parent_id":null,"user_id":"u1","display_name":"Ana","avatar_url":null,"stars":4,"liked":true,
               "body":"Good","like_count":2,"reply_count":0,"liked_by_me":false,"is_mine":true,"created_at":"2026-12-01T10:00:00Z"}]""",
        ).single()
        assertNull(c.parentId)
        assertTrue(c.isMine)
        assertFalse(c.likedByMe)
    }

    @Test fun `rating result`() {
        val r = json.decodeFromString<SubmitRatingResult>(
            """{"rating_id":"r1","points_awarded":10,"balance":130,"cap_reached":false}""",
        )
        assertEquals(10, r.pointsAwarded)
        assertEquals(130L, r.balance)
    }

    @Test fun `app config round trip keeps every column`() {
        val text = json.encodeToString(AppConfig.serializer(), AppConfig())
        for (key in listOf("admob_enabled", "interstitial_every_n", "pause_price_1h", "daily_rating_cap", "terms_version")) {
            assertTrue(key, key in text)
        }
        assertFalse(AppConfig().pauseAvailable)
        assertTrue(AppConfig(admobEnabled = true, pauseEnabled = true).pauseAvailable)
    }
}
