package sqlite

import (
	"context"
	"rsssplat/internal/core/model"
	"testing"
)

func TestBulkFeedFolderMove(t *testing.T) {
	store, err := Open(t.TempDir())
	if err != nil {
		t.Fatal(err)
	}
	defer store.Close()
	ctx := context.Background()
	var ids []int64
	for _, name := range []string{"a", "b", "c"} {
		feed, e := store.CreateFeed(ctx, model.Feed{Title: name, FeedURL: "https://example.org/" + name})
		if e != nil {
			t.Fatal(e)
		}
		ids = append(ids, feed.ID)
	}
	article, _, err := store.UpsertArticle(ctx, model.Article{FeedID: ids[0], GUID: "saved", Title: "Keep", ContentHTML: "<p>saved</p>", IsStarred: true, IsRead: true})
	if err != nil {
		t.Fatal(err)
	}
	// A stale selection must not create a folder or partially move valid IDs.
	if _, err = store.MoveFeedsToFolder(ctx, []int64{ids[0], 999999}, 0, "Rollback"); err == nil {
		t.Fatal("stale selection accepted")
	}
	folders, _ := store.ListFolders(ctx)
	if len(folders) != 0 {
		t.Fatal("failed move left a folder")
	}
	feed, _ := store.GetFeed(ctx, ids[0])
	if feed.FolderID != 0 {
		t.Fatal("partial move")
	}
	folder, err := store.MoveFeedsToFolder(ctx, []int64{ids[0], ids[1], ids[0]}, 0, "  Topic 中文  ")
	if err != nil {
		t.Fatal(err)
	}
	if folder.Name != "Topic 中文" || folder.ID == 0 {
		t.Fatal(folder)
	}
	for n, id := range ids {
		feed, err = store.GetFeed(ctx, id)
		if err != nil {
			t.Fatal(err)
		}
		want := folder.ID
		if n == 2 {
			want = 0
		}
		if feed.FolderID != want {
			t.Fatal("wrong membership", feed)
		}
	}
	saved, err := store.GetArticle(ctx, article)
	if err != nil || !saved.IsRead || !saved.IsStarred || saved.ContentHTML != "<p>saved</p>" {
		t.Fatal("reading data changed", saved, err)
	}
	if _, err = store.MoveFeedsToFolder(ctx, []int64{ids[2]}, folder.ID, ""); err != nil {
		t.Fatal(err)
	}
	if _, err = store.MoveFeedsToFolder(ctx, ids, 0, ""); err != nil {
		t.Fatal(err)
	}
	for _, id := range ids {
		feed, _ := store.GetFeed(ctx, id)
		if feed.FolderID != 0 {
			t.Fatal("unfiling failed")
		}
	}
	for _, bad := range []struct {
		ids    []int64
		folder int64
		name   string
	}{{nil, 0, "Empty"}, {ids, 0, "   "}, {ids, 0, "bad\nname"}, {ids, 999999, ""}, {ids, 0, "topic 中文"}} {
		if _, err = store.MoveFeedsToFolder(ctx, bad.ids, bad.folder, bad.name); err == nil {
			t.Fatal("invalid destination/selection accepted", bad)
		}
	}
}

func TestFolderReadStateCoversSubscriptionsAndClearsGrace(t *testing.T) {
	s, err := Open(t.TempDir())
	if err != nil {
		t.Fatal(err)
	}
	defer s.Close()
	ctx := context.Background()
	folder, err := s.CreateFolder(ctx, "Reading", 0)
	if err != nil {
		t.Fatal(err)
	}
	var ids []int64
	for i, name := range []string{"first", "second", "outside"} {
		folderID := folder.ID
		if i == 2 {
			folderID = 0
		}
		f, e := s.CreateFeed(ctx, model.Feed{Title: name, FeedURL: "https://example.org/" + name, FolderID: folderID})
		if e != nil {
			t.Fatal(e)
		}
		id, _, e := s.UpsertArticle(ctx, model.Article{FeedID: f.ID, GUID: name, Title: name, ContentHTML: "<p>Keep content</p>", IsStarred: true})
		if e != nil {
			t.Fatal(e)
		}
		ids = append(ids, id)
	}
	if _, err = s.OpenReadArticle(ctx, ids[0]); err != nil {
		t.Fatal(err)
	}
	for _, read := range []bool{true, false} {
		if _, err = s.SetReadByScope(ctx, "folder", folder.ID, "", read); err != nil {
			t.Fatal(err)
		}
		for i, id := range ids {
			a, e := s.GetArticle(ctx, id)
			want := read && i < 2
			if e != nil || a.IsRead != want || !a.IsStarred || a.ContentHTML != "<p>Keep content</p>" || a.ReadHideAfter != 0 {
				t.Fatalf("article %d read=%v: %+v %v", id, read, a, e)
			}
		}
	}
	if _, err = s.SetReadByScope(ctx, "invalid", folder.ID, "", true); err == nil {
		t.Fatal("invalid scope accepted")
	}
	n, err := s.SetReadByScope(ctx, "folder", 999999, "", true)
	if err != nil || n != 0 {
		t.Fatalf("missing folder: %d %v", n, err)
	}
}
