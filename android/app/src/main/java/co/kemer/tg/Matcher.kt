package co.kemer.tg

data class Rule(
    val id: String,
    val name: String = "",
    val keywords: List<String>,
    val response: String,
    val enabled: Boolean = true,
    val matchType: String = "contains_keyword"
)

data class RulesDoc(
    var paused: Boolean = false,
    var rules: MutableList<Rule> = mutableListOf()
)

object Matcher {
    fun matchType(rule: Rule): String {
        val t = rule.matchType.trim().lowercase()
        return if (t.isEmpty() || t == "contains") "contains_keyword" else t
    }

    fun hasKeywords(rule: Rule): Boolean =
        rule.keywords.any { it.trim().isNotEmpty() }

    fun keywordHits(kind: String, text: String, keyword: String): Boolean {
        if (keyword.isEmpty()) return false
        val t = text.lowercase()
        val k = keyword.lowercase()
        return when (kind) {
            "exact" -> t.trim() == k
            "contains_phrase" -> t.contains(k)
            "contains_keyword" -> Regex("(?:^|\\W)" + Regex.escape(k) + "(?:\\W|$)", RegexOption.IGNORE_CASE).containsMatchIn(text)
            else -> false
        }
    }

    fun bestKeywordLength(rule: Rule, text: String): Int {
        val kind = matchType(rule)
        var best = 0
        for (keyword in rule.keywords) {
            if (keywordHits(kind, text, keyword) && keyword.length > best) best = keyword.length
        }
        return best
    }

    fun pickRule(rules: List<Rule>, text: String): Rule? {
        if (text.isEmpty()) return null
        var winner: Rule? = null
        var score = -1
        for (rule in rules) {
            if (!rule.enabled) continue
            val s: Int
            if (!hasKeywords(rule)) {
                s = 0
            } else {
                val n = bestKeywordLength(rule, text)
                if (n == 0) continue
                s = n + when (matchType(rule)) {
                    "exact" -> 1000
                    "contains_phrase" -> 10
                    else -> 0
                }
            }
            if (s > score) {
                score = s
                winner = rule
            }
        }
        return winner
    }
}
