package main

import (
	"regexp"
	"strings"
)

func matchType(rule Rule) string {
	t := strings.ToLower(strings.TrimSpace(rule.MatchType))
	if t == "" || t == "contains" {
		return "contains_keyword"
	}
	return t
}

func keywordHits(kind, text, keyword string) bool {
	if keyword == "" {
		return false
	}
	t := strings.ToLower(text)
	k := strings.ToLower(keyword)
	switch kind {
	case "exact":
		return strings.TrimSpace(t) == k
	case "contains_phrase":
		return strings.Contains(t, k)
	case "contains_keyword":
		re := regexp.MustCompile(`(?i)(?:^|\W)` + regexp.QuoteMeta(k) + `(?:\W|$)`)
		return re.MatchString(text)
	default:
		return false
	}
}

func hasKeywords(rule Rule) bool {
	for _, keyword := range rule.Keywords {
		if strings.TrimSpace(keyword) != "" {
			return true
		}
	}
	return false
}

func bestKeywordLength(rule Rule, text string) int {
	kind := matchType(rule)
	best := 0
	for _, keyword := range rule.Keywords {
		if keywordHits(kind, text, keyword) && len(keyword) > best {
			best = len(keyword)
		}
	}
	return best
}

func pickRule(rules []Rule, text string) *Rule {
	if text == "" {
		return nil
	}
	var winner *Rule
	score := -1
	for i := range rules {
		rule := &rules[i]
		if !rule.isOn() {
			continue
		}
		var s int
		if !hasKeywords(*rule) {
			s = 0
		} else {
			n := bestKeywordLength(*rule, text)
			if n == 0 {
				continue
			}
			s = n
			kind := matchType(*rule)
			if kind == "exact" {
				s += 1000
			} else if kind == "contains_phrase" {
				s += 10
			}
		}
		if s > score {
			score = s
			winner = rule
		}
	}
	return winner
}

