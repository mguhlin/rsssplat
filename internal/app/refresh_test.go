package app

import (
	"rsssplat/internal/core/model"
	"testing"
	"time"
)

func TestAutomaticRefreshTimingAndNetwork(t *testing.T) {
	cfg := model.DefaultSettings()
	cfg.AutoRefreshWiFiOnly = true
	last := time.Now()
	calls := 0
	wifi := func() bool { calls++; return true }
	if automaticRefreshDue(cfg, last, last.Add(59*time.Minute), wifi) || calls != 0 {
		t.Fatal("hourly refresh ran early or checked network unnecessarily")
	}
	if !automaticRefreshDue(cfg, last, last.Add(time.Hour), wifi) {
		t.Fatal("hourly Wi-Fi refresh did not become due")
	}
	if automaticRefreshDue(cfg, last, last.Add(2*time.Hour), func() bool { return false }) {
		t.Fatal("refresh ran on a non-Wi-Fi/unknown connection")
	}
	cfg.DisableAutoScan = true
	if automaticRefreshDue(cfg, last, last.Add(2*time.Hour), wifi) {
		t.Fatal("paused schedule ran")
	}
	cfg.DisableAutoScan = false
	cfg.AutoRefreshWiFiOnly = false
	if !automaticRefreshDue(cfg, last, last.Add(2*time.Hour), func() bool { t.Fatal("unrestricted refresh checked Wi-Fi"); return false }) {
		t.Fatal("unrestricted schedule skipped")
	}
}

func TestAutomaticRefreshDoesNotCancelActiveManualRefresh(t *testing.T) {
	cancelled := false
	s := &Service{syncCancel: func() { cancelled = true }}
	summary := s.runSyncMode(nil, true)
	if cancelled || !summary.Cancelled || s.syncCancel == nil {
		t.Fatal("automatic refresh interrupted active work")
	}
	s.CancelSync()
	if !cancelled {
		t.Fatal("manual cancellation no longer works")
	}
}
