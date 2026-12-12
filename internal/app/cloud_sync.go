package app

import (
	"context"
	"crypto/sha256"
	"errors"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"time"

	wailsruntime "github.com/wailsapp/wails/v2/pkg/runtime"
	"rsssplat/internal/core/model"
	"rsssplat/internal/core/syncfile"
	"rsssplat/internal/storage/sqlite"
)

type CloudSyncInfo struct {
	Enabled       bool   `json:"enabled"`
	FileName      string `json:"fileName"`
	Status        string `json:"status"`
	LastArticleID int64  `json:"lastArticleId"`
	LastTitle     string `json:"lastTitle"`
	LastPosition  int    `json:"lastPosition"`
}

func (s *Service) GetCloudSyncInfo() (CloudSyncInfo, error) {
	path, e := s.store.CloudPath(context.Background())
	if e != nil {
		return CloudSyncInfo{}, e
	}
	s.cloudStatusMu.RLock()
	message := s.cloudMessage
	s.cloudStatusMu.RUnlock()
	if path == "" {
		message = "Off"
	} else if message == "" {
		message = "Ready"
	}
	id, title, position, e := s.store.CloudLast(context.Background())
	return CloudSyncInfo{Enabled: path != "", FileName: filepath.Base(path), Status: message, LastArticleID: id, LastTitle: title, LastPosition: position}, e
}
func (s *Service) cloudMessageSet(message string) {
	s.cloudStatusMu.Lock()
	s.cloudMessage = message
	s.cloudStatusMu.Unlock()
}
func (s *Service) ChooseCloudSyncFile(create bool) (CloudSyncInfo, error) {
	var path string
	var e error
	filters := []wailsruntime.FileFilter{{DisplayName: "RSSSplat sync file (*.json)", Pattern: "*.json"}}
	if create {
		path, e = wailsruntime.SaveFileDialog(s.ctx, wailsruntime.SaveDialogOptions{Title: "Create optional shared sync file", DefaultFilename: "RSSSplat-sync.json", Filters: filters})
	} else {
		path, e = wailsruntime.OpenFileDialog(s.ctx, wailsruntime.OpenDialogOptions{Title: "Choose optional shared sync file", Filters: filters})
	}
	if e != nil {
		return CloudSyncInfo{}, e
	}
	if path == "" {
		return s.GetCloudSyncInfo()
	}
	if !s.cloudRun.TryLock() {
		return CloudSyncInfo{}, errors.New("shared-file sync is already running")
	}
	defer s.cloudRun.Unlock()
	epoch := s.cloudEpoch.Add(1)
	if e = s.cloudFile(path, create, epoch); e != nil {
		return CloudSyncInfo{}, e
	}
	if s.cloudEpoch.Load() != epoch {
		return CloudSyncInfo{}, errors.New("sync connection cancelled")
	}
	if e = s.store.SetCloudPath(context.Background(), path); e != nil {
		return CloudSyncInfo{}, e
	}
	s.cloudMessageSet("Synced")
	return s.GetCloudSyncInfo()
}
func (s *Service) DisconnectCloudSync() error {
	s.cloudEpoch.Add(1)
	s.cloudMessageSet("Off")
	return s.store.SetCloudPath(context.Background(), "")
}
func (s *Service) CloudSyncNow() (CloudSyncInfo, error) {
	path, e := s.store.CloudPath(context.Background())
	if e != nil {
		return CloudSyncInfo{}, e
	}
	if path == "" {
		return s.GetCloudSyncInfo()
	}
	if !s.cloudRun.TryLock() {
		return s.GetCloudSyncInfo()
	}
	defer s.cloudRun.Unlock()
	epoch := s.cloudEpoch.Load()
	s.cloudMessageSet("Syncing")
	if e = s.cloudFile(path, false, epoch); e != nil {
		s.cloudMessageSet("Sync unavailable; local changes are kept")
		return CloudSyncInfo{}, e
	}
	s.cloudMessageSet("Synced")
	return s.GetCloudSyncInfo()
}
func (s *Service) cloudFile(path string, initialize bool, epoch uint64) error {
	if !filepath.IsAbs(path) {
		return errors.New("choose an absolute sync file through the native picker")
	}
	parent, e := os.OpenRoot(filepath.Dir(path))
	if e != nil {
		return e
	}
	defer parent.Close()
	name := filepath.Base(path)
	read := func() (data []byte, missing bool, err error) {
		stat, err := parent.Lstat(name)
		if errors.Is(err, os.ErrNotExist) && initialize {
			return nil, true, nil
		}
		if err != nil {
			return nil, false, err
		}
		if !stat.Mode().IsRegular() || stat.Size() > syncfile.MaxBytes {
			return nil, false, errors.New("sync file must be a regular JSON file up to 16 MiB")
		}
		file, err := parent.Open(name)
		if err != nil {
			return nil, false, err
		}
		defer file.Close()
		opened, statErr := file.Stat()
		if statErr != nil {
			return nil, false, statErr
		}
		if !opened.Mode().IsRegular() || !os.SameFile(stat, opened) {
			return nil, false, errors.New("sync file changed during selection")
		}
		data, err = io.ReadAll(io.LimitReader(file, syncfile.MaxBytes+1))
		if len(data) > syncfile.MaxBytes {
			err = errors.New("sync file exceeds 16 MiB")
		}
		return data, false, err
	}
	for attempt := 0; attempt < 3; attempt++ {
		before, missing, err := read()
		if err != nil {
			return err
		}
		incoming := syncfile.Empty()
		if !(initialize && (missing || len(before) == 0)) {
			incoming, err = syncfile.Decode(before)
			if err != nil {
				return fmt.Errorf("sync file was not changed: %w", err)
			}
		}
		if syncfile.IsLegacy(before) {
			if err = s.backupLegacySync(before); err != nil {
				return fmt.Errorf("sync upgrade backup failed; shared file was not changed: %w", err)
			}
		}
		if s.cloudEpoch.Load() != epoch {
			return errors.New("sync disconnected")
		}
		ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
		merged, err := s.store.CloudMerge(ctx, incoming)
		cancel()
		if err != nil {
			return err
		}
		output, err := syncfile.Encode(merged)
		if err != nil {
			return err
		}
		current, currentMissing, err := read()
		if err != nil {
			return err
		}
		if currentMissing != missing || sha256.Sum256(current) != sha256.Sum256(before) {
			continue
		}
		if s.cloudEpoch.Load() != epoch {
			return errors.New("sync disconnected")
		}
		temp := ".rsssplat-sync-" + fmt.Sprint(time.Now().UnixNano()) + ".tmp"
		file, err := parent.OpenFile(temp, os.O_CREATE|os.O_EXCL|os.O_WRONLY, 0600)
		if err != nil {
			return err
		}
		_, err = file.Write(output)
		if err == nil {
			err = file.Sync()
		}
		closeErr := file.Close()
		if err == nil {
			err = closeErr
		}
		if err == nil && s.cloudEpoch.Load() != epoch {
			err = errors.New("sync disconnected")
		}
		if err == nil {
			err = parent.Rename(temp, name)
		}
		_ = parent.Remove(temp)
		if err != nil {
			return err
		}
		if dir, err := parent.Open("."); err == nil {
			_ = dir.Sync()
			_ = dir.Close()
		}
		check, _, err := read()
		if err != nil {
			return err
		}
		verified, err := syncfile.Decode(check)
		if err != nil {
			return fmt.Errorf("sync provider output needs retry; local changes remain saved: %w", err)
		}
		reconciled, err := syncfile.Merge(verified, merged)
		if err != nil {
			return err
		}
		a, _ := syncfile.Encode(verified)
		b, _ := syncfile.Encode(reconciled)
		if sha256.Sum256(a) != sha256.Sum256(b) {
			continue
		}
		return nil
	}
	return errors.New("sync file changed concurrently; local changes are kept for retry")
}
func (s *Service) cloudSyncLoop() {
	ticker := time.NewTicker(2 * time.Minute)
	defer ticker.Stop()
	for {
		select {
		case <-s.bgStop:
			return
		case <-ticker.C:
			_, _ = s.CloudSyncNow()
		}
	}
}
func (s *Service) SaveReadingPosition(id int64, position int) error {
	return s.store.CloudPosition(context.Background(), id, position)
}
func (s *Service) GetReadingPosition(id int64) (int, error) {
	return s.store.CloudArticlePosition(context.Background(), id)
}

func (s *Service) LoadSyncedArticle(id int64) (model.Article, error) {
	article, e := s.store.GetArticle(context.Background(), id)
	if e != nil {
		return article, e
	}
	if article.Summary == sqlite.CloudPlaceholder && article.ContentHTML == "" {
		if _, e = s.SyncFeed(article.FeedID); e != nil {
			return article, e
		}
		article, e = s.store.GetArticle(context.Background(), id)
	}
	return article, e
}
func (s *Service) ContinueCloudReading() (model.Article, error) {
	id, _, _, e := s.store.CloudLast(context.Background())
	if e != nil {
		return model.Article{}, e
	}
	if id == 0 {
		value, err := s.store.CloudLastValue(context.Background())
		if err != nil {
			return model.Article{}, err
		}
		feedID, err := s.store.CloudFeedID(context.Background(), value.Feed)
		if err != nil {
			return model.Article{}, err
		}
		if _, err = s.SyncFeed(feedID); err != nil {
			return model.Article{}, err
		}
		id, _, _, e = s.store.CloudLast(context.Background())
		if e != nil {
			return model.Article{}, e
		}
	}
	if id == 0 {
		return model.Article{}, errors.New("this entry is no longer in the feed; its reading state is still saved")
	}
	return s.LoadSyncedArticle(id)
}

// Keep an immutable content-addressed recovery copy before converting a v1 file.
func (s *Service) backupLegacySync(data []byte) error {
	directory := filepath.Join(s.dataDir, "backups")
	if err := os.MkdirAll(directory, 0700); err != nil {
		return err
	}
	sum := sha256.Sum256(data)
	path := filepath.Join(directory, fmt.Sprintf("sync-v1-%x.json", sum))
	file, err := os.OpenFile(path, os.O_WRONLY|os.O_CREATE|os.O_EXCL, 0600)
	if errors.Is(err, os.ErrExist) {
		saved, e := os.ReadFile(path)
		if e != nil {
			return e
		}
		if sha256.Sum256(saved) != sum {
			return errors.New("existing sync backup differs")
		}
		return nil
	}
	if err != nil {
		return err
	}
	_, err = file.Write(data)
	if err == nil {
		err = file.Sync()
	}
	closed := file.Close()
	if err == nil {
		err = closed
	}
	if err != nil {
		_ = os.Remove(path)
	}
	return err
}
