package sqlite

import (
	"context"
	"fmt"
	"time"
)

const readGraceDuration = 3 * time.Minute

// OpenReadArticle records read state immediately; only local hiding is delayed.
func (s *Store) OpenReadArticle(ctx context.Context, id int64) (int64, error) {
	s.readGraceMu.Lock()
	defer s.readGraceMu.Unlock()
	if err := s.SetArticleRead(ctx, id, true); err != nil {
		return 0, err
	}
	until := time.Now().Add(readGraceDuration).UnixMilli()
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return 0, err
	}
	defer tx.Rollback()
	if _, err = tx.ExecContext(ctx, "UPDATE read_grace SET hide_after=? WHERE article_id=?", until, s.activeReadID); err != nil {
		return 0, err
	}
	if _, err = tx.ExecContext(ctx, "INSERT OR REPLACE INTO read_grace(article_id,hide_after) VALUES(?,?)", id, until); err != nil {
		return 0, err
	}
	if err = tx.Commit(); err != nil {
		return 0, err
	}
	s.activeReadID = id
	return until, nil
}

func (s *Store) LeaveReadArticle(ctx context.Context, id int64) (int64, error) {
	s.readGraceMu.Lock()
	defer s.readGraceMu.Unlock()
	until := time.Now().Add(readGraceDuration).UnixMilli()
	if _, err := s.db.ExecContext(ctx, "UPDATE read_grace SET hide_after=? WHERE article_id=?", until, id); err != nil {
		return 0, err
	}
	if s.activeReadID == id {
		s.activeReadID = 0
	}
	return until, nil
}

func readGraceScope(scope string, id int64, tag string) (string, []any, error) {
	switch scope {
	case "all":
		return "1=1", nil, nil
	case "starred":
		return "a.is_starred=1", nil, nil
	case "feed":
		return "a.feed_id=?", []any{id}, nil
	case "folder":
		return "f.folder_id=?", []any{id}, nil
	case "tag":
		return "EXISTS (SELECT 1 FROM article_tags at JOIN tags t ON t.id=at.tag_id WHERE at.article_id=a.id AND LOWER(t.name)=LOWER(?))", []any{tag}, nil
	}
	return "", nil, fmt.Errorf("unknown scope %q", scope)
}
