package sqlite

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strings"
	"sync"
	"time"

	_ "modernc.org/sqlite"

	"rsssplat/internal/core/model"
)

var mediaRefRe = regexp.MustCompile(`/local-media/([a-f0-9]{64}\.(?:png|jpg|webp|gif|ico))`)

// Store wraps the portable SQLite database for RSSsplat.
type Store struct {
	db           *sql.DB
	dbPath       string
	dataDir      string
	readGraceMu  sync.Mutex
	activeReadID int64
}

// Open opens (or initializes) reader.db inside dataDir.
func Open(dataDir string) (*Store, error) {
	if err := os.MkdirAll(dataDir, 0o755); err != nil {
		return nil, fmt.Errorf("create data dir: %w", err)
	}
	dbPath := filepath.Join(dataDir, "reader.db")
	db, err := sql.Open("sqlite", dbPath)
	if err != nil {
		return nil, fmt.Errorf("open sqlite: %w", err)
	}
	// Single connection serializes writes cleanly across worker goroutines without SQLITE_BUSY.
	db.SetMaxOpenConns(1)
	db.SetMaxIdleConns(1)

	pragmas := []string{
		"PRAGMA foreign_keys = ON;",
		"PRAGMA journal_mode = WAL;",
		"PRAGMA synchronous = FULL;",
		"PRAGMA busy_timeout = 5000;",
	}
	for _, p := range pragmas {
		if _, err := db.Exec(p); err != nil {
			_ = db.Close()
			return nil, fmt.Errorf("apply pragma %q: %w", p, err)
		}
	}

	s := &Store{db: db, dbPath: dbPath, dataDir: dataDir}
	if err := s.migrate(); err != nil {
		_ = db.Close()
		return nil, err
	}
	return s, nil
}

// CheckpointIfNeeded flushes any pending WAL transactions directly into reader.db
// (identical to a clean close) without closing the connection.
// When idle (no pending WAL bytes), it performs zero disk writes to minimize flash-drive wear.
func (s *Store) CheckpointIfNeeded() (bool, error) {
	if s.db == nil {
		return false, nil
	}
	info, err := os.Stat(s.dbPath + "-wal")
	if err != nil || info.Size() == 0 {
		return false, nil
	}
	var busy, logFrames, checkpointed int
	if err := s.db.QueryRow("PRAGMA wal_checkpoint(TRUNCATE);").Scan(&busy, &logFrames, &checkpointed); err != nil {
		return false, fmt.Errorf("wal checkpoint: %w", err)
	}
	return true, nil
}

// Close checkpoints WAL cleanly into reader.db for safe flash-drive removal, then closes the DB.
func (s *Store) Close() error {
	if s.db == nil {
		return nil
	}
	s.readGraceMu.Lock()
	id := s.activeReadID
	s.readGraceMu.Unlock()
	_, graceErr := s.LeaveReadArticle(context.Background(), id)
	_, _ = s.db.Exec("PRAGMA wal_checkpoint(TRUNCATE);")
	return errors.Join(graceErr, s.db.Close())
}

// DBPath returns the path to reader.db.
func (s *Store) DBPath() string {
	return s.dbPath
}

// Backup writes a consistent snapshot into data/backups/ and retains the 10 most recent backups.
func (s *Store) Backup(label string) (string, error) {
	backupDir := filepath.Join(s.dataDir, "backups")
	if err := os.MkdirAll(backupDir, 0o755); err != nil {
		return "", err
	}
	cleanLabel := sanitizeLabel(label)
	name := fmt.Sprintf("reader-%s-%s.db", cleanLabel, time.Now().UTC().Format("20060102-150405"))
	dest := filepath.Join(backupDir, name)
	if _, err := s.db.Exec("VACUUM INTO ?", dest); err != nil {
		return "", fmt.Errorf("vacuum backup: %w", err)
	}
	s.pruneBackups(backupDir, 10)
	return dest, nil
}

func (s *Store) pruneBackups(dir string, keep int) {
	entries, err := os.ReadDir(dir)
	if err != nil || len(entries) <= keep {
		return
	}
	var files []os.DirEntry
	for _, e := range entries {
		if !e.IsDir() && strings.HasSuffix(e.Name(), ".db") {
			files = append(files, e)
		}
	}
	if len(files) <= keep {
		return
	}
	sort.Slice(files, func(i, j int) bool {
		return files[i].Name() < files[j].Name()
	})
	for _, f := range files[:len(files)-keep] {
		_ = os.Remove(filepath.Join(dir, f.Name()))
	}
}

func sanitizeLabel(s string) string {
	var b strings.Builder
	for _, r := range strings.ToLower(s) {
		if (r >= 'a' && r <= 'z') || (r >= '0' && r <= '9') || r == '-' || r == '_' {
			b.WriteRune(r)
		}
	}
	if b.Len() == 0 {
		return "snapshot"
	}
	return b.String()
}

func (s *Store) migrate() error {
	schema := `
 CREATE TABLE IF NOT EXISTS cloud_meta(name TEXT PRIMARY KEY,value TEXT NOT NULL);
 CREATE TABLE IF NOT EXISTS cloud_records(kind TEXT NOT NULL,record_key TEXT NOT NULL,record TEXT NOT NULL,PRIMARY KEY(kind,record_key));
 CREATE TABLE IF NOT EXISTS cloud_ignored(feed_url TEXT PRIMARY KEY);

	CREATE TABLE IF NOT EXISTS schema_meta (
		key TEXT PRIMARY KEY,
		value TEXT NOT NULL
	);

	CREATE TABLE IF NOT EXISTS folders (
		id INTEGER PRIMARY KEY AUTOINCREMENT,
		name TEXT NOT NULL,
		parent_id INTEGER NOT NULL DEFAULT 0,
		sort_order INTEGER NOT NULL DEFAULT 0,
		expanded INTEGER NOT NULL DEFAULT 1,
		created_at INTEGER NOT NULL
	);

	CREATE TABLE IF NOT EXISTS feeds (
		id INTEGER PRIMARY KEY AUTOINCREMENT,
		folder_id INTEGER NOT NULL DEFAULT 0,
		title TEXT NOT NULL,
		feed_url TEXT NOT NULL UNIQUE,
		site_url TEXT NOT NULL DEFAULT '',
		description TEXT NOT NULL DEFAULT '',
		favicon_file TEXT NOT NULL DEFAULT '',
		etag TEXT NOT NULL DEFAULT '',
		last_modified TEXT NOT NULL DEFAULT '',
		scan_interval_mins INTEGER NOT NULL DEFAULT 0,
		max_items INTEGER NOT NULL DEFAULT 0,
		last_fetched_at INTEGER NOT NULL DEFAULT 0,
		last_item_at INTEGER NOT NULL DEFAULT 0,
		last_error TEXT NOT NULL DEFAULT '',
		error_count INTEGER NOT NULL DEFAULT 0,
		sort_order INTEGER NOT NULL DEFAULT 0,
		created_at INTEGER NOT NULL
	);

	CREATE TABLE IF NOT EXISTS articles (
		id INTEGER PRIMARY KEY AUTOINCREMENT,
		feed_id INTEGER NOT NULL REFERENCES feeds(id) ON DELETE CASCADE,
		guid TEXT NOT NULL,
		title TEXT NOT NULL,
		url TEXT NOT NULL DEFAULT '',
		author TEXT NOT NULL DEFAULT '',
		summary TEXT NOT NULL DEFAULT '',
		content_html TEXT NOT NULL DEFAULT '',
		thumbnail_file TEXT NOT NULL DEFAULT '',
		published_at INTEGER NOT NULL,
		fetched_at INTEGER NOT NULL,
		is_read INTEGER NOT NULL DEFAULT 0,
		is_starred INTEGER NOT NULL DEFAULT 0,
		is_deleted INTEGER NOT NULL DEFAULT 0,
		UNIQUE(feed_id, guid)
	);
	CREATE TABLE IF NOT EXISTS read_grace (article_id INTEGER PRIMARY KEY REFERENCES articles(id) ON DELETE CASCADE, hide_after INTEGER NOT NULL);
	CREATE INDEX IF NOT EXISTS idx_articles_feed_pub ON articles(feed_id, published_at DESC);
	CREATE INDEX IF NOT EXISTS idx_articles_pub ON articles(published_at DESC);
	CREATE INDEX IF NOT EXISTS idx_articles_read ON articles(is_read, is_deleted);
	CREATE INDEX IF NOT EXISTS idx_articles_star ON articles(is_starred, is_deleted);

	CREATE TABLE IF NOT EXISTS tags (
		id INTEGER PRIMARY KEY AUTOINCREMENT,
		name TEXT NOT NULL UNIQUE COLLATE NOCASE,
		color TEXT NOT NULL DEFAULT '#3b82f6'
	);

	CREATE TABLE IF NOT EXISTS article_tags (
		article_id INTEGER NOT NULL REFERENCES articles(id) ON DELETE CASCADE,
		tag_id INTEGER NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
		PRIMARY KEY(article_id, tag_id)
	);
	CREATE INDEX IF NOT EXISTS idx_article_tags_tag ON article_tags(tag_id);

	CREATE TABLE IF NOT EXISTS rules (
		id INTEGER PRIMARY KEY AUTOINCREMENT,
		name TEXT NOT NULL,
		enabled INTEGER NOT NULL DEFAULT 1,
		priority INTEGER NOT NULL DEFAULT 0,
		match_mode TEXT NOT NULL DEFAULT 'all',
		conditions_json TEXT NOT NULL,
		actions_json TEXT NOT NULL,
		created_at INTEGER NOT NULL
	);

	CREATE TABLE IF NOT EXISTS settings (
		key TEXT PRIMARY KEY,
		value_json TEXT NOT NULL
	);
	`
	if _, err := s.db.Exec(schema); err != nil {
		return fmt.Errorf("migrate schema: %w", err)
	}
	var ver string
	_ = s.db.QueryRow(`SELECT value FROM schema_meta WHERE key = 'version'`).Scan(&ver)
	if ver == "" || ver == "1" || ver == "2" {
		tx, err := s.db.Begin()
		if err != nil {
			return err
		}
		defer tx.Rollback()
		// Re-fetch saved entries once after upgrading so enclosures and normalized
		// media URLs can be recovered even when the publisher's feed is unchanged.
		if ver != "" {
			if _, err = tx.Exec(`UPDATE feeds SET etag = '', last_modified = ''`); err != nil {
				return err
			}
		}
		if _, err = tx.Exec(`INSERT OR REPLACE INTO schema_meta(key, value) VALUES ('version', '3')`); err != nil {
			return err
		}
		return tx.Commit()
	}
	return nil
}

// --- Settings & Locales ---

func (s *Store) GetSettings(ctx context.Context) (model.Settings, error) {
	def := model.DefaultSettings()
	var raw string
	err := s.db.QueryRowContext(ctx, `SELECT value_json FROM settings WHERE key = 'app_settings'`).Scan(&raw)
	if errors.Is(err, sql.ErrNoRows) {
		return def, nil
	}
	if err != nil {
		return def, err
	}
	merged := def
	if err := json.Unmarshal([]byte(raw), &merged); err != nil {
		return def, err
	}
	merged.Normalize()
	return merged, nil
}

func (s *Store) SaveSettings(ctx context.Context, cfg model.Settings) error {
	cfg.Normalize()
	raw, err := json.Marshal(cfg)
	if err != nil {
		return err
	}
	_, err = s.db.ExecContext(ctx, `
		INSERT INTO settings(key, value_json) VALUES ('app_settings', ?)
		ON CONFLICT(key) DO UPDATE SET value_json = excluded.value_json
	`, string(raw))
	return err
}

func (s *Store) GetCustomLocale(ctx context.Context) (map[string]string, error) {
	var raw string
	err := s.db.QueryRowContext(ctx, `SELECT value_json FROM settings WHERE key = 'custom_locale'`).Scan(&raw)
	if errors.Is(err, sql.ErrNoRows) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	var m map[string]string
	if err := json.Unmarshal([]byte(raw), &m); err != nil {
		return nil, err
	}
	return m, nil
}

func (s *Store) SaveCustomLocale(ctx context.Context, dict map[string]string) error {
	raw, err := json.Marshal(dict)
	if err != nil {
		return err
	}
	_, err = s.db.ExecContext(ctx, `
		INSERT INTO settings(key, value_json) VALUES ('custom_locale', ?)
		ON CONFLICT(key) DO UPDATE SET value_json = excluded.value_json
	`, string(raw))
	return err
}

// --- Folders ---

func (s *Store) ListFolders(ctx context.Context) ([]model.Folder, error) {
	rows, err := s.db.QueryContext(ctx, `SELECT id, name, parent_id, sort_order, expanded, created_at FROM folders ORDER BY sort_order ASC, LOWER(name) ASC`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []model.Folder{}
	for rows.Next() {
		var f model.Folder
		var exp int
		if err := rows.Scan(&f.ID, &f.Name, &f.ParentID, &f.SortOrder, &exp, &f.CreatedAt); err != nil {
			return nil, err
		}
		f.Expanded = exp != 0
		out = append(out, f)
	}
	return out, rows.Err()
}

func (s *Store) EnsureFolder(ctx context.Context, name string, parentID int64) (model.Folder, bool, error) {
	clean := strings.TrimSpace(name)
	if clean == "" {
		return model.Folder{}, false, fmt.Errorf("folder name is required")
	}
	var f model.Folder
	var exp int
	err := s.db.QueryRowContext(ctx,
		`SELECT id, name, parent_id, sort_order, expanded, created_at FROM folders WHERE LOWER(name)=LOWER(?) AND parent_id=? LIMIT 1`,
		clean, parentID,
	).Scan(&f.ID, &f.Name, &f.ParentID, &f.SortOrder, &exp, &f.CreatedAt)
	if err == nil {
		f.Expanded = exp != 0
		return f, false, nil
	}
	if !errors.Is(err, sql.ErrNoRows) {
		return model.Folder{}, false, err
	}
	created, err := s.CreateFolder(ctx, clean, parentID)
	return created, true, err
}

func (s *Store) CreateFolder(ctx context.Context, name string, parentID int64) (model.Folder, error) {
	clean := strings.TrimSpace(name)
	if clean == "" {
		return model.Folder{}, fmt.Errorf("folder name is required")
	}
	now := model.NowUnix()
	res, err := s.db.ExecContext(ctx, `INSERT INTO folders(name, parent_id, sort_order, expanded, created_at) VALUES (?, ?, 0, 1, ?)`, clean, parentID, now)
	if err != nil {
		return model.Folder{}, err
	}
	id, _ := res.LastInsertId()
	return model.Folder{ID: id, Name: clean, ParentID: parentID, Expanded: true, CreatedAt: now}, nil
}

func (s *Store) RenameFolder(ctx context.Context, id int64, name string) error {
	clean := strings.TrimSpace(name)
	if clean == "" {
		return fmt.Errorf("folder name is required")
	}
	_, err := s.db.ExecContext(ctx, `UPDATE folders SET name = ? WHERE id = ?`, clean, id)
	return err
}

func (s *Store) SetFolderExpanded(ctx context.Context, id int64, expanded bool) error {
	v := 0
	if expanded {
		v = 1
	}
	_, err := s.db.ExecContext(ctx, `UPDATE folders SET expanded = ? WHERE id = ?`, v, id)
	return err
}

func (s *Store) DeleteFolder(ctx context.Context, id int64, deleteFeeds bool) error {
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	if deleteFeeds {
		if _, err := tx.ExecContext(ctx, `DELETE FROM feeds WHERE folder_id = ?`, id); err != nil {
			return err
		}
	} else {
		if _, err := tx.ExecContext(ctx, `UPDATE feeds SET folder_id = 0 WHERE folder_id = ?`, id); err != nil {
			return err
		}
	}
	if _, err := tx.ExecContext(ctx, `UPDATE folders SET parent_id = 0 WHERE parent_id = ?`, id); err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx, `DELETE FROM folders WHERE id = ?`, id); err != nil {
		return err
	}
	return tx.Commit()
}

// --- Feeds ---

func (s *Store) ListFeeds(ctx context.Context) ([]model.Feed, error) {
	q := `
	SELECT f.id, f.folder_id, f.title, f.feed_url, f.site_url, f.description, f.favicon_file,
	       f.etag, f.last_modified, f.scan_interval_mins, f.max_items,
	       f.last_fetched_at, f.last_item_at, f.last_error, f.error_count, f.sort_order, f.created_at,
	       COALESCE(SUM(CASE WHEN a.is_read = 0 AND a.is_deleted = 0 THEN 1 ELSE 0 END), 0) AS unread_count,
	       COALESCE(SUM(CASE WHEN a.is_deleted = 0 THEN 1 ELSE 0 END), 0) AS total_count
	FROM feeds f
	LEFT JOIN articles a ON a.feed_id = f.id
	GROUP BY f.id
	ORDER BY f.sort_order ASC, LOWER(f.title) ASC
	`
	rows, err := s.db.QueryContext(ctx, q)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []model.Feed{}
	for rows.Next() {
		var f model.Feed
		if err := rows.Scan(
			&f.ID, &f.FolderID, &f.Title, &f.FeedURL, &f.SiteURL, &f.Description, &f.FaviconFile,
			&f.ETag, &f.LastModified, &f.ScanIntervalMins, &f.MaxItems,
			&f.LastFetchedAt, &f.LastItemAt, &f.LastError, &f.ErrorCount, &f.SortOrder, &f.CreatedAt,
			&f.UnreadCount, &f.TotalCount,
		); err != nil {
			return nil, err
		}
		out = append(out, f)
	}
	return out, rows.Err()
}

func (s *Store) GetFeed(ctx context.Context, id int64) (model.Feed, error) {
	var f model.Feed
	err := s.db.QueryRowContext(ctx, `
		SELECT id, folder_id, title, feed_url, site_url, description, favicon_file,
		       etag, last_modified, scan_interval_mins, max_items,
		       last_fetched_at, last_item_at, last_error, error_count, sort_order, created_at
		FROM feeds WHERE id = ?
	`, id).Scan(
		&f.ID, &f.FolderID, &f.Title, &f.FeedURL, &f.SiteURL, &f.Description, &f.FaviconFile,
		&f.ETag, &f.LastModified, &f.ScanIntervalMins, &f.MaxItems,
		&f.LastFetchedAt, &f.LastItemAt, &f.LastError, &f.ErrorCount, &f.SortOrder, &f.CreatedAt,
	)
	return f, err
}

func (s *Store) FeedExistsByURL(ctx context.Context, feedURL string) (bool, error) {
	var count int
	err := s.db.QueryRowContext(ctx, `SELECT COUNT(1) FROM feeds WHERE LOWER(feed_url) = LOWER(?)`, strings.TrimSpace(feedURL)).Scan(&count)
	return count > 0, err
}

func (s *Store) CreateFeed(ctx context.Context, f model.Feed) (model.Feed, error) {
	now := model.NowUnix()
	if f.Title == "" {
		f.Title = f.FeedURL
	}
	res, err := s.db.ExecContext(ctx, `
		INSERT INTO feeds(folder_id, title, feed_url, site_url, description, favicon_file, scan_interval_mins, max_items, sort_order, created_at)
		VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
	`, f.FolderID, f.Title, strings.TrimSpace(f.FeedURL), f.SiteURL, f.Description, f.FaviconFile, f.ScanIntervalMins, f.MaxItems, f.SortOrder, now)
	if err != nil {
		return model.Feed{}, err
	}
	f.ID, _ = res.LastInsertId()
	f.CreatedAt = now
	_, _ = s.db.ExecContext(ctx, "DELETE FROM cloud_ignored WHERE feed_url=?", f.FeedURL)
	return f, nil
}

func (s *Store) UpdateFeed(ctx context.Context, f model.Feed) error {
	_, err := s.db.ExecContext(ctx, `
		UPDATE feeds SET folder_id=?, title=?, feed_url=?, site_url=?, description=?, scan_interval_mins=?, max_items=?
		WHERE id=?
	`, f.FolderID, strings.TrimSpace(f.Title), strings.TrimSpace(f.FeedURL), f.SiteURL, f.Description, f.ScanIntervalMins, f.MaxItems, f.ID)
	return err
}

func (s *Store) UpdateFeedSyncState(ctx context.Context, feedID int64, title, siteURL, desc, faviconFile, etag, lastMod string, fetchedAt, lastItemAt int64, lastErr string) error {
	errInc := 0
	if lastErr != "" {
		errInc = 1
	}
	_, err := s.db.ExecContext(ctx, `
		UPDATE feeds SET
			title = CASE WHEN ? != '' AND (title = feed_url OR title = '') THEN ? ELSE title END,
			site_url = CASE WHEN ? != '' THEN ? ELSE site_url END,
			description = CASE WHEN ? != '' THEN ? ELSE description END,
			favicon_file = CASE WHEN ? != '' THEN ? ELSE favicon_file END,
			etag = ?,
			last_modified = ?,
			last_fetched_at = ?,
			last_item_at = CASE WHEN ? > last_item_at THEN ? ELSE last_item_at END,
			last_error = ?,
			error_count = CASE WHEN ? = '' THEN 0 ELSE error_count + ? END
		WHERE id = ?
	`, title, title, siteURL, siteURL, desc, desc, faviconFile, faviconFile, etag, lastMod, fetchedAt, lastItemAt, lastItemAt, lastErr, lastErr, errInc, feedID)
	return err
}

func (s *Store) DeleteFeed(ctx context.Context, id int64) error {
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	if _, err = tx.ExecContext(ctx, "INSERT OR IGNORE INTO cloud_ignored(feed_url) SELECT feed_url FROM feeds WHERE id=?", id); err != nil {
		return err
	}
	if _, err = tx.ExecContext(ctx, "DELETE FROM feeds WHERE id=?", id); err != nil {
		return err
	}
	return tx.Commit()
}

func (s *Store) DeleteAllFeedsAndFolders(ctx context.Context) error {
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	if _, err := tx.ExecContext(ctx, "INSERT OR IGNORE INTO cloud_ignored(feed_url) SELECT feed_url FROM feeds"); err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx, `DELETE FROM articles`); err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx, `DELETE FROM feeds`); err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx, `DELETE FROM folders`); err != nil {
		return err
	}
	return tx.Commit()
}

// --- Articles ---

// UpsertArticle inserts a new article or refreshes content/published_at of an existing one
// without disturbing read, starred, deleted, or tag state.
// Returns (articleID, isNew, error).
func (s *Store) UpsertArticle(ctx context.Context, a model.Article) (int64, bool, error) {
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return 0, false, err
	}
	defer tx.Rollback()
	var id int64
	fresh := false
	err = tx.QueryRowContext(ctx, "SELECT id FROM articles WHERE feed_id=? AND guid=?", a.FeedID, a.GUID).Scan(&id)
	if err == nil {
		_, err = tx.ExecContext(ctx, `UPDATE articles SET title=?,url=?,author=?,summary=?,content_html=?,thumbnail_file=CASE WHEN ?!='' THEN ? ELSE thumbnail_file END,published_at=? WHERE id=?`, a.Title, a.URL, a.Author, a.Summary, a.ContentHTML, a.ThumbnailFile, a.ThumbnailFile, a.PublishedAt, id)
	} else if errors.Is(err, sql.ErrNoRows) {
		var result sql.Result
		result, err = tx.ExecContext(ctx, `INSERT INTO articles(feed_id,guid,title,url,author,summary,content_html,thumbnail_file,published_at,fetched_at,is_read,is_starred,is_deleted) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)`, a.FeedID, a.GUID, a.Title, a.URL, a.Author, a.Summary, a.ContentHTML, a.ThumbnailFile, a.PublishedAt, a.FetchedAt, boolToInt(a.IsRead), boolToInt(a.IsStarred), boolToInt(a.IsDeleted))
		if err == nil {
			id, _ = result.LastInsertId()
			fresh = true
		}
	}
	if err != nil {
		return 0, false, err
	}
	if fresh {
		if err = cloudRestoreArticle(ctx, tx, id); err != nil {
			return 0, false, err
		}
	}
	if err = tx.Commit(); err != nil {
		return 0, false, err
	}
	if fresh {
		for _, name := range a.Tags {
			_ = s.AddTagToArticle(ctx, id, name)
		}
	}
	return id, fresh, nil
}

// PruneFeedArticles removes oldest non-starred articles exceeding maxKeep for one feed.
func (s *Store) PruneFeedArticles(ctx context.Context, feedID int64, maxKeep int) error {
	if maxKeep <= 0 {
		return nil
	}
	path, cloudErr := s.CloudPath(ctx)
	if cloudErr != nil {
		return cloudErr
	}
	if path != "" {
		_, err := s.db.ExecContext(ctx, `UPDATE articles SET content_html='',summary=? WHERE feed_id=? AND is_starred=0 AND id NOT IN (SELECT id FROM articles WHERE feed_id=? AND is_deleted=0 ORDER BY published_at DESC,id DESC LIMIT ?)`, CloudPlaceholder, feedID, feedID, maxKeep)
		return err
	}
	_, err := s.db.ExecContext(ctx, `
		DELETE FROM articles
		WHERE feed_id = ? AND is_starred = 0 AND id NOT IN (
			SELECT id FROM articles
			WHERE feed_id = ? AND is_deleted = 0
			ORDER BY published_at DESC, id DESC
			LIMIT ?
		)
	`, feedID, feedID, maxKeep)
	return err
}

func (s *Store) QueryArticles(ctx context.Context, q model.ArticleQuery) ([]model.Article, error) {
	where := []string{"a.is_deleted = 0"}
	args := []any{}

	switch q.Scope {
	case "starred":
		where = append(where, "a.is_starred = 1")
	case "feed":
		where = append(where, "a.feed_id = ?")
		args = append(args, q.TargetID)
	case "folder":
		where = append(where, "f.folder_id = ?")
		args = append(args, q.TargetID)
	case "tag":
		where = append(where, `EXISTS (
			SELECT 1 FROM article_tags at2
			JOIN tags t2 ON t2.id = at2.tag_id
			WHERE at2.article_id = a.id AND LOWER(t2.name) = LOWER(?)
		)`)
		args = append(args, q.TagName)
	}

	if q.StarredOnly {
		where = append(where, "a.is_starred = 1")
	}
	if q.UnreadOnly {
		s.readGraceMu.Lock()
		active := s.activeReadID
		s.readGraceMu.Unlock()
		where = append(where, "(a.is_read = 0 OR EXISTS (SELECT 1 FROM read_grace g WHERE g.article_id=a.id AND (g.hide_after>? OR g.article_id=?)))")
		args = append(args, time.Now().UnixMilli(), active)
	}
	if q.ReadOnly {
		where = append(where, "a.is_read = 1")
	}
	if q.MaxAgeDays > 0 {
		cutoff := time.Now().UTC().Add(-time.Duration(q.MaxAgeDays) * 24 * time.Hour).Unix()
		where = append(where, "a.published_at >= ?")
		args = append(args, cutoff)
	}
	if strings.TrimSpace(q.Search) != "" {
		like := "%" + strings.TrimSpace(q.Search) + "%"
		where = append(where, "(a.title LIKE ? OR a.summary LIKE ? OR a.author LIKE ? OR f.title LIKE ?)")
		args = append(args, like, like, like, like)
	}

	orderDir := "DESC"
	tieDir := "ASC"
	if q.Sort == "oldest" {
		orderDir = "ASC"
		tieDir = "DESC"
	}
	limit := q.Limit
	if limit <= 0 || limit > 1000 {
		limit = 500
	}
	offset := q.Offset
	if offset < 0 {
		offset = 0
	}

	sqlStr := fmt.Sprintf(`
		SELECT a.id, a.feed_id, f.title, f.favicon_file, a.guid, a.title, a.url, a.author,
		       a.summary, a.content_html, a.thumbnail_file, a.published_at, a.fetched_at,
		       a.is_read, a.is_starred, a.is_deleted, COALESCE((SELECT hide_after FROM read_grace WHERE article_id=a.id),0)
		FROM articles a
		JOIN feeds f ON f.id = a.feed_id
		WHERE %s
		ORDER BY a.published_at %s, a.id %s
		LIMIT ? OFFSET ?
	`, strings.Join(where, " AND "), orderDir, tieDir)

	args = append(args, limit, offset)
	rows, err := s.db.QueryContext(ctx, sqlStr, args...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	articles := []model.Article{}
	var ids []int64
	for rows.Next() {
		var a model.Article
		var rInt, sInt, dInt int
		if err := rows.Scan(
			&a.ID, &a.FeedID, &a.FeedTitle, &a.FeedFaviconFile, &a.GUID, &a.Title, &a.URL, &a.Author,
			&a.Summary, &a.ContentHTML, &a.ThumbnailFile, &a.PublishedAt, &a.FetchedAt,
			&rInt, &sInt, &dInt, &a.ReadHideAfter,
		); err != nil {
			return nil, err
		}
		a.IsRead = rInt != 0
		a.IsStarred = sInt != 0
		a.IsDeleted = dInt != 0
		a.Tags = []string{}
		articles = append(articles, a)
		ids = append(ids, a.ID)
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}

	if len(ids) > 0 {
		tagMap, err := s.loadTagsForArticles(ctx, ids)
		if err == nil {
			for i := range articles {
				if tags, ok := tagMap[articles[i].ID]; ok {
					articles[i].Tags = tags
				}
			}
		}
	}
	return articles, nil
}

func (s *Store) loadTagsForArticles(ctx context.Context, ids []int64) (map[int64][]string, error) {
	placeholders := make([]string, len(ids))
	args := make([]any, len(ids))
	for i, id := range ids {
		placeholders[i] = "?"
		args[i] = id
	}
	q := fmt.Sprintf(`
		SELECT at.article_id, t.name
		FROM article_tags at
		JOIN tags t ON t.id = at.tag_id
		WHERE at.article_id IN (%s)
		ORDER BY LOWER(t.name) ASC
	`, strings.Join(placeholders, ","))
	rows, err := s.db.QueryContext(ctx, q, args...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make(map[int64][]string)
	for rows.Next() {
		var aid int64
		var name string
		if err := rows.Scan(&aid, &name); err == nil {
			out[aid] = append(out[aid], name)
		}
	}
	return out, rows.Err()
}

func (s *Store) GetArticle(ctx context.Context, id int64) (model.Article, error) {
	var a model.Article
	var rInt, sInt, dInt int
	err := s.db.QueryRowContext(ctx, `
		SELECT a.id, a.feed_id, f.title, f.favicon_file, a.guid, a.title, a.url, a.author,
		       a.summary, a.content_html, a.thumbnail_file, a.published_at, a.fetched_at,
		       a.is_read, a.is_starred, a.is_deleted, COALESCE((SELECT hide_after FROM read_grace WHERE article_id=a.id),0)
		FROM articles a
		JOIN feeds f ON f.id = a.feed_id
		WHERE a.id = ?
	`, id).Scan(
		&a.ID, &a.FeedID, &a.FeedTitle, &a.FeedFaviconFile, &a.GUID, &a.Title, &a.URL, &a.Author,
		&a.Summary, &a.ContentHTML, &a.ThumbnailFile, &a.PublishedAt, &a.FetchedAt,
		&rInt, &sInt, &dInt, &a.ReadHideAfter,
	)
	if err != nil {
		return a, err
	}
	a.IsRead = rInt != 0
	a.IsStarred = sInt != 0
	a.IsDeleted = dInt != 0
	tagMap, _ := s.loadTagsForArticles(ctx, []int64{id})
	if tags, ok := tagMap[id]; ok {
		a.Tags = tags
	} else {
		a.Tags = []string{}
	}
	return a, nil
}

func (s *Store) SetArticleRead(ctx context.Context, id int64, isRead bool) error {
	return s.cloudSetState(ctx, id, "is_read", isRead)
}

func (s *Store) SetArticleStarred(ctx context.Context, id int64, starred bool) error {
	return s.cloudSetState(ctx, id, "is_starred", starred)
}

func (s *Store) DeleteArticle(ctx context.Context, id int64) error {
	_, err := s.db.ExecContext(ctx, `UPDATE articles SET is_deleted = 1, is_read = 1 WHERE id = ?`, id)
	return err
}

func (s *Store) MarkReadByScope(ctx context.Context, scope string, targetID int64, tagName string) (int64, error) {
	return s.SetReadByScope(ctx, scope, targetID, tagName, true)
}

// SetReadByScope changes all saved, non-deleted entries in the requested scope,
// independent of reader filters or pagination, and captures optional sync state.
func (s *Store) SetReadByScope(ctx context.Context, scope string, targetID int64, tagName string, read bool) (int64, error) {
	clause, args, err := readGraceScope(scope, targetID, tagName)
	if err != nil {
		return 0, err
	}
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return 0, err
	}
	defer tx.Rollback()
	value := 0
	if read {
		value = 1
	}
	updateArgs := append([]any{value}, args...)
	updateArgs = append(updateArgs, value)
	res, err := tx.ExecContext(ctx, "UPDATE articles SET is_read=? WHERE id IN (SELECT a.id FROM articles a JOIN feeds f ON f.id=a.feed_id WHERE "+clause+" AND a.is_deleted=0) AND is_read<>?", updateArgs...)
	if err != nil {
		return 0, err
	}
	// Explicit bulk actions cancel delayed hiding, even for already-read entries.
	if _, err = tx.ExecContext(ctx, "DELETE FROM read_grace WHERE article_id IN (SELECT a.id FROM articles a JOIN feeds f ON f.id=a.feed_id WHERE "+clause+")", args...); err != nil {
		return 0, err
	}
	n, err := res.RowsAffected()
	if err != nil {
		return 0, err
	}
	if !read {
		rows, e := tx.QueryContext(ctx, "SELECT a.id FROM articles a JOIN feeds f ON f.id=a.feed_id WHERE "+clause+" AND a.is_deleted=0", args...)
		if e != nil {
			return 0, e
		}
		var ids []int64
		for rows.Next() {
			var id int64
			if e = rows.Scan(&id); e != nil {
				rows.Close()
				return 0, e
			}
			ids = append(ids, id)
		}
		e = rows.Err()
		rows.Close()
		if e != nil {
			return 0, e
		}
		for _, id := range ids {
			if e = cloudUnreadIntent(ctx, tx, id); e != nil {
				return 0, e
			}
		}
	}
	if err = s.cloudCapture(ctx, tx); err != nil {
		return 0, err
	}
	return n, tx.Commit()
}

// --- Tags ---

func (s *Store) ListTags(ctx context.Context) ([]model.Tag, error) {
	rows, err := s.db.QueryContext(ctx, `
		SELECT t.id, t.name, t.color,
		       COALESCE(SUM(CASE WHEN a.is_deleted = 0 THEN 1 ELSE 0 END), 0) AS cnt
		FROM tags t
		LEFT JOIN article_tags at ON at.tag_id = t.id
		LEFT JOIN articles a ON a.id = at.article_id
		GROUP BY t.id
		ORDER BY LOWER(t.name) ASC
	`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []model.Tag{}
	for rows.Next() {
		var t model.Tag
		if err := rows.Scan(&t.ID, &t.Name, &t.Color, &t.Count); err != nil {
			return nil, err
		}
		out = append(out, t)
	}
	return out, rows.Err()
}

func (s *Store) AddTagToArticle(ctx context.Context, articleID int64, tagName string) error {
	clean := strings.TrimSpace(tagName)
	if clean == "" {
		return nil
	}
	if _, err := s.db.ExecContext(ctx, `INSERT OR IGNORE INTO tags(name) VALUES (?)`, clean); err != nil {
		return err
	}
	var tagID int64
	if err := s.db.QueryRowContext(ctx, `SELECT id FROM tags WHERE LOWER(name) = LOWER(?)`, clean).Scan(&tagID); err != nil {
		return err
	}
	_, err := s.db.ExecContext(ctx, `INSERT OR IGNORE INTO article_tags(article_id, tag_id) VALUES (?, ?)`, articleID, tagID)
	return err
}

func (s *Store) RemoveTagFromArticle(ctx context.Context, articleID int64, tagName string) error {
	_, err := s.db.ExecContext(ctx, `
		DELETE FROM article_tags
		WHERE article_id = ? AND tag_id IN (SELECT id FROM tags WHERE LOWER(name) = LOWER(?))
	`, articleID, strings.TrimSpace(tagName))
	return err
}

func (s *Store) ToggleArticleTag(ctx context.Context, articleID int64, tagName string) (bool, error) {
	clean := strings.TrimSpace(tagName)
	if clean == "" {
		return false, nil
	}
	var exists int
	err := s.db.QueryRowContext(ctx, `
		SELECT COUNT(1) FROM article_tags at
		JOIN tags t ON t.id = at.tag_id
		WHERE at.article_id = ? AND LOWER(t.name) = LOWER(?)
	`, articleID, clean).Scan(&exists)
	if err != nil {
		return false, err
	}
	if exists > 0 {
		return false, s.RemoveTagFromArticle(ctx, articleID, clean)
	}
	return true, s.AddTagToArticle(ctx, articleID, clean)
}

func (s *Store) DeleteTag(ctx context.Context, tagID int64) error {
	_, err := s.db.ExecContext(ctx, `DELETE FROM tags WHERE id = ?`, tagID)
	return err
}

// --- Rules ---

func (s *Store) ListRules(ctx context.Context) ([]model.Rule, error) {
	rows, err := s.db.QueryContext(ctx, `SELECT id, name, enabled, priority, match_mode, conditions_json, actions_json, created_at FROM rules ORDER BY priority ASC, id ASC`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []model.Rule{}
	for rows.Next() {
		var r model.Rule
		var en int
		var condJSON, actJSON string
		if err := rows.Scan(&r.ID, &r.Name, &en, &r.Priority, &r.MatchMode, &condJSON, &actJSON, &r.CreatedAt); err != nil {
			return nil, err
		}
		r.Enabled = en != 0
		_ = json.Unmarshal([]byte(condJSON), &r.Conditions)
		_ = json.Unmarshal([]byte(actJSON), &r.Actions)
		out = append(out, r)
	}
	return out, rows.Err()
}

func (s *Store) SaveRule(ctx context.Context, r model.Rule) (model.Rule, error) {
	condJSON, err := json.Marshal(r.Conditions)
	if err != nil {
		return r, err
	}
	actJSON, err := json.Marshal(r.Actions)
	if err != nil {
		return r, err
	}
	if r.ID == 0 {
		r.CreatedAt = model.NowUnix()
		res, err := s.db.ExecContext(ctx, `
			INSERT INTO rules(name, enabled, priority, match_mode, conditions_json, actions_json, created_at)
			VALUES (?, ?, ?, ?, ?, ?, ?)
		`, r.Name, boolToInt(r.Enabled), r.Priority, r.MatchMode, string(condJSON), string(actJSON), r.CreatedAt)
		if err != nil {
			return r, err
		}
		r.ID, _ = res.LastInsertId()
		return r, nil
	}
	_, err = s.db.ExecContext(ctx, `
		UPDATE rules SET name=?, enabled=?, priority=?, match_mode=?, conditions_json=?, actions_json=?
		WHERE id=?
	`, r.Name, boolToInt(r.Enabled), r.Priority, r.MatchMode, string(condJSON), string(actJSON), r.ID)
	return r, err
}

func (s *Store) DeleteRule(ctx context.Context, id int64) error {
	_, err := s.db.ExecContext(ctx, `DELETE FROM rules WHERE id = ?`, id)
	return err
}

func (s *Store) DeleteAllRules(ctx context.Context) error {
	_, err := s.db.ExecContext(ctx, `DELETE FROM rules`)
	return err
}

// ResetAllData wipes all application tables, compacts the DB with VACUUM, and checkpoints WAL.
func (s *Store) ResetAllData(ctx context.Context) error {
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	for _, stmt := range []string{
		`DELETE FROM article_tags`,
		`DELETE FROM tags`,
		`DELETE FROM articles`,
		`DELETE FROM feeds`,
		`DELETE FROM folders`,
		`DELETE FROM rules`,
		`DELETE FROM settings`,
		`DELETE FROM cloud_records`,
		`DELETE FROM cloud_ignored`,
		`DELETE FROM cloud_meta`,
	} {
		if _, err := tx.ExecContext(ctx, stmt); err != nil {
			return err
		}
	}
	if err := tx.Commit(); err != nil {
		return err
	}
	_, _ = s.db.ExecContext(ctx, `VACUUM;`)
	_, _ = s.db.ExecContext(ctx, `PRAGMA wal_checkpoint(TRUNCATE);`)
	return nil
}

// --- Pinned Media & Statistics ---

// ListPinnedMediaFiles returns all favicons and media files referenced by starred articles.
func (s *Store) ListPinnedMediaFiles(ctx context.Context) (map[string]bool, error) {
	pinned := make(map[string]bool)
	rows, err := s.db.QueryContext(ctx, `SELECT favicon_file FROM feeds WHERE favicon_file != ''`)
	if err == nil {
		for rows.Next() {
			var f string
			if rows.Scan(&f) == nil && f != "" {
				pinned[f] = true
			}
		}
		rows.Close()
	}

	arows, err := s.db.QueryContext(ctx, `SELECT thumbnail_file, content_html FROM articles WHERE is_starred = 1 AND is_deleted = 0`)
	if err == nil {
		for arows.Next() {
			var thumb, htmlStr string
			if arows.Scan(&thumb, &htmlStr) == nil {
				if thumb != "" {
					pinned[thumb] = true
				}
				for _, m := range mediaRefRe.FindAllStringSubmatch(htmlStr, -1) {
					if len(m) == 2 {
						pinned[m[1]] = true
					}
				}
			}
		}
		arows.Close()
	}
	return pinned, nil
}

func (s *Store) GetDashboardStats(ctx context.Context, inactiveDays int) (model.DashboardStats, error) {
	var st model.DashboardStats
	st.DailyVolume = []model.DailyBucket{}
	st.TopFeeds = []model.FeedStat{}
	st.InactiveList = []model.FeedStat{}
	st.ErrorFeeds = []model.FeedStat{}

	_ = s.db.QueryRowContext(ctx, `SELECT COUNT(1) FROM feeds`).Scan(&st.TotalFeeds)
	_ = s.db.QueryRowContext(ctx, `SELECT COUNT(1) FROM folders`).Scan(&st.TotalFolders)
	_ = s.db.QueryRowContext(ctx, `SELECT COUNT(1) FROM articles WHERE is_deleted = 0`).Scan(&st.TotalArticles)
	_ = s.db.QueryRowContext(ctx, `SELECT COUNT(1) FROM articles WHERE is_read = 0 AND is_deleted = 0`).Scan(&st.UnreadArticles)
	_ = s.db.QueryRowContext(ctx, `SELECT COUNT(1) FROM articles WHERE is_starred = 1 AND is_deleted = 0`).Scan(&st.StarredArticles)
	_ = s.db.QueryRowContext(ctx, `SELECT COUNT(1) FROM tags`).Scan(&st.TotalTags)
	_ = s.db.QueryRowContext(ctx, `SELECT COUNT(1) FROM rules`).Scan(&st.TotalRules)

	if info, err := os.Stat(s.dbPath); err == nil {
		st.DatabaseBytes = info.Size()
	}

	// Daily article volume over last 14 days
	since := time.Now().UTC().Add(-14 * 24 * time.Hour).Unix()
	drows, err := s.db.QueryContext(ctx, `
		SELECT strftime('%Y-%m-%d', published_at, 'unixepoch') AS day, COUNT(1)
		FROM articles
		WHERE is_deleted = 0 AND published_at >= ?
		GROUP BY day
		ORDER BY day ASC
	`, since)
	if err == nil {
		for drows.Next() {
			var b model.DailyBucket
			if drows.Scan(&b.Day, &b.Count) == nil {
				st.DailyVolume = append(st.DailyVolume, b)
			}
		}
		drows.Close()
	}

	// Per-feed breakdown
	cutoff := time.Now().UTC().Add(-time.Duration(inactiveDays) * 24 * time.Hour).Unix()
	frows, err := s.db.QueryContext(ctx, `
		SELECT f.id, f.title, f.favicon_file, f.last_item_at, f.last_error,
		       COALESCE(SUM(CASE WHEN a.is_deleted = 0 THEN 1 ELSE 0 END), 0) AS total_cnt,
		       COALESCE(SUM(CASE WHEN a.is_read = 0 AND a.is_deleted = 0 THEN 1 ELSE 0 END), 0) AS unread_cnt,
		       COALESCE(SUM(CASE WHEN a.is_starred = 1 AND a.is_deleted = 0 THEN 1 ELSE 0 END), 0) AS star_cnt
		FROM feeds f
		LEFT JOIN articles a ON a.feed_id = f.id
		GROUP BY f.id
		ORDER BY total_cnt DESC, LOWER(f.title) ASC
	`)
	if err == nil {
		for frows.Next() {
			var fs model.FeedStat
			if frows.Scan(&fs.FeedID, &fs.Title, &fs.FaviconFile, &fs.LastItemAt, &fs.LastError, &fs.TotalArticles, &fs.UnreadCount, &fs.StarredCount) == nil {
				fs.IsInactive = fs.LastItemAt > 0 && fs.LastItemAt < cutoff
				if len(st.TopFeeds) < 15 {
					st.TopFeeds = append(st.TopFeeds, fs)
				}
				if fs.IsInactive {
					st.InactiveFeeds++
					st.InactiveList = append(st.InactiveList, fs)
				}
				if fs.LastError != "" {
					st.ErrorFeeds = append(st.ErrorFeeds, fs)
				}
			}
		}
		frows.Close()
	}

	return st, nil
}

func boolToInt(b bool) int {
	if b {
		return 1
	}
	return 0
}
