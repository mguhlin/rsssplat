package sqlite

import (
	"context"
	"rsssplat/internal/core/model"
	"rsssplat/internal/core/syncfile"
	"strings"
	"testing"
)

func TestOptionalSyncCatalogAndIndependentOfflineChanges(t *testing.T) {
	ctx := context.Background()
	a, e := Open(t.TempDir())
	if e != nil {
		t.Fatal(e)
	}
	defer a.Close()
	b, e := Open(t.TempDir())
	if e != nil {
		t.Fatal(e)
	}
	defer b.Close()
	if path, e := a.CloudPath(ctx); e != nil || path != "" {
		t.Fatal("sync must start off")
	}
	feed, e := a.CreateFeed(ctx, model.Feed{Title: "Reading", FeedURL: "https://example.org/rss"})
	if e != nil {
		t.Fatal(e)
	}
	id, _, e := a.UpsertArticle(ctx, model.Article{FeedID: feed.ID, GUID: "g1", URL: "https://example.org/one", Title: "Title", ContentHTML: "<p>Private cached body</p>", PublishedAt: 1000, FetchedAt: 1000})
	if e != nil {
		t.Fatal(e)
	}
	first, e := a.CloudSnapshot(ctx)
	if e != nil {
		t.Fatal(e)
	}
	encoded, e := syncfile.Encode(first)
	if e != nil {
		t.Fatal(e)
	}
	if strings.Contains(string(encoded), "Private cached body") {
		t.Fatal("article cache leaked into sync")
	}
	if _, e = b.CloudMerge(ctx, first); e != nil {
		t.Fatal(e)
	}
	feeds, _ := b.ListFeeds(ctx)
	if len(feeds) != 1 || feeds[0].UnreadCount != 1 {
		t.Fatalf("new feed/header/unread count missing: %+v", feeds)
	}
	articles, e := b.QueryArticles(ctx, model.ArticleQuery{Scope: "all", Limit: 50})
	if e != nil || len(articles) != 1 {
		t.Fatalf("metadata entry not created: %v", e)
	}
	other := articles[0]
	if other.ContentHTML != "" {
		t.Fatal("cache should stay local")
	}
	if e = a.SetArticleStarred(ctx, id, true); e != nil {
		t.Fatal(e)
	}
	if e = b.SetArticleRead(ctx, other.ID, true); e != nil {
		t.Fatal(e)
	}
	if e = b.CloudPosition(ctx, other.ID, 4250); e != nil {
		t.Fatal(e)
	}
	aa, _ := a.CloudSnapshot(ctx)
	bb, _ := b.CloudSnapshot(ctx)
	if _, e = a.CloudMerge(ctx, bb); e != nil {
		t.Fatal(e)
	}
	if _, e = b.CloudMerge(ctx, aa); e != nil {
		t.Fatal(e)
	}
	for _, store := range []*Store{a, b} {
		rows, e := store.QueryArticles(ctx, model.ArticleQuery{Scope: "all", Limit: 50})
		if e != nil || len(rows) != 1 || !rows[0].IsRead || !rows[0].IsStarred {
			t.Fatalf("independent read/star changes lost: %+v %v", rows, e)
		}
		last, _, position, e := store.CloudLast(ctx)
		if e != nil || last == 0 || position != 4250 {
			t.Fatalf("reading position lost: %d %d %v", last, position, e)
		}
	}
	// Refreshing content must fill the placeholder without resetting synchronized state or duplicating it.
	_, fresh, e := b.UpsertArticle(ctx, model.Article{FeedID: other.FeedID, GUID: "g1", URL: other.URL, Title: other.Title, ContentHTML: "<p>New local body</p>", PublishedAt: 1000, FetchedAt: 1100})
	if e != nil || fresh {
		t.Fatalf("refresh duplicated entry: %v", e)
	}
	updated, _ := b.GetArticle(ctx, other.ID)
	if !updated.IsRead || !updated.IsStarred || updated.ContentHTML == "" {
		t.Fatal("refresh erased state")
	}
	if e = b.SetArticleRead(ctx, other.ID, false); e != nil {
		t.Fatal(e)
	}
	changed, _ := b.CloudSnapshot(ctx)
	if _, e = a.CloudMerge(ctx, changed); e != nil {
		t.Fatal(e)
	}
	updated, _ = a.GetArticle(ctx, id)
	if updated.IsRead {
		t.Fatal("intentional unread edit lost")
	}
	if e = a.DeleteFeed(ctx, feed.ID); e != nil {
		t.Fatal(e)
	}
	if _, e = a.CloudMerge(ctx, changed); e != nil {
		t.Fatal(e)
	}
	feeds, _ = a.ListFeeds(ctx)
	if len(feeds) != 0 {
		t.Fatal("sync resurrected locally removed subscription")
	}
}

func TestUnreadIntentOfflineReadAndObservedRead(t *testing.T) {
	ctx := context.Background()
	phone, e := Open(t.TempDir())
	if e != nil {
		t.Fatal(e)
	}
	defer phone.Close()
	laptop, e := Open(t.TempDir())
	if e != nil {
		t.Fatal(e)
	}
	defer laptop.Close()
	f, e := phone.CreateFeed(ctx, model.Feed{Title: "Shared", FeedURL: "https://example.org/shared"})
	if e != nil {
		t.Fatal(e)
	}
	id, _, e := phone.UpsertArticle(ctx, model.Article{FeedID: f.ID, GUID: "intent", Title: "Keep", URL: "https://example.org/intent", IsStarred: true, ContentHTML: "<p>saved</p>"})
	if e != nil {
		t.Fatal(e)
	}
	base, e := phone.CloudSnapshot(ctx)
	if e != nil {
		t.Fatal(e)
	}
	if _, e = laptop.CloudMerge(ctx, base); e != nil {
		t.Fatal(e)
	}
	rows, e := laptop.QueryArticles(ctx, model.ArticleQuery{Scope: "all"})
	if e != nil || len(rows) != 1 {
		t.Fatal(e)
	}
	other := rows[0].ID
	// The phone already shows unread. An explicit reminder still records intent.
	if e = phone.SetArticleRead(ctx, id, false); e != nil {
		t.Fatal(e)
	}
	if e = laptop.SetArticleRead(ctx, other, true); e != nil {
		t.Fatal(e)
	}
	p, _ := phone.CloudSnapshot(ctx)
	l, _ := laptop.CloudSnapshot(ctx)
	for i := range p.Records {
		if p.Records[i].Kind == "read" {
			p.Records[i].Stamp = 1
		}
	}
	for i := range l.Records {
		if l.Records[i].Kind == "read" {
			l.Records[i].Stamp = 9000000000000000
		}
	}
	if _, e = phone.CloudMerge(ctx, l); e != nil {
		t.Fatal(e)
	}
	if _, e = laptop.CloudMerge(ctx, p); e != nil {
		t.Fatal(e)
	}
	for _, pair := range []struct {
		s  *Store
		id int64
	}{{phone, id}, {laptop, other}} {
		a, e := pair.s.GetArticle(ctx, pair.id)
		if e != nil || a.IsRead || !a.IsStarred {
			t.Fatal("offline unread reminder lost", a, e)
		}
	}
	// Reading after receiving the reminder must clear it and reject stale replay.
	if _, e = laptop.OpenReadArticle(ctx, other); e != nil {
		t.Fatal(e)
	}
	later, e := laptop.CloudSnapshot(ctx)
	if e != nil {
		t.Fatal(e)
	}
	if _, e = phone.CloudMerge(ctx, later); e != nil {
		t.Fatal(e)
	}
	if _, e = laptop.CloudMerge(ctx, p); e != nil {
		t.Fatal(e)
	}
	for _, pair := range []struct {
		s  *Store
		id int64
	}{{phone, id}, {laptop, other}} {
		a, e := pair.s.GetArticle(ctx, pair.id)
		if e != nil || !a.IsRead || !a.IsStarred {
			t.Fatal("observed read lost", a, e)
		}
	}
	// Reopening already-read content cannot mint a new read-state edit.
	before, _ := laptop.CloudSnapshot(ctx)
	if _, e = laptop.OpenReadArticle(ctx, other); e != nil {
		t.Fatal(e)
	}
	after, _ := laptop.CloudSnapshot(ctx)
	var left, right syncfile.Record
	for _, r := range before.Records {
		if r.Kind == "read" {
			left = r
		}
	}
	for _, r := range after.Records {
		if r.Kind == "read" {
			right = r
		}
	}
	lb, _ := syncfile.Encode(syncfile.Document{Format: syncfile.Format, Records: []syncfile.Record{left}})
	rb, _ := syncfile.Encode(syncfile.Document{Format: syncfile.Format, Records: []syncfile.Record{right}})
	if string(lb) != string(rb) {
		t.Fatal("reopening already-read article created a new read edit")
	}
}
