package app

import (
	"context"
	"os"
	"path/filepath"
	"rsssplat/internal/core/model"
	"rsssplat/internal/core/syncfile"
	"rsssplat/internal/storage/sqlite"
	"testing"
)

func TestSharedFileAuthorityAndRecovery(t *testing.T) {
	store, e := sqlite.Open(t.TempDir())
	if e != nil {
		t.Fatal(e)
	}
	defer store.Close()
	svc := &Service{store: store}
	dir := t.TempDir()
	path := filepath.Join(dir, "reading.json")
	// An off connection has no shared-file side effects.
	if info, e := svc.CloudSyncNow(); e != nil || info.Enabled {
		t.Fatalf("off sync: %+v %v", info, e)
	}
	feed, e := store.CreateFeed(context.Background(), model.Feed{Title: "Fixture", FeedURL: "https://example.org/rss"})
	if e != nil {
		t.Fatal(e)
	}
	_, _, e = store.UpsertArticle(context.Background(), model.Article{FeedID: feed.ID, GUID: "g", Title: "Item", URL: "https://example.org/a", ContentHTML: "private body"})
	if e != nil {
		t.Fatal(e)
	}
	invalid := []byte("<opml><body/></opml>")
	if e = os.WriteFile(path, invalid, 0600); e != nil {
		t.Fatal(e)
	}
	if e = svc.cloudFile(path, true, 0); e == nil {
		t.Fatal("unrelated OPML overwritten")
	}
	got, _ := os.ReadFile(path)
	if string(got) != string(invalid) {
		t.Fatal("invalid source changed")
	}
	outside := filepath.Join(t.TempDir(), "outside.json")
	empty, _ := syncfile.Encode(syncfile.Empty())
	os.WriteFile(outside, empty, 0600)
	os.Remove(path)
	if e = os.Symlink(outside, path); e != nil {
		t.Fatal(e)
	}
	if e = svc.cloudFile(path, false, 0); e == nil {
		t.Fatal("symlink accepted")
	}
	got, _ = os.ReadFile(outside)
	if string(got) != string(empty) {
		t.Fatal("symlink target changed")
	}
	os.Remove(path)
	if e = svc.cloudFile(path, true, 0); e != nil {
		t.Fatal(e)
	}
	got, _ = os.ReadFile(path)
	d, e := syncfile.Decode(got)
	if e != nil || len(d.Records) != 2 {
		t.Fatalf("create shared metadata: %v %+v", e, d)
	}
	svc.cloudEpoch.Add(1)
	before := string(got)
	if e = svc.cloudFile(path, false, 0); e == nil {
		t.Fatal("disconnected worker committed")
	}
	got, _ = os.ReadFile(path)
	if string(got) != before {
		t.Fatal("cancelled file changed")
	}
}

func TestLegacySyncUpgradeKeepsBackupAndRefusesBackupFailure(t *testing.T) {
	store, e := sqlite.Open(t.TempDir())
	if e != nil {
		t.Fatal(e)
	}
	defer store.Close()
	data := []byte(`{"format":"rsssplat-sync/v1","records":[]}`)
	dir := t.TempDir()
	path := filepath.Join(dir, "shared.json")
	if e = os.WriteFile(path, data, 0600); e != nil {
		t.Fatal(e)
	}
	svc := &Service{store: store, dataDir: t.TempDir()}
	if e = svc.cloudFile(path, false, 0); e != nil {
		t.Fatal(e)
	}
	files, e := filepath.Glob(filepath.Join(svc.dataDir, "backups", "sync-v1-*.json"))
	if e != nil || len(files) != 1 {
		t.Fatal("missing migration backup", files, e)
	}
	saved, _ := os.ReadFile(files[0])
	if string(saved) != string(data) {
		t.Fatal("backup differs")
	}
	upgraded, _ := os.ReadFile(path)
	if syncfile.IsLegacy(upgraded) {
		t.Fatal("shared file was not upgraded")
	}
	if _, e = syncfile.Decode(upgraded); e != nil {
		t.Fatal(e)
	}
	if e = os.WriteFile(path, data, 0600); e != nil {
		t.Fatal(e)
	}
	blocked := filepath.Join(t.TempDir(), "not-a-directory")
	if e = os.WriteFile(blocked, []byte("sentinel"), 0600); e != nil {
		t.Fatal(e)
	}
	svc.dataDir = blocked
	if e = svc.cloudFile(path, false, 0); e == nil {
		t.Fatal("upgrade continued without recovery backup")
	}
	actual, _ := os.ReadFile(path)
	if string(actual) != string(data) {
		t.Fatal("backup failure changed shared bytes")
	}
}
