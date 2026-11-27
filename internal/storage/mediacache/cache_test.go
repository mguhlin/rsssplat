package mediacache

import (
	"bytes"
	"image"
	"image/color"
	"image/png"
	"os"
	"path/filepath"
	"testing"
	"time"
)

func makeTestPNG(t *testing.T, c color.RGBA) []byte {
	t.Helper()
	img := image.NewRGBA(image.Rect(0, 0, 4, 4))
	for y := 0; y < 4; y++ {
		for x := 0; x < 4; x++ {
			img.Set(x, y, c)
		}
	}
	var buf bytes.Buffer
	if err := png.Encode(&buf, img); err != nil {
		t.Fatal(err)
	}
	return buf.Bytes()
}

func TestCachePutReadSecurityAndPrune(t *testing.T) {
	dir := t.TempDir()
	cache, err := New(dir)
	if err != nil {
		t.Fatal(err)
	}

	png1 := makeTestPNG(t, color.RGBA{255, 0, 0, 255})
	png2 := makeTestPNG(t, color.RGBA{0, 255, 0, 255})

	fn1, err := cache.PutBytes(png1)
	if err != nil {
		t.Fatalf("PutBytes png1: %v", err)
	}
	fn2, err := cache.PutBytes(png2)
	if err != nil {
		t.Fatalf("PutBytes png2: %v", err)
	}

	// Verify safe read
	got, ct, err := cache.ReadSafe(fn1)
	if err != nil || ct != "image/png" || !bytes.Equal(got, png1) {
		t.Fatalf("ReadSafe failed: ct=%s err=%v", ct, err)
	}

	// Reject active content (SVG / HTML)
	if _, err := cache.PutBytes([]byte(`<svg onload="alert(1)"></svg>`)); err == nil {
		t.Fatalf("expected SVG payload to be rejected")
	}
	if _, err := cache.PutBytes([]byte(`<html><script>alert(1)</script></html>`)); err == nil {
		t.Fatalf("expected HTML payload to be rejected")
	}

	// Reject path traversal
	for _, bad := range []string{"../reader.db", "../../etc/passwd", "not-a-hash.png", fn1 + "/../x"} {
		if _, _, err := cache.ReadSafe(bad); err == nil {
			t.Fatalf("expected %q to be rejected", bad)
		}
	}

	// LRU prune respects pinned files
	oldTime := time.Now().Add(-2 * time.Hour)
	_ = os.Chtimes(filepath.Join(dir, fn1), oldTime, oldTime)
	_ = os.Chtimes(filepath.Join(dir, fn2), oldTime.Add(time.Hour), oldTime.Add(time.Hour))

	pinned := map[string]bool{fn1: true}
	removed, _, err := cache.Prune(int64(len(png1)), pinned)
	if err != nil {
		t.Fatalf("Prune: %v", err)
	}
	if removed != 1 {
		t.Fatalf("expected 1 unpinned file removed, got %d", removed)
	}
	if _, _, err := cache.ReadSafe(fn1); err != nil {
		t.Fatalf("expected pinned file %s to remain", fn1)
	}
	if _, _, err := cache.ReadSafe(fn2); err == nil {
		t.Fatalf("expected unpinned file %s to be pruned", fn2)
	}
}
