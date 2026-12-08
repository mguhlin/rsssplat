//go:build linux

package speech

import (
	"math"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

func until(t *testing.T, condition func() bool) {
	t.Helper()
	for limit := time.Now().Add(3 * time.Second); time.Now().Before(limit); {
		if condition() {
			return
		}
		time.Sleep(10 * time.Millisecond)
	}
	t.Fatal("speech state did not settle")
}
func TestInstalledEngineLifecycle(t *testing.T) {
	dir := t.TempDir()
	script := filepath.Join(dir, "espeak-ng")
	capture := filepath.Join(dir, "input")
	// Synthetic executable proves stdin/data separation, pause/resume, replacement and exit handling.
	if err := os.WriteFile(script, []byte("#!/bin/sh\n/bin/cat > '"+capture+"'\nexec /bin/sleep 20\n"), 0700); err != nil {
		t.Fatal(err)
	}
	t.Setenv("PATH", dir)
	var p Player
	defer p.Stop()
	text := "Unicode العربية 中文; $(never-run) `never-run` <markup>"
	if err := p.Start(1, text, 1); err != nil {
		t.Fatal(err)
	}
	until(t, func() bool { data, _ := os.ReadFile(capture); return string(data) == text })
	if err := p.Pause(true); err != nil {
		t.Fatal(err)
	}
	if !p.State().Paused {
		t.Fatal("not paused")
	}
	if err := p.Pause(false); err != nil {
		t.Fatal(err)
	}
	if p.State().Paused {
		t.Fatal("not resumed")
	}
	if err := p.Start(2, "replacement", 1.5); err != nil {
		t.Fatal(err)
	}
	time.Sleep(30 * time.Millisecond)
	if p.State().ArticleID != 2 || !p.State().Active {
		t.Fatal("old completion changed replacement")
	}
	p.Stop()
	if p.State().Active || p.State().ArticleID != 0 {
		t.Fatal("not stopped")
	}
	os.WriteFile(script, []byte("#!/bin/sh\nexit 0\n"), 0700)
	if err := p.Start(3, "done", 1); err != nil {
		t.Fatal(err)
	}
	until(t, func() bool { return !p.State().Active })
	if p.State().Error != "" {
		t.Fatal(p.State())
	}
	os.WriteFile(script, []byte("#!/bin/sh\nexit 1\n"), 0700)
	if err := p.Start(4, "failure", 1); err != nil {
		t.Fatal(err)
	}
	until(t, func() bool { return !p.State().Active })
	if p.State().Error == "" {
		t.Fatal("missing engine failure")
	}
}
func TestSpeechValidationAndMissingEngine(t *testing.T) {
	var p Player
	for _, rate := range []float64{math.NaN(), math.Inf(1), 0, 3} {
		if p.Start(1, "text", rate) == nil {
			t.Fatal("invalid rate accepted")
		}
	}
	if p.Start(1, strings.Repeat("x", 1024*1024+1), 1) == nil {
		t.Fatal("oversize accepted")
	}
	if p.Start(1, " ", 1) == nil {
		t.Fatal("empty accepted")
	}
	t.Setenv("PATH", t.TempDir())
	if err := p.Start(1, "text", 1); err == nil || !strings.Contains(err.Error(), "espeak-ng") {
		t.Fatal("missing actionable engine error", err)
	}
}
