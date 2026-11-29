package feed

import (
	"bytes"
	"context"
	"image"
	"image/color"
	"image/png"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/mmcdole/gofeed"
	"rsssplat/internal/core/model"
	"rsssplat/internal/core/sanitize"
	"rsssplat/internal/storage/mediacache"
	"rsssplat/internal/storage/sqlite"
)

func TestEndToEndOfflineSyncWithImagesAndRules(t *testing.T) {
	// Generate a tiny valid PNG for hero image & favicon
	img := image.NewRGBA(image.Rect(0, 0, 2, 2))
	img.Set(0, 0, color.RGBA{40, 120, 220, 255})
	var pngBuf bytes.Buffer
	_ = png.Encode(&pngBuf, img)
	pngBytes := pngBuf.Bytes()

	var srv *httptest.Server
	srv = httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/rss.xml":
			if r.Header.Get("If-None-Match") == `"v1"` {
				w.WriteHeader(http.StatusNotModified)
				return
			}
			w.Header().Set("Content-Type", "application/rss+xml")
			w.Header().Set("ETag", `"v1"`)
			_, _ = w.Write([]byte(`<?xml version="1.0" encoding="UTF-8"?>
			<rss version="2.0"><channel>
				<title>Splat Test Blog</title>
				<link>` + srv.URL + `</link>
				<description>Offline test</description>
				<item>
					<guid>item-1</guid>
					<title>Portable Go Reader Launched</title>
					<link>` + srv.URL + `/posts/1</link>
					<author>Miguel Guhlin</author>
					<pubDate>Fri, 27 Nov 2026 10:47:23 GMT</pubDate>
					<description><![CDATA[<p>Hello world!</p><img src="` + srv.URL + `/hero.png"><script>alert(1)</script>]]></description>
				</item>
			</channel></rss>`))
		case "/hero.png", "/favicon.ico":
			w.Header().Set("Content-Type", "image/png")
			_, _ = w.Write(pngBytes)
		default:
			http.NotFound(w, r)
		}
	}))
	defer srv.Close()

	dir := t.TempDir()
	store, err := sqlite.Open(dir)
	if err != nil {
		t.Fatal(err)
	}
	defer store.Close()
	media, err := mediacache.New(dir + "/media")
	if err != nil {
		t.Fatal(err)
	}

	ctx := context.Background()
	fd, err := store.CreateFeed(ctx, model.Feed{
		Title:   "Splat Test Blog",
		FeedURL: srv.URL + "/rss.xml",
	})
	if err != nil {
		t.Fatal(err)
	}
	// Create a rule matching "Portable"
	_, err = store.SaveRule(ctx, model.Rule{
		Name:      "Tag Portable",
		Enabled:   true,
		MatchMode: "all",
		Conditions: []model.RuleCondition{
			{Field: "title", Operator: "contains", Value: "Portable"},
		},
		Actions: []model.RuleAction{
			{Type: "add_tag", Value: "Portable"},
			{Type: "star"},
			{Type: "notify"},
		},
	})
	if err != nil {
		t.Fatal(err)
	}

	fetcher := NewFetcher(store, media, srv.Client())
	cfg := model.DefaultSettings()
	cfg.CacheImagesOffline = true
	cfg.FaviconProvider = "direct"

	summary := fetcher.SyncFeeds(ctx, "op-1", []model.Feed{fd}, cfg, nil)
	if summary.Failed != 0 || summary.NewArticles != 1 || len(summary.Notifications) != 1 {
		t.Fatalf("unexpected sync summary: %+v", summary)
	}

	// Verify article was sanitized, image cached locally, rule applied
	arts, err := store.QueryArticles(ctx, model.ArticleQuery{Scope: "all"})
	if err != nil || len(arts) != 1 {
		t.Fatalf("expected 1 article, got %+v err=%v", arts, err)
	}
	art := arts[0]
	if !art.IsStarred || len(art.Tags) != 1 || art.Tags[0] != "Portable" {
		t.Fatalf("expected rule actions applied, got %+v", art)
	}
	if strings.Contains(art.ContentHTML, "<script") {
		t.Fatalf("script leaked into stored HTML: %s", art.ContentHTML)
	}
	if !strings.Contains(art.ContentHTML, "/local-media/") || art.ThumbnailFile == "" {
		t.Fatalf("expected offline rewritten image & thumbnail: html=%s thumb=%s", art.ContentHTML, art.ThumbnailFile)
	}
	if art.FeedFaviconFile == "" {
		t.Fatalf("expected cached feed favicon")
	}

	// Second sync hits 304 Not Modified
	feeds, _ := store.ListFeeds(ctx)
	summary2 := fetcher.SyncFeeds(ctx, "op-2", feeds, cfg, nil)
	if len(summary2.Results) != 1 || !summary2.Results[0].NotModified || summary2.NewArticles != 0 {
		t.Fatalf("expected 304 Not Modified on second sync, got %+v", summary2)
	}
}

func TestNewestFirstOrderingForUndatedAndURLDatedFeeds(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/rss+xml")
		_, _ = w.Write([]byte(`<?xml version="1.0" encoding="UTF-8"?>
		<rss version="2.0"><channel>
			<title>Undated Blog</title>
			<link>https://example.org/</link>
			<item>
				<guid>newest</guid>
				<title>Newest Post</title>
				<link>https://example.org/blog/2026-11-26-newest/</link>
				<description>Most recent</description>
			</item>
			<item>
				<guid>middle</guid>
				<title>Middle Post</title>
				<link>https://example.org/blog/2026-11-21-middle/</link>
				<description>Middle</description>
			</item>
			<item>
				<guid>oldest</guid>
				<title>Oldest Post</title>
				<link>https://example.org/blog/2026-11-10-oldest/</link>
				<description>Oldest</description>
			</item>
		</channel></rss>`))
	}))
	defer srv.Close()

	dir := t.TempDir()
	store, err := sqlite.Open(dir)
	if err != nil {
		t.Fatal(err)
	}
	defer store.Close()
	media, _ := mediacache.New(dir + "/media")

	ctx := context.Background()
	fd, err := store.CreateFeed(ctx, model.Feed{Title: "Undated Blog", FeedURL: srv.URL})
	if err != nil {
		t.Fatal(err)
	}
	fetcher := NewFetcher(store, media, srv.Client())
	fetcher.SyncFeeds(ctx, "op-order", []model.Feed{fd}, model.DefaultSettings(), nil)

	arts, err := store.QueryArticles(ctx, model.ArticleQuery{Scope: "feed", TargetID: fd.ID, Sort: "newest"})
	if err != nil || len(arts) != 3 {
		t.Fatalf("expected 3 articles, got %d err=%v", len(arts), err)
	}
	if arts[0].Title != "Newest Post" || arts[1].Title != "Middle Post" || arts[2].Title != "Oldest Post" {
		t.Fatalf("wrong newest-first ordering: %q, %q, %q", arts[0].Title, arts[1].Title, arts[2].Title)
	}
}

func TestSafeDialControlBlocksLocalAndPrivateIPs(t *testing.T) {
	blocked := []string{
		"127.0.0.1:80",
		"[::1]:443",
		"[::ffff:127.0.0.1]:80",
		"10.0.0.5:8080",
		"172.16.0.1:80",
		"192.168.1.1:80",
		"169.254.169.254:80",
		"100.64.0.1:443",
		"0.0.0.0:80",
	}
	for _, addr := range blocked {
		if err := SafeDialControl("tcp4", addr, nil); err == nil {
			t.Errorf("expected SSRF dial guard to block %q", addr)
		}
	}
	if err := SafeDialControl("tcp4", "93.184.216.34:443", nil); err != nil {
		t.Errorf("expected public IP to be permitted, got %v", err)
	}
}

func TestPodcastAndVideoEnclosures(t *testing.T) {
	parser := gofeed.NewParser()
	for _, raw := range []string{
		`<rss version="2.0"><channel><title>Podcasts</title><item><guid>a</guid><title>Episode</title><link>https://example.org/post</link><enclosure url="/episode?id=1&amp;x=2" type="audio/mpeg"/><enclosure url="/movie.mp4" type="video/mp4"/></item></channel></rss>`,
		`<feed xmlns="http://www.w3.org/2005/Atom"><title>Podcasts</title><entry><id>a</id><title>Episode</title><link href="https://example.org/post"/><link rel="enclosure" href="https://example.org/episode?id=1&amp;x=2" type="audio/mpeg"/><link rel="enclosure" href="https://example.org/movie.mp4" type="video/mp4"/></entry></feed>`,
		`{"version":"https://jsonfeed.org/version/1.1","title":"Podcasts","items":[{"id":"a","url":"https://example.org/post","title":"Episode","attachments":[{"url":"https://example.org/episode?id=1&x=2","mime_type":"audio/mpeg"},{"url":"https://example.org/movie.mp4","mime_type":"video/mp4"}]}]}`,
	} {
		parsed, err := parser.ParseString(raw)
		if err != nil {
			t.Fatal(err)
		}
		a := (&Fetcher{}).buildArticle(context.Background(), model.Feed{}, parsed.Items[0], "https://example.org", sanitize.Options{}, false, 1, 1)
		for _, want := range []string{"<audio", "<video", `controls=""`, `src="https://example.org/episode?id=1&amp;x=2"`} {
			if !strings.Contains(a.ContentHTML, want) {
				t.Fatalf("missing %s in %s", want, a.ContentHTML)
			}
		}
	}
}
