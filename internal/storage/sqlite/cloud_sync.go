package sqlite

import (
	"context"
	"crypto/rand"
	"crypto/sha256"
	"database/sql"
	"encoding/hex"
	"encoding/json"
	"errors"
	"os"
	"runtime"
	"strconv"
	"time"

	"rsssplat/internal/core/syncfile"
)

const CloudPlaceholder = "This entry is in your shared reading list. Refresh its feed to download the text."

func (s *Store) cloudMeta(ctx context.Context, key string) (string, error) {
	var value string
	e := s.db.QueryRowContext(ctx, "SELECT value FROM cloud_meta WHERE name=?", key).Scan(&value)
	if errors.Is(e, sql.ErrNoRows) {
		return "", nil
	}
	return value, e
}
func (s *Store) CloudPath(ctx context.Context) (string, error) { return s.cloudMeta(ctx, "path") }
func (s *Store) SetCloudPath(ctx context.Context, path string) error {
	_, e := s.db.ExecContext(ctx, "INSERT OR REPLACE INTO cloud_meta(name,value) VALUES('path',?)", path)
	return e
}
func cloudRecord(ctx context.Context, tx *sql.Tx, kind, key string) (syncfile.Record, bool, error) {
	var raw string
	e := tx.QueryRowContext(ctx, "SELECT record FROM cloud_records WHERE kind=? AND record_key=?", kind, key).Scan(&raw)
	if errors.Is(e, sql.ErrNoRows) {
		return syncfile.Record{}, false, nil
	}
	if e != nil {
		return syncfile.Record{}, false, e
	}
	var record syncfile.Record
	e = json.Unmarshal([]byte(raw), &record)
	if e == nil {
		e = syncfile.Valid(record)
	}
	return record, true, e
}
func cloudPut(ctx context.Context, tx *sql.Tx, r syncfile.Record) error {
	raw, e := json.Marshal(r)
	if e != nil {
		return e
	}
	_, e = tx.ExecContext(ctx, "INSERT OR REPLACE INTO cloud_records(kind,record_key,record) VALUES(?,?,?)", r.Kind, r.Key, string(raw))
	return e
}
func cloudActor(ctx context.Context, tx *sql.Tx) (string, error) {
	var seed string
	e := tx.QueryRowContext(ctx, "SELECT value FROM cloud_meta WHERE name='seed'").Scan(&seed)
	if errors.Is(e, sql.ErrNoRows) {
		var random [16]byte
		if _, e = rand.Read(random[:]); e != nil {
			return "", e
		}
		seed = hex.EncodeToString(random[:])
		_, e = tx.ExecContext(ctx, "INSERT INTO cloud_meta(name,value) VALUES('seed',?)", seed)
	}
	if e != nil {
		return "", e
	}
	host, _ := os.Hostname()
	id := sha256.Sum256([]byte(seed + "\n" + host + "\n" + runtime.GOOS + "\n" + os.Getenv("USER") + os.Getenv("USERNAME")))
	return "desktop-" + hex.EncodeToString(id[:16]), nil
}
func cloudChange(ctx context.Context, tx *sql.Tx, kind, key string, value syncfile.Value, forceUnread ...bool) error {
	old, exists, e := cloudRecord(ctx, tx, kind, key)
	if e != nil {
		return e
	}
	force := kind == "read" && value.Bool != nil && !*value.Bool && len(forceUnread) > 0 && forceUnread[0]
	if exists {
		same := syncfile.Fingerprint(old.Value) == syncfile.Fingerprint(value)
		if kind == "read" || kind == "star" {
			same = *old.Value.Bool == *value.Bool
		}
		if same && !force {
			return nil
		}
	} else if !force && (kind == "read" || kind == "star") && !*value.Bool {
		return nil
	}
	actor, e := cloudActor(ctx, tx)
	if e != nil {
		return e
	}
	var raw string
	e = tx.QueryRowContext(ctx, "SELECT value FROM cloud_meta WHERE name='sequence'").Scan(&raw)
	if e != nil && !errors.Is(e, sql.ErrNoRows) {
		return e
	}
	sequence, _ := strconv.ParseInt(raw, 10, 64)
	sequence++
	if sequence <= old.Clock[actor] {
		sequence = old.Clock[actor] + 1
	}
	record, e := syncfile.Change(old, kind, key, value, actor, sequence, time.Now().UnixMilli())
	if e != nil {
		return e
	}
	if e = cloudPut(ctx, tx, record); e != nil {
		return e
	}
	_, e = tx.ExecContext(ctx, "INSERT OR REPLACE INTO cloud_meta(name,value) VALUES('sequence',?)", strconv.FormatInt(sequence, 10))
	return e
}
func cloudArticleValue(ctx context.Context, tx *sql.Tx, id int64) (syncfile.Value, bool, bool, error) {
	var v syncfile.Value
	var read, star int
	e := tx.QueryRowContext(ctx, "SELECT f.feed_url,a.guid,a.url,a.title,a.published_at,a.is_read,a.is_starred FROM articles a JOIN feeds f ON f.id=a.feed_id WHERE a.id=?", id).Scan(&v.Feed, &v.GUID, &v.URL, &v.Title, &v.Published, &read, &star)
	return v, read != 0, star != 0, e
}
func cloudJournalArticle(ctx context.Context, tx *sql.Tx, id int64) error {
	v, read, star, e := cloudArticleValue(ctx, tx, id)
	if errors.Is(e, sql.ErrNoRows) {
		return nil
	}
	if e != nil {
		return e
	}
	key := syncfile.ArticleKey(v.Feed, v.GUID, v.URL)
	v.Bool = &read
	if e = cloudChange(ctx, tx, "read", key, v); e != nil {
		return e
	}
	v.Bool = &star
	return cloudChange(ctx, tx, "star", key, v)
}

// Explicit unread is a new intent even if this device already shows unread.
// Automatic snapshots and reopening already-read entries stay no-ops.
func cloudUnreadIntent(ctx context.Context, tx *sql.Tx, id int64) error {
	v, _, _, err := cloudArticleValue(ctx, tx, id)
	if errors.Is(err, sql.ErrNoRows) {
		return nil
	}
	if err != nil {
		return err
	}
	unread := false
	v.Bool = &unread
	return cloudChange(ctx, tx, "read", syncfile.ArticleKey(v.Feed, v.GUID, v.URL), v, true)
}

func (s *Store) cloudCapture(ctx context.Context, tx *sql.Tx) error {
	rows, e := tx.QueryContext(ctx, "SELECT f.feed_url,f.title,coalesce(d.name,'') FROM feeds f LEFT JOIN folders d ON d.id=f.folder_id")
	if e != nil {
		return e
	}
	var feeds []syncfile.Value
	for rows.Next() {
		var v syncfile.Value
		if e = rows.Scan(&v.Feed, &v.Title, &v.Folder); e != nil {
			rows.Close()
			return e
		}
		feeds = append(feeds, v)
	}
	e = rows.Err()
	rows.Close()
	if e != nil {
		return e
	}
	for _, v := range feeds {
		if e = cloudChange(ctx, tx, "feed", v.Feed, v); e != nil {
			return e
		}
	}
	rows, e = tx.QueryContext(ctx, "SELECT id FROM articles WHERE is_deleted=0")
	if e != nil {
		return e
	}
	var ids []int64
	for rows.Next() {
		var id int64
		if e = rows.Scan(&id); e != nil {
			rows.Close()
			return e
		}
		ids = append(ids, id)
		if len(ids) > 500000 {
			rows.Close()
			return errors.New("too many cached articles for a sync snapshot")
		}
	}
	e = rows.Err()
	rows.Close()
	if e != nil {
		return e
	}
	for _, id := range ids {
		v, _, _, valueErr := cloudArticleValue(ctx, tx, id)
		if valueErr != nil {
			return valueErr
		}
		if v.Published < 0 {
			v.Published = 0
		}
		if e = cloudChange(ctx, tx, "entry", syncfile.ArticleKey(v.Feed, v.GUID, v.URL), v); e != nil {
			return e
		}
		if e = cloudJournalArticle(ctx, tx, id); e != nil {
			return e
		}
	}
	return nil
}
func cloudSnapshot(ctx context.Context, tx *sql.Tx) (syncfile.Document, error) {
	d := syncfile.Empty()
	rows, e := tx.QueryContext(ctx, "SELECT record FROM cloud_records")
	if e != nil {
		return d, e
	}
	defer rows.Close()
	for rows.Next() {
		var raw string
		var r syncfile.Record
		if e = rows.Scan(&raw); e != nil {
			return d, e
		}
		if e = json.Unmarshal([]byte(raw), &r); e != nil {
			return d, e
		}
		if e = syncfile.Valid(r); e != nil {
			return d, e
		}
		d.Records = append(d.Records, r)
		if len(d.Records) > syncfile.MaxRecords {
			return d, errors.New("too many sync records")
		}
	}
	return d, rows.Err()
}
func (s *Store) CloudSnapshot(ctx context.Context) (syncfile.Document, error) {
	tx, e := s.db.BeginTx(ctx, nil)
	if e != nil {
		return syncfile.Empty(), e
	}
	defer tx.Rollback()
	if e = s.cloudCapture(ctx, tx); e != nil {
		return syncfile.Empty(), e
	}
	d, e := cloudSnapshot(ctx, tx)
	if e != nil {
		return d, e
	}
	return d, tx.Commit()
}
func cloudRestoreArticle(ctx context.Context, tx *sql.Tx, id int64) error {
	v, _, _, e := cloudArticleValue(ctx, tx, id)
	if e != nil {
		return e
	}
	key := syncfile.ArticleKey(v.Feed, v.GUID, v.URL)
	for _, kind := range []string{"read", "star"} {
		r, exists, e := cloudRecord(ctx, tx, kind, key)
		if e != nil {
			return e
		}
		if exists {
			column := "is_read"
			if kind == "star" {
				column = "is_starred"
			}
			if _, e = tx.ExecContext(ctx, "UPDATE articles SET "+column+"=? WHERE id=?", boolToInt(*r.Value.Bool), id); e != nil {
				return e
			}
		}
	}
	return nil
}
func (s *Store) CloudMerge(ctx context.Context, incoming syncfile.Document) (syncfile.Document, error) {
	tx, e := s.db.BeginTx(ctx, nil)
	if e != nil {
		return syncfile.Empty(), e
	}
	defer tx.Rollback()
	if e = s.cloudCapture(ctx, tx); e != nil {
		return syncfile.Empty(), e
	}
	local, e := cloudSnapshot(ctx, tx)
	if e != nil {
		return local, e
	}
	merged, e := syncfile.Merge(local, incoming)
	if e != nil {
		return local, e
	}
	if _, e = syncfile.Encode(merged); e != nil {
		return local, e
	}
	for _, r := range merged.Records {
		if e = cloudPut(ctx, tx, r); e != nil {
			return local, e
		}
	}
	for _, r := range merged.Records {
		if r.Kind != "feed" {
			continue
		}
		v := r.Value

		var ignored int
		e = tx.QueryRowContext(ctx, "SELECT count(*) FROM cloud_ignored WHERE feed_url=?", v.Feed).Scan(&ignored)
		if e != nil {
			return local, e
		}
		if ignored != 0 {
			continue
		}
		folder := int64(0)
		if v.Folder != "" {
			e = tx.QueryRowContext(ctx, "SELECT id FROM folders WHERE name=? AND parent_id=0 LIMIT 1", v.Folder).Scan(&folder)
			if errors.Is(e, sql.ErrNoRows) {
				res, err := tx.ExecContext(ctx, "INSERT INTO folders(name,parent_id,sort_order,expanded,created_at) VALUES(?,0,0,1,?)", v.Folder, time.Now().Unix())
				if err != nil {
					return local, err
				}
				folder, _ = res.LastInsertId()
			} else if e != nil {
				return local, e
			}
		}
		_, e = tx.ExecContext(ctx, "INSERT INTO feeds(feed_url,title,folder_id,created_at) VALUES(?,?,?,?) ON CONFLICT(feed_url) DO UPDATE SET title=excluded.title,folder_id=excluded.folder_id", v.Feed, v.Title, folder, time.Now().Unix())
		if e != nil {
			return local, e
		}

	}
	for _, r := range merged.Records {
		if r.Kind != "entry" {
			continue
		}
		v := r.Value
		var feedID int64
		err := tx.QueryRowContext(ctx, "SELECT id FROM feeds WHERE feed_url=?", v.Feed).Scan(&feedID)
		if errors.Is(err, sql.ErrNoRows) {
			continue
		}
		if err != nil {
			return local, err
		}
		var existing int64
		identity, match := "guid", v.GUID
		if match == "" {
			identity, match = "url", v.URL
		}
		err = tx.QueryRowContext(ctx, "SELECT id FROM articles WHERE feed_id=? AND "+identity+"=? LIMIT 1", feedID, match).Scan(&existing)
		if errors.Is(err, sql.ErrNoRows) {
			guid := v.GUID
			if guid == "" {
				guid = v.URL
			}
			_, err = tx.ExecContext(ctx, "INSERT INTO articles(feed_id,guid,title,url,summary,content_html,published_at,fetched_at) VALUES(?,?,?,?,?,'',?,?)", feedID, guid, v.Title, v.URL, CloudPlaceholder, v.Published, time.Now().Unix())
		} else if err == nil {
			_, err = tx.ExecContext(ctx, "UPDATE articles SET published_at=?,title=?,url=? WHERE id=?", v.Published, v.Title, v.URL, existing)
		}
		if err != nil {
			return local, err
		}
	}
	for _, r := range merged.Records {
		if r.Kind != "read" && r.Kind != "star" {
			continue
		}
		v := r.Value

		column := "is_read"
		if r.Kind == "star" {
			column = "is_starred"
		}
		identity, match := "guid", v.GUID
		if match == "" {
			identity, match = "url", v.URL
		}
		_, e = tx.ExecContext(ctx, "UPDATE articles SET "+column+"=? WHERE feed_id IN (SELECT id FROM feeds WHERE feed_url=?) AND "+identity+"=?", boolToInt(*v.Bool), v.Feed, match)
		if e != nil {
			return local, e
		}
	}
	if e = tx.Commit(); e != nil {
		return local, e
	}
	return merged, nil
}
func (s *Store) CloudPosition(ctx context.Context, id int64, position int) error {
	if position < 0 || position > 10000 {
		return errors.New("invalid reading position")
	}
	tx, e := s.db.BeginTx(ctx, nil)
	if e != nil {
		return e
	}
	defer tx.Rollback()
	v, _, _, e := cloudArticleValue(ctx, tx, id)
	if e != nil {
		return e
	}
	v.Position = position
	if e = cloudChange(ctx, tx, "position", syncfile.ArticleKey(v.Feed, v.GUID, v.URL), v); e != nil {
		return e
	}
	if e = cloudChange(ctx, tx, "session", "last", v); e != nil {
		return e
	}
	return tx.Commit()
}
func (s *Store) CloudLast(ctx context.Context) (id int64, title string, position int, err error) {
	var raw string
	err = s.db.QueryRowContext(ctx, "SELECT record FROM cloud_records WHERE kind='session' AND record_key='last'").Scan(&raw)
	if errors.Is(err, sql.ErrNoRows) {
		return 0, "", 0, nil
	}
	if err != nil {
		return
	}
	var r syncfile.Record
	if err = json.Unmarshal([]byte(raw), &r); err != nil {
		return
	}
	v := r.Value
	identity, match := "guid", v.GUID
	if match == "" {
		identity, match = "url", v.URL
	}
	err = s.db.QueryRowContext(ctx, "SELECT a.id,a.title FROM articles a JOIN feeds f ON f.id=a.feed_id WHERE f.feed_url=? AND a."+identity+"=? AND a.is_deleted=0 LIMIT 1", v.Feed, match).Scan(&id, &title)
	position = v.Position
	if errors.Is(err, sql.ErrNoRows) {
		err = nil
		title = v.Title
	}
	return
}
func (s *Store) CloudArticlePosition(ctx context.Context, id int64) (int, error) {
	tx, e := s.db.BeginTx(ctx, nil)
	if e != nil {
		return 0, e
	}
	defer tx.Rollback()
	v, _, _, e := cloudArticleValue(ctx, tx, id)
	if e != nil {
		return 0, e
	}
	r, exists, e := cloudRecord(ctx, tx, "position", syncfile.ArticleKey(v.Feed, v.GUID, v.URL))
	if e != nil {
		return 0, e
	}
	if !exists {
		return 0, nil
	}
	return r.Value.Position, nil
}
func (s *Store) cloudSetState(ctx context.Context, id int64, column string, value bool) error {
	tx, e := s.db.BeginTx(ctx, nil)
	if e != nil {
		return e
	}
	defer tx.Rollback()
	if _, e = tx.ExecContext(ctx, "UPDATE articles SET "+column+"=? WHERE id=?", boolToInt(value), id); e != nil {
		return e
	}
	if column == "is_read" {
		if _, e = tx.ExecContext(ctx, "DELETE FROM read_grace WHERE article_id=?", id); e != nil {
			return e
		}
	}
	if !value && column == "is_read" {
		if e = cloudUnreadIntent(ctx, tx, id); e != nil {
			return e
		}
	}
	if e = cloudJournalArticle(ctx, tx, id); e != nil {
		_ = tx.Rollback()
		_, localErr := s.db.ExecContext(ctx, "UPDATE articles SET "+column+"=? WHERE id=?", boolToInt(value), id)
		if localErr == nil && column == "is_read" {
			_, localErr = s.db.ExecContext(ctx, "DELETE FROM read_grace WHERE article_id=?", id)
		}
		return localErr
	}
	return tx.Commit()
}

func (s *Store) CloudLastValue(ctx context.Context) (syncfile.Value, error) {
	var raw string
	e := s.db.QueryRowContext(ctx, "SELECT record FROM cloud_records WHERE kind='session' AND record_key='last'").Scan(&raw)
	if e != nil {
		return syncfile.Value{}, e
	}
	var r syncfile.Record
	e = json.Unmarshal([]byte(raw), &r)
	return r.Value, e
}
func (s *Store) CloudFeedID(ctx context.Context, feedURL string) (int64, error) {
	var id int64
	e := s.db.QueryRowContext(ctx, "SELECT id FROM feeds WHERE feed_url=?", feedURL).Scan(&id)
	return id, e
}
