package sqlite

import (
	"context"
	"os"
	"testing"

	"rsssplat/internal/core/model"
)

func TestStoreCRUDRetentionBackupAndStats(t *testing.T) {
	dir := t.TempDir()
	st, err := Open(dir)
	if err != nil {
		t.Fatal(err)
	}
	defer st.Close()
	ctx := context.Background()

	// Settings round trip
	cfg, err := st.GetSettings(ctx)
	if err != nil {
		t.Fatal(err)
	}
	cfg.Theme = "dark"
	cfg.RemoveTags["script"] = false // invariant must force back to true
	if err := st.SaveSettings(ctx, cfg); err != nil {
		t.Fatal(err)
	}
	cfg2, err := st.GetSettings(ctx)
	if err != nil || cfg2.Theme != "dark" || !cfg2.RemoveTags["script"] {
		t.Fatalf("unexpected settings after save: %+v err=%v", cfg2, err)
	}

	// Folders & Feeds
	folder, created, err := st.EnsureFolder(ctx, "EdTech", 0)
	if err != nil || !created {
		t.Fatalf("EnsureFolder: created=%v err=%v", created, err)
	}
	fd, err := st.CreateFeed(ctx, model.Feed{
		FolderID: folder.ID,
		Title:    "Test Blog",
		FeedURL:  "https://example.com/rss.xml",
	})
	if err != nil {
		t.Fatal(err)
	}

	// Upsert 3 articles, star oldest, prune to 1 => starred oldest + newest survive
	a1ID, isNew, err := st.UpsertArticle(ctx, model.Article{
		FeedID: fd.ID, GUID: "g1", Title: "Old Starred", PublishedAt: 100, FetchedAt: 100, IsStarred: true,
	})
	if err != nil || !isNew {
		t.Fatalf("upsert a1: %v", err)
	}
	_, _, _ = st.UpsertArticle(ctx, model.Article{
		FeedID: fd.ID, GUID: "g2", Title: "Middle Unstarred", PublishedAt: 200, FetchedAt: 200,
	})
	a3ID, _, _ := st.UpsertArticle(ctx, model.Article{
		FeedID: fd.ID, GUID: "g3", Title: "Newest", PublishedAt: 300, FetchedAt: 300,
	})

	if err := st.PruneFeedArticles(ctx, fd.ID, 1); err != nil {
		t.Fatal(err)
	}
	items, err := st.QueryArticles(ctx, model.ArticleQuery{Scope: "all", Sort: "newest"})
	if err != nil {
		t.Fatal(err)
	}
	if len(items) != 2 {
		t.Fatalf("expected starred + newest (2 articles), got %d", len(items))
	}

	// Tags toggle
	added, err := st.ToggleArticleTag(ctx, a3ID, "ReadingList")
	if err != nil || !added {
		t.Fatalf("ToggleArticleTag add: %v %v", added, err)
	}
	tagged, err := st.QueryArticles(ctx, model.ArticleQuery{Scope: "tag", TagName: "ReadingList"})
	if err != nil || len(tagged) != 1 || tagged[0].ID != a3ID {
		t.Fatalf("expected tagged query to return a3, got %+v", tagged)
	}

	// Backup snapshot
	bkp, err := st.Backup("test")
	if err != nil {
		t.Fatalf("Backup: %v", err)
	}
	if info, err := os.Stat(bkp); err != nil || info.Size() == 0 {
		t.Fatalf("expected non-empty backup at %s", bkp)
	}

	// Stats
	stats, err := st.GetDashboardStats(ctx, 180)
	if err != nil || stats.TotalFeeds != 1 || stats.StarredArticles != 1 || a1ID == 0 {
		t.Fatalf("unexpected stats: %+v err=%v", stats, err)
	}

	// Periodic WAL checkpoint flushes pending bytes into reader.db and is a no-op when idle
	flushed, err := st.CheckpointIfNeeded()
	if err != nil {
		t.Fatalf("CheckpointIfNeeded first call: %v", err)
	}
	if !flushed {
		t.Fatalf("expected WAL to have pending bytes to flush after writes")
	}
	if walInfo, err := os.Stat(st.DBPath() + "-wal"); err == nil && walInfo.Size() != 0 {
		t.Fatalf("expected WAL file to be truncated to 0 bytes, got %d", walInfo.Size())
	}
	flushedAgain, err := st.CheckpointIfNeeded()
	if err != nil || flushedAgain {
		t.Fatalf("expected idle CheckpointIfNeeded to be a zero-write no-op, got flushed=%v err=%v", flushedAgain, err)
	}
}
