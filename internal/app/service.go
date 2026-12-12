package app

import (
	"context"
	_ "embed"
	"encoding/json"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	wailsruntime "github.com/wailsapp/wails/v2/pkg/runtime"

	"rsssplat/internal/core/feed"
	"rsssplat/internal/core/model"
	"rsssplat/internal/core/portable"
	"rsssplat/internal/core/rules"
	"rsssplat/internal/core/sanitize"
	"rsssplat/internal/platform/network"
	"rsssplat/internal/platform/speech"
	"rsssplat/internal/storage/mediacache"
	"rsssplat/internal/storage/sqlite"
)

const AppVersion = "0.3.15"

//go:embed locale_template.json
var englishLocaleTemplate []byte

// AppInfo describes runtime identity and portable storage location.
type AppInfo struct {
	Name         string `json:"name"`
	Version      string `json:"version"`
	DataDir      string `json:"dataDir"`
	Platform     string `json:"platform"`
	Arch         string `json:"arch"`
	PortableMode bool   `json:"portableMode"`
}

// WorkspaceSnapshot bundles sidebar, rules, tags, settings, and locale in one call.
type WorkspaceSnapshot struct {
	CloudSync    CloudSyncInfo     `json:"cloudSync"`
	Info         AppInfo           `json:"info"`
	Folders      []model.Folder    `json:"folders"`
	Feeds        []model.Feed      `json:"feeds"`
	Tags         []model.Tag       `json:"tags"`
	Rules        []model.Rule      `json:"rules"`
	Settings     model.Settings    `json:"settings"`
	CustomLocale map[string]string `json:"customLocale"`
	Languages    []Language        `json:"languages"`
	AllUnread    int               `json:"allUnread"`
	StarredCount int               `json:"starredCount"`
}

// PruneResult reports freed media cache space.
type PruneResult struct {
	RemovedFiles   int   `json:"removedFiles"`
	ReclaimedBytes int64 `json:"reclaimedBytes"`
}

// DialogResult reports file-dialog export or backup outcome.
type DialogResult struct {
	Cancelled bool   `json:"cancelled"`
	FileName  string `json:"fileName,omitempty"`
	Message   string `json:"message,omitempty"`
}

// Service is the Wails-bound desktop backend facade.
type Service struct {
	speech        speech.Player
	ctx           context.Context
	store         *sqlite.Store
	media         *mediacache.Cache
	fetcher       *feed.Fetcher
	dataDir       string
	logPath       string
	portable      bool
	syncMu        sync.Mutex
	syncCancel    context.CancelFunc
	syncGen       atomic.Uint64
	bgStop        chan struct{}
	bgOnce        sync.Once
	cloudRun      sync.Mutex
	cloudEpoch    atomic.Uint64
	cloudStatusMu sync.RWMutex
	cloudMessage  string
}

// NewService constructs a Service wired to portable SQLite and media storage.
func NewService(store *sqlite.Store, media *mediacache.Cache, fetcher *feed.Fetcher, dataDir string, portableMode bool) *Service {
	logDir := filepath.Join(dataDir, "logs")
	_ = os.MkdirAll(logDir, 0o755)
	return &Service{
		ctx:      context.Background(),
		store:    store,
		media:    media,
		fetcher:  fetcher,
		dataDir:  dataDir,
		logPath:  filepath.Join(logDir, "rsssplat.log"),
		portable: portableMode,
		bgStop:   make(chan struct{}),
	}
}

// Startup is invoked by Wails when the desktop window initializes.
func (s *Service) Startup(ctx context.Context) {
	s.ctx = ctx
	s.logLine("info", "RSSsplat started (v%s, %s/%s)", AppVersion, runtime.GOOS, runtime.GOARCH)
	go s.autoScanLoop()
	go s.periodicSaveLoop()
	go s.cloudSyncLoop()
}

// periodicSaveLoop flushes any pending SQLite WAL changes into reader.db every 2 minutes
// so data stays durably saved even if the app crashes or the USB drive is interrupted.
func (s *Service) periodicSaveLoop() {
	ticker := time.NewTicker(2 * time.Minute)
	defer ticker.Stop()
	for {
		select {
		case <-s.bgStop:
			return
		case <-ticker.C:
			s.checkpointNow("periodic")
		}
	}
}

func (s *Service) checkpointNow(reason string) {
	if s.store == nil {
		return
	}
	flushed, err := s.store.CheckpointIfNeeded()
	if err != nil {
		s.logLine("error", "checkpoint (%s) failed: %v", reason, err)
	} else if flushed {
		s.logLine("info", "checkpoint (%s) flushed reader.db", reason)
	}
}

// Shutdown cancels active work, stops background scanning, and checkpoints SQLite for safe USB unplug.
func (s *Service) Shutdown(_ context.Context) {
	s.speech.Stop()
	s.cloudEpoch.Add(1)
	s.bgOnce.Do(func() { close(s.bgStop) })
	s.CancelSync()
	if s.store != nil {
		if err := s.store.Close(); err != nil {
			s.logLine("error", "close sqlite: %v", err)
		}
	}
	s.logLine("info", "RSSsplat shutdown cleanly")
}

func automaticRefreshDue(cfg model.Settings, last, now time.Time, wifi func() bool) bool {
	return !cfg.DisableAutoScan && now.Sub(last) >= time.Duration(cfg.ScanIntervalMinutes)*time.Minute && (!cfg.AutoRefreshWiFiOnly || wifi())
}

func (s *Service) autoScanLoop() {
	ticker := time.NewTicker(1 * time.Minute)
	defer ticker.Stop()
	lastAuto := time.Now()
	for {
		select {
		case <-s.bgStop:
			return
		case <-ticker.C:
			cfg, err := s.store.GetSettings(context.Background())
			if err != nil {
				continue
			}
			if automaticRefreshDue(cfg, lastAuto, time.Now(), network.WiFiUnmetered) {
				s.syncMu.Lock()
				busy := s.syncCancel != nil
				s.syncMu.Unlock()
				if busy {
					continue
				}
				lastAuto = time.Now()
				feeds, err := s.store.ListFeeds(context.Background())
				if err == nil && len(feeds) > 0 {
					s.runSyncMode(feeds, true)
				}
			}
		}
	}
}

func (s *Service) logLine(level, format string, args ...any) {
	// Keep log bounded (< 1 MiB) and never fail application work on log errors.
	if info, err := os.Stat(s.logPath); err == nil && info.Size() > 1024*1024 {
		_ = os.Rename(s.logPath, s.logPath+".1")
	}
	f, err := os.OpenFile(s.logPath, os.O_CREATE|os.O_APPEND|os.O_WRONLY, 0o644)
	if err != nil {
		return
	}
	defer f.Close()
	msg := fmt.Sprintf(format, args...)
	_, _ = fmt.Fprintf(f, "%s [%s] %s\n", time.Now().UTC().Format(time.RFC3339), level, msg)
}

// --- Workspace & Info ---

func (s *Service) GetAppInfo() AppInfo {
	return AppInfo{
		Name:         "RSSsplat",
		Version:      AppVersion,
		DataDir:      s.dataDir,
		Platform:     runtime.GOOS,
		Arch:         runtime.GOARCH,
		PortableMode: s.portable,
	}
}

func (s *Service) GetWorkspace() (WorkspaceSnapshot, error) {
	ctx := context.Background()
	folders, err := s.store.ListFolders(ctx)
	if err != nil {
		return WorkspaceSnapshot{}, err
	}
	feeds, err := s.store.ListFeeds(ctx)
	if err != nil {
		return WorkspaceSnapshot{}, err
	}
	tags, err := s.store.ListTags(ctx)
	if err != nil {
		return WorkspaceSnapshot{}, err
	}
	ruleList, err := s.store.ListRules(ctx)
	if err != nil {
		return WorkspaceSnapshot{}, err
	}
	cfg, err := s.store.GetSettings(ctx)
	if err != nil {
		return WorkspaceSnapshot{}, err
	}
	customLoc, _ := s.store.GetCustomLocale(ctx)
	languages, selected := executableLanguages(cfg.Locale, s.dataDir)
	if cfg.Locale != "custom" {
		customLoc = selected
	}

	allUnread := 0
	for _, fd := range feeds {
		allUnread += fd.UnreadCount
	}
	stats, _ := s.store.GetDashboardStats(ctx, cfg.InactiveFeedDays)

	cloud, _ := s.GetCloudSyncInfo()
	return WorkspaceSnapshot{
		CloudSync:    cloud,
		Info:         s.GetAppInfo(),
		Folders:      folders,
		Feeds:        feeds,
		Tags:         tags,
		Rules:        ruleList,
		Settings:     cfg,
		CustomLocale: customLoc,
		Languages:    languages,
		AllUnread:    allUnread,
		StarredCount: stats.StarredArticles,
	}, nil
}

// --- Settings ---

func (s *Service) GetSettings() (model.Settings, error) {
	return s.store.GetSettings(context.Background())
}

func (s *Service) SaveSettings(cfg model.Settings) (model.Settings, error) {
	cfg.Normalize()
	if err := s.store.SaveSettings(context.Background(), cfg); err != nil {
		return cfg, err
	}
	s.checkpointNow("settings")
	return cfg, nil
}

// --- Folders ---

func (s *Service) CreateFolder(name string, parentID int64) (model.Folder, error) {
	return s.store.CreateFolder(context.Background(), name, parentID)
}

func (s *Service) RenameFolder(id int64, name string) error {
	return s.store.RenameFolder(context.Background(), id, name)
}

func (s *Service) SetFolderExpanded(id int64, expanded bool) error {
	return s.store.SetFolderExpanded(context.Background(), id, expanded)
}

func (s *Service) DeleteFolder(id int64, deleteFeeds bool) error {
	if deleteFeeds {
		_, _ = s.store.Backup("delete-folder")
	}
	return s.store.DeleteFolder(context.Background(), id, deleteFeeds)
}

// --- Feeds ---

// AddFeed validates and adds a feed URL (attempting RSS/Atom auto-discovery if a webpage URL is supplied).
func (s *Service) AddFeed(rawURL, customTitle string, folderID int64) (model.Feed, error) {
	cleanURL, err := sanitize.ValidateExternalURL(rawURL)
	if err != nil {
		return model.Feed{}, fmt.Errorf("please enter a valid http:// or https:// feed URL")
	}
	ctx := context.Background()

	feedURL := cleanURL
	title := strings.TrimSpace(customTitle)
	siteURL := ""

	// Attempt quick discovery/title lookup; if offline, still allow adding the URL directly.
	if discURL, discTitle, discSite, discErr := s.fetcher.DiscoverFeedURL(ctx, cleanURL); discErr == nil && discURL != "" {
		feedURL = discURL
		if title == "" {
			title = discTitle
		}
		siteURL = discSite
	}
	if title == "" {
		title = feedURL
	}

	exists, err := s.store.FeedExistsByURL(ctx, feedURL)
	if err == nil && exists {
		return model.Feed{}, fmt.Errorf("this feed is already subscribed")
	}

	created, err := s.store.CreateFeed(ctx, model.Feed{
		FolderID: folderID,
		Title:    title,
		FeedURL:  feedURL,
		SiteURL:  siteURL,
	})
	if err != nil {
		return model.Feed{}, err
	}
	return created, nil
}

func (s *Service) UpdateFeed(fd model.Feed) error {
	if _, err := sanitize.ValidateExternalURL(fd.FeedURL); err != nil {
		return fmt.Errorf("invalid feed URL")
	}
	return s.store.UpdateFeed(context.Background(), fd)
}

func (s *Service) DeleteFeed(id int64) error {
	return s.store.DeleteFeed(context.Background(), id)
}

// --- Articles ---

func (s *Service) QueryArticles(q model.ArticleQuery) ([]model.Article, error) {
	return s.store.QueryArticles(context.Background(), q)
}

func (s *Service) GetArticle(id int64) (model.Article, error) {
	return s.store.GetArticle(context.Background(), id)
}

func (s *Service) OpenReadArticle(id int64) (int64, error) {
	return s.store.OpenReadArticle(context.Background(), id)
}
func (s *Service) LeaveReadArticle(id int64) (int64, error) {
	return s.store.LeaveReadArticle(context.Background(), id)
}

func (s *Service) SetArticleRead(id int64, isRead bool) error {
	return s.store.SetArticleRead(context.Background(), id, isRead)
}

func (s *Service) SetArticleStarred(id int64, starred bool) error {
	return s.store.SetArticleStarred(context.Background(), id, starred)
}

func (s *Service) DeleteArticle(id int64) error {
	return s.store.DeleteArticle(context.Background(), id)
}

func (s *Service) MarkReadByScope(scope string, targetID int64, tagName string) (int64, error) {
	return s.store.MarkReadByScope(context.Background(), scope, targetID, tagName)
}

func (s *Service) SetReadByScope(scope string, targetID int64, tagName string, read bool) (int64, error) {
	return s.store.SetReadByScope(context.Background(), scope, targetID, tagName, read)
}

// --- Tags ---

func (s *Service) ToggleArticleTag(articleID int64, tagName string) (bool, error) {
	return s.store.ToggleArticleTag(context.Background(), articleID, tagName)
}

func (s *Service) DeleteTag(tagID int64) error {
	return s.store.DeleteTag(context.Background(), tagID)
}

// --- Rules ---

func (s *Service) SaveRule(r model.Rule) (model.Rule, error) {
	if err := rules.Validate(r); err != nil {
		return r, err
	}
	return s.store.SaveRule(context.Background(), r)
}

func (s *Service) DeleteRule(id int64) error {
	return s.store.DeleteRule(context.Background(), id)
}

// RunRulesNow applies all enabled rules across existing non-deleted articles.
func (s *Service) RunRulesNow() (int, error) {
	ctx := context.Background()
	ruleList, err := s.store.ListRules(ctx)
	if err != nil {
		return 0, err
	}
	feeds, err := s.store.ListFeeds(ctx)
	if err != nil {
		return 0, err
	}
	feedFolder := make(map[int64]int64, len(feeds))
	for _, fd := range feeds {
		feedFolder[fd.ID] = fd.FolderID
	}
	articles, err := s.store.QueryArticles(ctx, model.ArticleQuery{Scope: "all", Limit: 1000})
	if err != nil {
		return 0, err
	}
	affected := 0
	for _, art := range articles {
		res := rules.Evaluate(ruleList, rules.EvalContext{Article: art, FolderID: feedFolder[art.FeedID]})
		if len(res.MatchedRuleIDs) == 0 {
			continue
		}
		affected++
		for _, tag := range res.AddTags {
			_ = s.store.AddTagToArticle(ctx, art.ID, tag)
		}
		if res.Star && !art.IsStarred {
			_ = s.store.SetArticleStarred(ctx, art.ID, true)
		}
		if res.MarkRead && !art.IsRead {
			_ = s.store.SetArticleRead(ctx, art.ID, true)
		}
		if res.Delete {
			_ = s.store.DeleteArticle(ctx, art.ID)
		}
	}
	return affected, nil
}

// --- Feed Sync ---

func (s *Service) SyncAllFeeds() (model.SyncSummary, error) {
	feeds, err := s.store.ListFeeds(context.Background())
	if err != nil {
		return model.SyncSummary{}, err
	}
	return s.runSync(feeds), nil
}

func (s *Service) SyncFeed(feedID int64) (model.SyncSummary, error) {
	fd, err := s.store.GetFeed(context.Background(), feedID)
	if err != nil {
		return model.SyncSummary{}, err
	}
	return s.runSync([]model.Feed{fd}), nil
}

func (s *Service) SyncFolder(folderID int64) (model.SyncSummary, error) {
	feeds, err := s.store.ListFeeds(context.Background())
	if err != nil {
		return model.SyncSummary{}, err
	}
	var filtered []model.Feed
	for _, fd := range feeds {
		if fd.FolderID == folderID {
			filtered = append(filtered, fd)
		}
	}
	return s.runSync(filtered), nil
}

func (s *Service) CancelSync() {
	s.syncMu.Lock()
	cancel := s.syncCancel
	s.syncCancel = nil
	s.syncMu.Unlock()
	if cancel != nil {
		cancel()
	}
}

func (s *Service) runSync(feeds []model.Feed) model.SyncSummary { return s.runSyncMode(feeds, false) }

func (s *Service) runSyncMode(feeds []model.Feed, automatic bool) model.SyncSummary {
	s.syncMu.Lock()
	if automatic && s.syncCancel != nil {
		s.syncMu.Unlock()
		return model.SyncSummary{Cancelled: true}
	}
	gen := s.syncGen.Add(1)
	opID := fmt.Sprintf("sync-%d", gen)
	syncCtx, cancel := context.WithCancel(context.Background())
	if s.syncCancel != nil {
		s.syncCancel()
	}
	s.syncCancel = cancel
	s.syncMu.Unlock()
	defer func() {
		cancel()
		s.syncMu.Lock()
		if s.syncGen.Load() == gen {
			s.syncCancel = nil
		}
		s.syncMu.Unlock()
	}()

	cfg, err := s.store.GetSettings(syncCtx)
	if err != nil {
		cfg = model.DefaultSettings()
	}

	if automatic && cfg.AutoRefreshWiFiOnly {
		if !network.WiFiUnmetered() {
			return model.SyncSummary{Cancelled: true}
		}
		go func() {
			ticker := time.NewTicker(5 * time.Second)
			defer ticker.Stop()
			for {
				select {
				case <-syncCtx.Done():
					return
				case <-ticker.C:
					if !network.WiFiUnmetered() {
						cancel()
						return
					}
				}
			}
		}()
	}
	s.emitEvent("sync:progress", feed.ProgressEvent{OperationID: opID, Total: len(feeds)})
	summary := s.fetcher.SyncFeeds(syncCtx, opID, feeds, cfg, func(ev feed.ProgressEvent) {
		if s.syncGen.Load() != gen {
			return
		}
		s.emitEvent("sync:progress", ev)
	})
	if s.syncGen.Load() == gen {
		s.checkpointNow("sync")
		s.emitEvent("sync:done", summary)
	}
	return summary
}

func (s *Service) emitEvent(name string, payload any) {
	defer func() { _ = recover() }()
	if s.ctx != nil && s.ctx != context.Background() {
		wailsruntime.EventsEmit(s.ctx, name, payload)
	}
}

// --- Stats & Cache ---

func (s *Service) GetDashboardStats() (model.DashboardStats, error) {
	ctx := context.Background()
	cfg, _ := s.store.GetSettings(ctx)
	st, err := s.store.GetDashboardStats(ctx, cfg.InactiveFeedDays)
	if err != nil {
		return st, err
	}
	if s.media != nil {
		if mst, err := s.media.Stats(); err == nil {
			st.MediaCacheBytes = mst.TotalBytes
			st.MediaFileCount = mst.FileCount
		}
	}
	return st, nil
}

func (s *Service) PruneMediaCache(clearUnpinned bool) (PruneResult, error) {
	ctx := context.Background()
	pinned, err := s.store.ListPinnedMediaFiles(ctx)
	if err != nil {
		return PruneResult{}, err
	}
	var maxBytes int64
	if !clearUnpinned {
		cfg, _ := s.store.GetSettings(ctx)
		maxBytes = int64(cfg.MediaCacheMaxMB) * 1024 * 1024
	}
	removed, reclaimed, err := s.media.Prune(maxBytes, pinned)
	return PruneResult{RemovedFiles: removed, ReclaimedBytes: reclaimed}, err
}

// --- Safe External URL Opening ---

func (s *Service) OpenExternalURL(rawURL string) error {
	clean, err := sanitize.ValidateExternalURL(rawURL)
	if err != nil {
		return err
	}
	if s.ctx != nil && s.ctx != context.Background() {
		wailsruntime.BrowserOpenURL(s.ctx, clean)
	}
	return nil
}

// --- Native File-Picker Imports & Exports (no renderer-supplied paths) ---

func (s *Service) ImportOPMLDialog() (model.ImportSummary, error) {
	path, err := wailsruntime.OpenFileDialog(s.ctx, wailsruntime.OpenDialogOptions{
		Title: "Import Feed Subscriptions (OPML)",
		Filters: []wailsruntime.FileFilter{
			{DisplayName: "OPML / XML Files (*.opml, *.xml)", Pattern: "*.opml;*.xml"},
			{DisplayName: "All Files (*.*)", Pattern: "*.*"},
		},
	})
	if err != nil {
		return model.ImportSummary{}, err
	}
	if path == "" {
		return model.ImportSummary{}, nil
	}
	f, err := os.Open(path)
	if err != nil {
		return model.ImportSummary{}, err
	}
	defer f.Close()
	return s.ImportOPMLReader(f)
}

// ImportOPMLReader imports parsed OPML entries into SQLite (callable directly in tests).
func (s *Service) ImportOPMLReader(r io.Reader) (model.ImportSummary, error) {
	entries, warnings, err := portable.ParseOPML(r)
	if err != nil {
		return model.ImportSummary{}, err
	}
	return s.importFeedEntries(entries, warnings)
}

func (s *Service) ImportFirefoxBookmarksDialog() (model.ImportSummary, error) {
	path, err := wailsruntime.OpenFileDialog(s.ctx, wailsruntime.OpenDialogOptions{
		Title: "Import Firefox Bookmarks (HTML)",
		Filters: []wailsruntime.FileFilter{
			{DisplayName: "HTML Files (*.html, *.htm)", Pattern: "*.html;*.htm"},
		},
	})
	if err != nil {
		return model.ImportSummary{}, err
	}
	if path == "" {
		return model.ImportSummary{}, nil
	}
	f, err := os.Open(path)
	if err != nil {
		return model.ImportSummary{}, err
	}
	defer f.Close()
	entries, warnings, err := portable.ParseFirefoxBookmarksHTML(f)
	if err != nil {
		return model.ImportSummary{}, err
	}
	return s.importFeedEntries(entries, warnings)
}

func (s *Service) importFeedEntries(entries []portable.OPMLFeed, warnings []string) (model.ImportSummary, error) {
	ctx := context.Background()
	cfg, _ := s.store.GetSettings(ctx)
	sum := model.ImportSummary{Warnings: warnings}

	for _, entry := range entries {
		var folderID int64
		for _, seg := range entry.FolderPath {
			folder, created, err := s.store.EnsureFolder(ctx, seg, folderID)
			if err != nil {
				continue
			}
			if created {
				sum.FoldersAdded++
			}
			folderID = folder.ID
		}

		exists, _ := s.store.FeedExistsByURL(ctx, entry.FeedURL)
		if exists {
			if cfg.SkipExistingOPML {
				sum.FeedsSkipped++
				continue
			}
			sum.FeedsSkipped++
			continue
		}

		_, err := s.store.CreateFeed(ctx, model.Feed{
			FolderID: folderID,
			Title:    entry.Title,
			FeedURL:  entry.FeedURL,
			SiteURL:  entry.SiteURL,
		})
		if err != nil {
			sum.Warnings = append(sum.Warnings, fmt.Sprintf("skipped %s: %v", entry.Title, err))
			continue
		}
		sum.FeedsAdded++
	}
	s.checkpointNow("import-feeds")
	return sum, nil
}

func (s *Service) ExportOPMLDialog() (DialogResult, error) {
	path, err := wailsruntime.SaveFileDialog(s.ctx, wailsruntime.SaveDialogOptions{
		Title:           "Export Feed Subscriptions (OPML)",
		DefaultFilename: "rsssplat-subscriptions.opml",
		Filters: []wailsruntime.FileFilter{
			{DisplayName: "OPML Files (*.opml)", Pattern: "*.opml"},
		},
	})
	if err != nil {
		return DialogResult{}, err
	}
	if path == "" {
		return DialogResult{Cancelled: true}, nil
	}
	ctx := context.Background()
	folders, err := s.store.ListFolders(ctx)
	if err != nil {
		return DialogResult{}, err
	}
	feeds, err := s.store.ListFeeds(ctx)
	if err != nil {
		return DialogResult{}, err
	}
	data, err := portable.ExportOPML(folders, feeds)
	if err != nil {
		return DialogResult{}, err
	}
	if err := WriteFileAtomic(path, data); err != nil {
		return DialogResult{}, err
	}
	return DialogResult{FileName: filepath.Base(path), Message: fmt.Sprintf("Exported %d feeds", len(feeds))}, nil
}

func (s *Service) ImportRulesDialog() (model.ImportSummary, error) {
	path, err := wailsruntime.OpenFileDialog(s.ctx, wailsruntime.OpenDialogOptions{
		Title: "Import Rules (JSON)",
		Filters: []wailsruntime.FileFilter{
			{DisplayName: "JSON Files (*.json)", Pattern: "*.json"},
		},
	})
	if err != nil {
		return model.ImportSummary{}, err
	}
	if path == "" {
		return model.ImportSummary{}, nil
	}
	f, err := os.Open(path)
	if err != nil {
		return model.ImportSummary{}, err
	}
	defer f.Close()
	parsed, warnings, err := portable.ParseRulesJSON(f)
	if err != nil {
		return model.ImportSummary{}, err
	}
	sum := model.ImportSummary{Warnings: warnings}
	for _, r := range parsed {
		if _, err := s.store.SaveRule(context.Background(), r); err == nil {
			sum.RulesAdded++
		}
	}
	s.checkpointNow("import-rules")
	return sum, nil
}

func (s *Service) ExportRulesDialog() (DialogResult, error) {
	path, err := wailsruntime.SaveFileDialog(s.ctx, wailsruntime.SaveDialogOptions{
		Title:           "Export Rules (JSON)",
		DefaultFilename: "rsssplat-rules.json",
		Filters: []wailsruntime.FileFilter{
			{DisplayName: "JSON Files (*.json)", Pattern: "*.json"},
		},
	})
	if err != nil {
		return DialogResult{}, err
	}
	if path == "" {
		return DialogResult{Cancelled: true}, nil
	}
	ruleList, err := s.store.ListRules(context.Background())
	if err != nil {
		return DialogResult{}, err
	}
	data, err := portable.ExportRulesJSON(ruleList)
	if err != nil {
		return DialogResult{}, err
	}
	if err := WriteFileAtomic(path, data); err != nil {
		return DialogResult{}, err
	}
	return DialogResult{FileName: filepath.Base(path), Message: fmt.Sprintf("Exported %d rules", len(ruleList))}, nil
}

func (s *Service) ImportLocaleDialog() (DialogResult, error) {
	path, err := wailsruntime.OpenFileDialog(s.ctx, wailsruntime.OpenDialogOptions{
		Title: "Import Locale File (JSON)",
		Filters: []wailsruntime.FileFilter{
			{DisplayName: "JSON Files (*.json)", Pattern: "*.json"},
		},
	})
	if err != nil {
		return DialogResult{}, err
	}
	if path == "" {
		return DialogResult{Cancelled: true}, nil
	}
	f, err := os.Open(path)
	if err != nil {
		return DialogResult{}, err
	}
	defer f.Close()
	raw, err := io.ReadAll(io.LimitReader(f, 2*1024*1024))
	if err != nil {
		return DialogResult{}, err
	}
	var dict map[string]string
	if err := json.Unmarshal(raw, &dict); err != nil {
		return DialogResult{}, fmt.Errorf("invalid locale JSON: %w", err)
	}
	if err := s.store.SaveCustomLocale(context.Background(), dict); err != nil {
		return DialogResult{}, err
	}
	return DialogResult{FileName: filepath.Base(path), Message: fmt.Sprintf("Loaded %d locale keys", len(dict))}, nil
}

func (s *Service) ExportLocaleTemplateDialog() (DialogResult, error) {
	path, err := wailsruntime.SaveFileDialog(s.ctx, wailsruntime.SaveDialogOptions{
		Title:           "Save Locale Template (JSON)",
		DefaultFilename: "rsssplat-locale-en_US.json",
		Filters: []wailsruntime.FileFilter{
			{DisplayName: "JSON Files (*.json)", Pattern: "*.json"},
		},
	})
	if err != nil {
		return DialogResult{}, err
	}
	if path == "" {
		return DialogResult{Cancelled: true}, nil
	}
	data := englishLocaleTemplate
	if err := WriteFileAtomic(path, data); err != nil {
		return DialogResult{}, err
	}
	return DialogResult{FileName: filepath.Base(path), Message: "Saved locale template"}, nil
}

// --- Destructive Bulk Actions (Backup First) ---

func (s *Service) DeleteAllFeedsAndFolders() (DialogResult, error) {
	bkp, err := s.store.Backup("before-delete-feeds")
	if err != nil {
		return DialogResult{}, fmt.Errorf("backup failed before delete: %w", err)
	}
	if err := s.store.DeleteAllFeedsAndFolders(context.Background()); err != nil {
		return DialogResult{}, err
	}
	return DialogResult{FileName: filepath.Base(bkp), Message: "Deleted all feeds and folders (backup saved)"}, nil
}

func (s *Service) DeleteAllRules() (DialogResult, error) {
	bkp, err := s.store.Backup("before-delete-rules")
	if err != nil {
		return DialogResult{}, fmt.Errorf("backup failed before delete: %w", err)
	}
	if err := s.store.DeleteAllRules(context.Background()); err != nil {
		return DialogResult{}, err
	}
	return DialogResult{FileName: filepath.Base(bkp), Message: "Deleted all rules (backup saved)"}, nil
}

func (s *Service) CreateBackupNow() (DialogResult, error) {
	bkp, err := s.store.Backup("manual")
	if err != nil {
		return DialogResult{}, err
	}
	return DialogResult{FileName: filepath.Base(bkp), Message: "Snapshot saved to data/backups/"}, nil
}

// EraseAllLocalData clears SQLite tables, cached media files, backup snapshots, and local logs.
// Intended for resetting a shared computer or preparing a portable USB drive for handoff.
func (s *Service) EraseAllLocalData() (DialogResult, error) {
	s.CancelSync()
	_ = s.DisconnectCloudSync()
	if err := s.store.ResetAllData(context.Background()); err != nil {
		return DialogResult{}, fmt.Errorf("reset database: %w", err)
	}
	var failedDirs []string
	for _, sub := range []string{"media", "backups", "logs"} {
		dir := filepath.Join(s.dataDir, sub)
		entries, err := os.ReadDir(dir)
		if err != nil {
			continue
		}
		for _, e := range entries {
			if rmErr := os.RemoveAll(filepath.Join(dir, e.Name())); rmErr != nil {
				failedDirs = append(failedDirs, sub)
				break
			}
		}
	}
	if len(failedDirs) > 0 {
		return DialogResult{}, fmt.Errorf("database cleared, but could not remove all files in: %s", strings.Join(failedDirs, ", "))
	}
	return DialogResult{Message: "Erased all local feeds, articles, settings, cached images, backups, and logs."}, nil
}
