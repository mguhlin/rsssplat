package app

import (
	"bytes"
	"image"
	"image/color"
	"image/png"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"rsssplat/internal/core/feed"
	"rsssplat/internal/storage/mediacache"
	"rsssplat/internal/storage/sqlite"
)

func TestMediaHandlerConfinementAndHeaders(t *testing.T) {
	dir := t.TempDir()
	cache, err := mediacache.New(dir)
	if err != nil {
		t.Fatal(err)
	}
	img := image.NewRGBA(image.Rect(0, 0, 2, 2))
	img.Set(0, 0, color.RGBA{10, 20, 30, 255})
	var buf bytes.Buffer
	_ = png.Encode(&buf, img)
	fn, err := cache.PutBytes(buf.Bytes())
	if err != nil {
		t.Fatal(err)
	}

	h := NewMediaHandler(cache)

	// Valid request
	rec := httptest.NewRecorder()
	h.ServeHTTP(rec, httptest.NewRequest(http.MethodGet, "/local-media/"+fn, nil))
	if rec.Code != http.StatusOK || rec.Header().Get("Content-Type") != "image/png" || rec.Header().Get("X-Content-Type-Options") != "nosniff" {
		t.Fatalf("unexpected valid media response: code=%d headers=%v", rec.Code, rec.Header())
	}

	// Traversal & non-media requests rejected
	for _, bad := range []string{"/local-media/../reader.db", "/local-media/%2e%2e/etc/passwd", "/index.html"} {
		rec2 := httptest.NewRecorder()
		h.ServeHTTP(rec2, httptest.NewRequest(http.MethodGet, bad, nil))
		if rec2.Code != http.StatusNotFound {
			t.Fatalf("expected 404 for %q, got %d", bad, rec2.Code)
		}
	}
}

func TestServiceOPMLImportBackupAndURLGuard(t *testing.T) {
	dir := t.TempDir()
	store, err := sqlite.Open(dir)
	if err != nil {
		t.Fatal(err)
	}
	defer store.Close()
	media, err := mediacache.New(filepath.Join(dir, "media"))
	if err != nil {
		t.Fatal(err)
	}
	svc := NewService(store, media, feed.NewFetcher(store, media, nil), dir, true)

	// Reject unsafe external URLs
	if err := svc.OpenExternalURL("file:///etc/passwd"); err == nil {
		t.Fatalf("expected file:// URL to be rejected")
	}
	if err := svc.OpenExternalURL("javascript:alert(1)"); err == nil {
		t.Fatalf("expected javascript: URL to be rejected")
	}

	// Import OPML + skip duplicates
	opml := `<?xml version="1.0"?><opml version="2.0"><body>
		<outline text="Tech">
			<outline text="Blog A" xmlUrl="https://a.example.com/rss.xml" htmlUrl="https://a.example.com"/>
		</outline>
	</body></opml>`
	sum1, err := svc.ImportOPMLReader(strings.NewReader(opml))
	if err != nil || sum1.FoldersAdded != 1 || sum1.FeedsAdded != 1 {
		t.Fatalf("unexpected first import: %+v err=%v", sum1, err)
	}
	sum2, err := svc.ImportOPMLReader(strings.NewReader(opml))
	if err != nil || sum2.FeedsSkipped != 1 || sum2.FeedsAdded != 0 {
		t.Fatalf("unexpected duplicate import: %+v err=%v", sum2, err)
	}

	// Destructive delete writes backup first
	res, err := svc.DeleteAllFeedsAndFolders()
	if err != nil || res.FileName == "" {
		t.Fatalf("DeleteAllFeedsAndFolders: %+v err=%v", res, err)
	}
	if _, err := os.Stat(filepath.Join(dir, "backups", res.FileName)); err != nil {
		t.Fatalf("expected backup file to exist: %v", err)
	}

	// EraseAllLocalData clears DB tables, media, backups, and logs cleanly
	eraseRes, err := svc.EraseAllLocalData()
	if err != nil || eraseRes.Message == "" {
		t.Fatalf("EraseAllLocalData: %+v err=%v", eraseRes, err)
	}
	if entries, _ := os.ReadDir(filepath.Join(dir, "backups")); len(entries) != 0 {
		t.Fatalf("expected backups dir to be empty after erase, got %d files", len(entries))
	}
	snap, err := svc.GetWorkspace()
	if err != nil || len(snap.Feeds) != 0 || len(snap.Folders) != 0 {
		t.Fatalf("expected empty workspace after erase: feeds=%d folders=%d err=%v", len(snap.Feeds), len(snap.Folders), err)
	}
}
