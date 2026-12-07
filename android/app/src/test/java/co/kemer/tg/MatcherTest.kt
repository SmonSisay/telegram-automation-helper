package co.kemer.tg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class MatcherTest {
    @Test
    fun keywordHits() {
        assertTrue(Matcher.keywordHits("contains_keyword", "Hello, what is your price?", "price"))
        assertFalse(Matcher.keywordHits("contains_keyword", "The prices are high", "price"))
        assertTrue(Matcher.keywordHits("contains_phrase", "how much is the price list", "price list"))
        assertTrue(Matcher.keywordHits("exact", "price", "price"))
        assertFalse(Matcher.keywordHits("exact", "what is the price", "price"))
    }

    @Test
    fun pickRulePrefersPhrase() {
        val rules = listOf(
            Rule("price", keywords = listOf("price", "cost"), response = "500", matchType = "contains_keyword"),
            Rule("price-phrase", keywords = listOf("what is your price"), response = "specific", matchType = "contains_phrase"),
            Rule("off", keywords = listOf("price"), response = "no", enabled = false)
        )
        assertEquals("price-phrase", Matcher.pickRule(rules, "Hello, what is your price?")?.id)
        assertEquals("price", Matcher.pickRule(rules, "cost?")?.id)
        assertNull(Matcher.pickRule(rules, "weather today"))
        assertEquals("price", Matcher.pickRule(rules, "PRICE")?.id)
    }

    @Test
    fun emptyKeywordsCatchAll() {
        val rules = listOf(
            Rule("all", keywords = listOf(), response = "hi"),
            Rule("price", keywords = listOf("price"), response = "500")
        )
        assertEquals("all", Matcher.pickRule(rules, "weather")?.id)
        assertEquals("price", Matcher.pickRule(rules, "what is the price")?.id)
    }
}
