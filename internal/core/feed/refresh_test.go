package feed

import (
	"bytes"
	"context"
	"image"
	"image/png"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"rsssplat/internal/core/model"
	"rsssplat/internal/storage/mediacache"
	"rsssplat/internal/storage/sqlite"
	"sync"
	"sync/atomic"
	"testing"
	"time"
)

func TestRefreshReusesSharedImagesAndRecoversPrunedFiles(t *testing.T) {
	var body bytes.Buffer
	_ = png.Encode(&body, image.NewRGBA(image.Rect(0, 0, 2, 2)))
	var calls atomic.Int32
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { calls.Add(1); w.Write(body.Bytes()) }))
	defer server.Close()
	cache, _ := mediacache.New(t.TempDir())
	fetcher := NewFetcher(nil, cache, server.Client())
	var wg sync.WaitGroup
	names := make(chan string, 16)
	for i := 0; i < 16; i++ {
		wg.Go(func() { names <- fetcher.cachedImage(context.Background(), server.URL+"/shared.png") })
	}
	wg.Wait()
	close(names)
	var name string
	for n := range names {
		if n == "" {
			t.Fatal("missing image")
		}
		name = n
	}
	if calls.Load() != 1 {
		t.Fatalf("shared image fetched %d times", calls.Load())
	}
	if err := os.Remove(filepath.Join(cache.Dir(), name)); err != nil {
		t.Fatal(err)
	}
	if fetcher.cachedImage(context.Background(), server.URL+"/shared.png") == "" || calls.Load() != 2 {
		t.Fatal("pruned image was not fetched again")
	}
}

func TestParallelRefreshAndProgressOrder(t *testing.T) {
	var running, peak atomic.Int32
	gate := make(chan struct{})
	var once sync.Once
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		n := running.Add(1)
		defer running.Add(-1)
		for {
			old := peak.Load()
			if n <= old || peak.CompareAndSwap(old, n) {
				break
			}
		}
		if n == 4 {
			once.Do(func() { close(gate) })
		}
		select {
		case <-gate:
		case <-r.Context().Done():
			return
		}
		w.Write([]byte(`<rss version="2.0"><channel><title>Concurrent</title><item><guid>1</guid><title>Saved</title><description>text</description></item></channel></rss>`))
	}))
	defer server.Close()
	store, err := sqlite.Open(t.TempDir())
	if err != nil {
		t.Fatal(err)
	}
	defer store.Close()
	var feeds []model.Feed
	for i := 0; i < 8; i++ {
		fd, e := store.CreateFeed(context.Background(), model.Feed{Title: "Synthetic", FeedURL: server.URL + "/" + string(rune('a'+i))})
		if e != nil {
			t.Fatal(e)
		}
		feeds = append(feeds, fd)
	}
	cfg := model.DefaultSettings()
	cfg.CacheImagesOffline = false
	cfg.FaviconProvider = "none"
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	var counts []int
	summary := NewFetcher(store, nil, server.Client()).SyncFeeds(ctx, "parallel", feeds, cfg, func(p ProgressEvent) { counts = append(counts, p.Completed) })
	if summary.Failed != 0 || summary.Succeeded != 8 || peak.Load() != 4 {
		t.Fatalf("parallel result: %+v; peak %d", summary, peak.Load())
	}
	for i, n := range counts {
		if n != i+1 {
			t.Fatalf("out-of-order progress %v", counts)
		}
	}
	if len(counts) != 8 {
		t.Fatal(counts)
	}
}
