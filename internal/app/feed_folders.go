package app

import (
	"context"
	"rsssplat/internal/core/model"
)

// MoveFeedsToFolder also supports creating a topic folder as part of the move.
func (s *Service) MoveFeedsToFolder(ids []int64, folderID int64, newName string) (model.Folder, error) {
	return s.store.MoveFeedsToFolder(context.Background(), ids, folderID, newName)
}
