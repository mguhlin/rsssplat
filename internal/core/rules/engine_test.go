package rules

import (
	"testing"

	"rsssplat/internal/core/model"
)

func TestValidateAndEvaluateRules(t *testing.T) {
	r := model.Rule{
		ID:        1,
		Name:      "Education AI Alert",
		Enabled:   true,
		MatchMode: "all",
		Conditions: []model.RuleCondition{
			{Field: "title", Operator: "contains", Value: "AI"},
			{Field: "author", Operator: "regex", Value: "^Miguel"},
		},
		Actions: []model.RuleAction{
			{Type: "add_tag", Value: "AI-Edu"},
			{Type: "star"},
			{Type: "notify"},
			{Type: "sound"},
		},
	}
	if err := Validate(r); err != nil {
		t.Fatalf("expected valid rule, got %v", err)
	}

	ctx := EvalContext{
		FolderID: 3,
		Article: model.Article{
			FeedID:  10,
			Title:   "AI Voice Notes for Teachers",
			Author:  "Miguel Guhlin",
			Summary: "Practical tips",
		},
	}
	res := Evaluate([]model.Rule{r}, ctx)
	if !res.Star || !res.Notify || !res.PlaySound {
		t.Fatalf("expected star/notify/sound actions, got %+v", res)
	}
	if len(res.AddTags) != 1 || res.AddTags[0] != "AI-Edu" {
		t.Fatalf("expected AI-Edu tag, got %v", res.AddTags)
	}

	// Non-matching article
	ctx.Article.Author = "Someone Else"
	res2 := Evaluate([]model.Rule{r}, ctx)
	if len(res2.MatchedRuleIDs) != 0 {
		t.Fatalf("expected no match, got %+v", res2)
	}

	// Invalid regex rejected
	bad := r
	bad.Conditions = []model.RuleCondition{{Field: "title", Operator: "regex", Value: "[unclosed"}}
	if err := Validate(bad); err == nil {
		t.Fatalf("expected invalid regex to fail validation")
	}
}
