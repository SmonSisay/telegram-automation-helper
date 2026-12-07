package main

import "testing"

func TestKeywordHits(t *testing.T) {
	if !keywordHits("contains_keyword", "Hello, what is your price?", "price") {
		t.Fatal("price word")
	}
	if keywordHits("contains_keyword", "The prices are high", "price") {
		t.Fatal("prices should not match price")
	}
	if !keywordHits("contains_phrase", "how much is the price list", "price list") {
		t.Fatal("phrase")
	}
	if !keywordHits("exact", "price", "price") {
		t.Fatal("exact")
	}
	if keywordHits("exact", "what is the price", "price") {
		t.Fatal("exact should miss")
	}
}

func TestPickRule(t *testing.T) {
	on := true
	off := false
	rules := []Rule{
		{ID: "price", Keywords: []string{"price", "cost"}, Response: "500", Enabled: &on, MatchType: "contains_keyword"},
		{ID: "price-phrase", Keywords: []string{"what is your price"}, Response: "specific", Enabled: &on, MatchType: "contains_phrase"},
		{ID: "off", Keywords: []string{"price"}, Response: "no", Enabled: &off, MatchType: "contains_keyword"},
	}
	if pickRule(rules, "Hello, what is your price?").ID != "price-phrase" {
		t.Fatal("most specific")
	}
	if pickRule(rules, "cost?").ID != "price" {
		t.Fatal("cost")
	}
	if pickRule(rules, "weather today") != nil {
		t.Fatal("no match")
	}
	if pickRule(rules, "PRICE").ID != "price" {
		t.Fatal("case")
	}
}

func TestEmptyKeywordsCatchAll(t *testing.T) {
	on := true
	rules := []Rule{
		{ID: "all", Keywords: []string{}, Response: "hi", Enabled: &on},
		{ID: "price", Keywords: []string{"price"}, Response: "500", Enabled: &on, MatchType: "contains_keyword"},
	}
	if pickRule(rules, "weather").ID != "all" {
		t.Fatal("catch-all")
	}
	if pickRule(rules, "what is the price").ID != "price" {
		t.Fatal("keyword still wins")
	}
}

func TestCooldown(t *testing.T) {
	st := &AppState{LastSent: map[string]int64{}}
	markSent(st, 1, "price")
	if !inCooldown(st, 1, "price") {
		t.Fatal("just sent")
	}
	st2 := &AppState{LastSent: map[string]int64{}}
	if inCooldown(st2, 1, "price") {
		t.Fatal("empty")
	}
}
