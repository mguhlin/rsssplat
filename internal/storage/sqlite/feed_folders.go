package sqlite

import (
	"context"
	"fmt"
	"rsssplat/internal/core/model"
	"strings"
	"time"
	"unicode"
	"unicode/utf8"
)

// MoveFeedsToFolder creates a destination, if requested, and files every selected
// feed in one transaction. A stale selection cannot leave a partial move or an
// empty newly-created folder behind.
func (s *Store) MoveFeedsToFolder(ctx context.Context, ids []int64, folderID int64, newName string) (model.Folder, error) {
	if len(ids) == 0 || len(ids) > 5000 {
		return model.Folder{}, fmt.Errorf("Select between 1 and 5,000 subscriptions.")
	}
	name := strings.TrimSpace(newName)
	if newName != "" && (name == "" || utf8.RuneCountInString(name) > 80 || strings.IndexFunc(name, unicode.IsControl) >= 0) {
		return model.Folder{}, fmt.Errorf("Use a folder name of 1–80 characters without control characters.")
	}
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return model.Folder{}, err
	}
	defer tx.Rollback()
	unique := map[int64]bool{}
	for _, id := range ids {
		if id <= 0 {
			return model.Folder{}, fmt.Errorf("Choose valid subscriptions.")
		}
		if unique[id] {
			continue
		}
		var found int
		if err = tx.QueryRowContext(ctx, "SELECT count(*) FROM feeds WHERE id=?", id).Scan(&found); err != nil {
			return model.Folder{}, err
		}
		if found != 1 {
			return model.Folder{}, fmt.Errorf("A selected subscription no longer exists. Close this dialog and select again.")
		}
		unique[id] = true
	}
	folder := model.Folder{ID: folderID}
	if newName != "" {
		var count int
		err = tx.QueryRowContext(ctx, "SELECT count(*) FROM folders WHERE lower(name)=lower(?) AND parent_id=0", name).Scan(&count)
		if err != nil {
			return folder, err
		}
		if count > 0 {
			return folder, fmt.Errorf("A folder with that name already exists. Choose it from the folder list.")
		}
		now := time.Now().Unix()
		res, e := tx.ExecContext(ctx, "INSERT INTO folders(name,parent_id,sort_order,expanded,created_at) VALUES(?,0,0,1,?)", name, now)
		if e != nil {
			return folder, e
		}
		folder.ID, err = res.LastInsertId()
		if err != nil {
			return folder, err
		}
		folder.Name = name
		folder.Expanded = true
		folder.CreatedAt = now
	} else if folderID != 0 {
		if err = tx.QueryRowContext(ctx, "SELECT name FROM folders WHERE id=?", folderID).Scan(&folder.Name); err != nil {
			return folder, fmt.Errorf("Choose an existing folder or create a new one.")
		}
	}
	for id := range unique {
		if _, err = tx.ExecContext(ctx, "UPDATE feeds SET folder_id=? WHERE id=?", folder.ID, id); err != nil {
			return folder, err
		}
	}
	if err = tx.Commit(); err != nil {
		return folder, err
	}
	return folder, nil
}
