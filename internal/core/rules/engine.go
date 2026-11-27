package rules

import (
	"fmt"
	"regexp"
	"strconv"
	"strings"

	"rsssplat/internal/core/model"
)

// EvalContext provides article + parent feed/folder context for rule evaluation.
type EvalContext struct {
	Article  model.Article
	FolderID int64
}

// EvalResult captures all effects produced by matching rules on one article.
type EvalResult struct {
	AddTags        []string
	Star           bool
	MarkRead       bool
	Delete         bool
	Notify         bool
	PlaySound      bool
	MatchedRuleIDs []int64
	NotifyRuleName string
}

// Validate checks a rule's conditions and actions before saving.
func Validate(r model.Rule) error {
	if strings.TrimSpace(r.Name) == "" {
		return fmt.Errorf("rule name is required")
	}
	if r.MatchMode != "all" && r.MatchMode != "any" {
		return fmt.Errorf("invalid match mode %q", r.MatchMode)
	}
	if len(r.Conditions) == 0 {
		return fmt.Errorf("rule must have at least one condition")
	}
	if len(r.Actions) == 0 {
		return fmt.Errorf("rule must have at least one action")
	}
	for i, c := range r.Conditions {
		switch c.Field {
		case "feed_id", "folder_id", "title", "content", "author", "url":
		default:
			return fmt.Errorf("condition %d: unknown field %q", i+1, c.Field)
		}
		switch c.Operator {
		case "contains", "not_contains", "equals", "regex":
		default:
			return fmt.Errorf("condition %d: unknown operator %q", i+1, c.Operator)
		}
		if c.Operator == "regex" {
			if len(c.Value) > 512 {
				return fmt.Errorf("condition %d: regex pattern too long", i+1)
			}
			pat := c.Value
			if !c.CaseSensitive {
				pat = "(?i)" + pat
			}
			if _, err := regexp.Compile(pat); err != nil {
				return fmt.Errorf("condition %d: invalid regex: %w", i+1, err)
			}
		}
	}
	for i, a := range r.Actions {
		switch a.Type {
		case "add_tag":
			if strings.TrimSpace(a.Value) == "" {
				return fmt.Errorf("action %d: tag name is required", i+1)
			}
		case "star", "mark_read", "delete", "notify", "sound":
		default:
			return fmt.Errorf("action %d: unknown action %q", i+1, a.Type)
		}
	}
	return nil
}

// Evaluate applies all enabled rules in priority order to ctx.
func Evaluate(ruleList []model.Rule, ctx EvalContext) EvalResult {
	var res EvalResult
	tagSeen := make(map[string]bool)

	for _, r := range ruleList {
		if !r.Enabled || len(r.Conditions) == 0 {
			continue
		}
		if !matchesRule(r, ctx) {
			continue
		}
		res.MatchedRuleIDs = append(res.MatchedRuleIDs, r.ID)
		for _, a := range r.Actions {
			switch a.Type {
			case "add_tag":
				tag := strings.TrimSpace(a.Value)
				if tag != "" && !tagSeen[strings.ToLower(tag)] {
					tagSeen[strings.ToLower(tag)] = true
					res.AddTags = append(res.AddTags, tag)
				}
			case "star":
				res.Star = true
			case "mark_read":
				res.MarkRead = true
			case "delete":
				res.Delete = true
			case "notify":
				res.Notify = true
				if res.NotifyRuleName == "" {
					res.NotifyRuleName = r.Name
				}
			case "sound":
				res.PlaySound = true
			}
		}
	}
	return res
}

func matchesRule(r model.Rule, ctx EvalContext) bool {
	matchAll := r.MatchMode != "any"
	for _, c := range r.Conditions {
		ok := matchesCondition(c, ctx)
		if matchAll && !ok {
			return false
		}
		if !matchAll && ok {
			return true
		}
	}
	return matchAll
}

func matchesCondition(c model.RuleCondition, ctx EvalContext) bool {
	var target string
	switch c.Field {
	case "feed_id":
		target = strconv.FormatInt(ctx.Article.FeedID, 10)
	case "folder_id":
		target = strconv.FormatInt(ctx.FolderID, 10)
	case "title":
		target = ctx.Article.Title
	case "content":
		target = ctx.Article.ContentHTML + "\n" + ctx.Article.Summary
	case "author":
		target = ctx.Article.Author
	case "url":
		target = ctx.Article.URL
	default:
		return false
	}

	val := c.Value
	if !c.CaseSensitive && c.Operator != "regex" {
		target = strings.ToLower(target)
		val = strings.ToLower(val)
	}

	switch c.Operator {
	case "contains":
		return strings.Contains(target, val)
	case "not_contains":
		return !strings.Contains(target, val)
	case "equals":
		return strings.TrimSpace(target) == strings.TrimSpace(val)
	case "regex":
		pat := val
		if !c.CaseSensitive {
			pat = "(?i)" + pat
		}
		re, err := regexp.Compile(pat)
		if err != nil {
			return false
		}
		return re.MatchString(target)
	default:
		return false
	}
}
