package model

import "testing"

func TestSettingsNormalizeRejectsCSSInjection(t *testing.T) {
	cfg := DefaultSettings()
	cfg.ArticleWidths["1"] = `900px; background: url(https://evil.example/x)`
	cfg.ArticleWidths["2"] = `800px`
	cfg.ArticleFontFamily = `Arial; } body { display: none`
	cfg.RemoveTags["script"] = false
	cfg.RemoveTags["object"] = false
	cfg.RemoveTags["applet"] = false

	cfg.Normalize()

	if cfg.ArticleWidths["1"] != "950px" {
		t.Fatalf("expected malicious width to reset to default 950px, got %q", cfg.ArticleWidths["1"])
	}
	if cfg.ArticleWidths["2"] != "800px" {
		t.Fatalf("expected valid width 800px to be preserved, got %q", cfg.ArticleWidths["2"])
	}
	if cfg.ArticleFontFamily == `Arial; } body { display: none` {
		t.Fatalf("expected malicious font-family to be rejected")
	}
	if !cfg.RemoveTags["script"] || !cfg.RemoveTags["object"] || !cfg.RemoveTags["applet"] {
		t.Fatalf("expected script/object/applet strip invariants to hold")
	}
}
