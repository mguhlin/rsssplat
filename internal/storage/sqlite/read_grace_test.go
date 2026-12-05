package sqlite

import (
	"context"
	"rsssplat/internal/core/model"
	"testing"
	"time"
)

func TestReadGraceNavigationRestartAndExplicitActions(t *testing.T) {
	dir := t.TempDir()
	s, err := Open(dir)
	if err != nil {
		t.Fatal(err)
	}
	ctx := context.Background()
	feed, err := s.CreateFeed(ctx, model.Feed{Title: "Grace", FeedURL: "https://example.org/grace"})
	if err != nil {
		t.Fatal(err)
	}
	a, _, err := s.UpsertArticle(ctx, model.Article{FeedID: feed.ID, GUID: "a", Title: "First", PublishedAt: 200})
	if err != nil {
		t.Fatal(err)
	}
	b, _, err := s.UpsertArticle(ctx, model.Article{FeedID: feed.ID, GUID: "b", Title: "Second", PublishedAt: 100})
	if err != nil {
		t.Fatal(err)
	}
	query := model.ArticleQuery{Scope: "feed", TargetID: feed.ID, UnreadOnly: true}
	count := func(want int) {
		t.Helper()
		items, e := s.QueryArticles(ctx, query)
		if e != nil || len(items) != want {
			t.Fatalf("want %d items, got %+v, %v", want, items, e)
		}
	}
	until, err := s.OpenReadArticle(ctx, a)
	if err != nil {
		t.Fatal(err)
	}
	if remaining := time.Until(time.UnixMilli(until)); remaining < 179*time.Second || remaining > 3*time.Minute {
		t.Fatalf("grace %s", remaining)
	}
	item, err := s.GetArticle(ctx, a)
	if err != nil || !item.IsRead || item.ReadHideAfter != until {
		t.Fatalf("immediate read: %+v %v", item, err)
	}
	count(2)
	// Expired deadlines must not remove the article still being read.
	if _, err = s.db.Exec("UPDATE read_grace SET hide_after=1"); err != nil {
		t.Fatal(err)
	}
	count(2)
	if _, err = s.OpenReadArticle(ctx, b); err != nil {
		t.Fatal(err)
	}
	count(2)
	if _, err = s.db.Exec("UPDATE read_grace SET hide_after=1 WHERE article_id=?", a); err != nil {
		t.Fatal(err)
	}
	count(1)
	if _, err = s.OpenReadArticle(ctx, a); err != nil {
		t.Fatal(err)
	}
	count(2)
	if err = s.Close(); err != nil {
		t.Fatal(err)
	}
	s, err = Open(dir)
	if err != nil {
		t.Fatal(err)
	}
	defer s.Close()
	count(2)
	// Grace remains local: subscription unread counts still reach zero.
	feeds, err := s.ListFeeds(ctx)
	if err != nil || feeds[0].UnreadCount != 0 {
		t.Fatalf("counts %+v %v", feeds, err)
	}
	if err = s.SetArticleRead(ctx, a, false); err != nil {
		t.Fatal(err)
	}
	item, _ = s.GetArticle(ctx, a)
	if item.IsRead || item.ReadHideAfter != 0 {
		t.Fatal("Mark unread must cancel hiding")
	}
	if err = s.SetArticleRead(ctx, a, true); err != nil {
		t.Fatal(err)
	}
	count(1)
	if _, err = s.MarkReadByScope(ctx, "feed", feed.ID, ""); err != nil {
		t.Fatal(err)
	}
	count(0)
	query.UnreadOnly = false
	query.ReadOnly = true
	count(2)
	if _, err = s.OpenReadArticle(ctx, a); err != nil {
		t.Fatal(err)
	}
	if _, err = s.LeaveReadArticle(ctx, a); err != nil {
		t.Fatal(err)
	}
	query.UnreadOnly = true
	query.ReadOnly = false
	query.Search = "does not match"
	count(0)
	query.Search = ""
	query.StarredOnly = true
	count(0)
	query.StarredOnly = false
	query.Scope = "tag"
	query.TagName = "other"
	count(0)
	query.Scope = "feed"
	query.TargetID = feed.ID
	if err = s.DeleteFeed(ctx, feed.ID); err != nil {
		t.Fatal(err)
	}
	var rows int
	if err = s.db.QueryRow("SELECT count(*) FROM read_grace").Scan(&rows); err != nil || rows != 0 {
		t.Fatalf("orphan grace %d %v", rows, err)
	}
}
