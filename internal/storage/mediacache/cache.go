package mediacache

import (
	"crypto/sha256"
	"encoding/hex"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strings"
	"sync"
	"time"
)

const (
	// MaxAssetBytes bounds any single cached image or favicon (10 MiB).
	MaxAssetBytes int64 = 10 * 1024 * 1024
)

var (
	validFilenameRe = regexp.MustCompile(`^[a-f0-9]{64}\.(png|jpg|webp|gif|ico)$`)
	ErrInvalidName  = errors.New("invalid media filename")
	ErrTooLarge     = errors.New("media payload exceeds maximum allowed size")
	ErrUnsupported  = errors.New("unsupported media content type")
)

// Cache manages content-addressed offline images and favicons in a portable directory.
type Cache struct {
	dir string
	mu  sync.Mutex
}

// Stats describes current disk usage of the media cache.
type Stats struct {
	TotalBytes int64
	FileCount  int
}

// New initializes a content-addressed media cache at dir.
func New(dir string) (*Cache, error) {
	if err := os.MkdirAll(dir, 0o755); err != nil {
		return nil, fmt.Errorf("create media cache dir: %w", err)
	}
	return &Cache{dir: dir}, nil
}

// Dir returns the cache directory path.
func (c *Cache) Dir() string {
	return c.dir
}

// IsValidFilename checks whether name matches the strict content-addressed pattern.
func IsValidFilename(name string) bool {
	return validFilenameRe.MatchString(name)
}

// ContentTypeForFilename returns the safe MIME type for a validated filename.
func ContentTypeForFilename(name string) (string, error) {
	if !IsValidFilename(name) {
		return "", ErrInvalidName
	}
	switch filepath.Ext(name) {
	case ".png":
		return "image/png", nil
	case ".jpg":
		return "image/jpeg", nil
	case ".webp":
		return "image/webp", nil
	case ".gif":
		return "image/gif", nil
	case ".ico":
		return "image/x-icon", nil
	default:
		return "", ErrUnsupported
	}
}

// DetectExtension identifies a safe raster/icon extension from raw bytes.
// SVGs and HTML/scripts are intentionally rejected to avoid active content in local media.
func DetectExtension(data []byte) (string, error) {
	if len(data) == 0 {
		return "", ErrUnsupported
	}
	// Check ICO magic header (00 00 01 00) or CUR (00 00 02 00)
	if len(data) >= 4 && data[0] == 0x00 && data[1] == 0x00 && (data[2] == 0x01 || data[2] == 0x02) && data[3] == 0x00 {
		return "ico", nil
	}
	// Check WebP RIFF header
	if len(data) >= 12 && string(data[0:4]) == "RIFF" && string(data[8:12]) == "WEBP" {
		return "webp", nil
	}
	ct := http.DetectContentType(data)
	switch {
	case strings.HasPrefix(ct, "image/png"):
		return "png", nil
	case strings.HasPrefix(ct, "image/jpeg"):
		return "jpg", nil
	case strings.HasPrefix(ct, "image/gif"):
		return "gif", nil
	case strings.HasPrefix(ct, "image/webp"):
		return "webp", nil
	case strings.HasPrefix(ct, "image/x-icon"), strings.HasPrefix(ct, "image/vnd.microsoft.icon"):
		return "ico", nil
	default:
		return "", fmt.Errorf("%w: %s", ErrUnsupported, ct)
	}
}

// PutBytes validates, hashes, and atomically writes an image or favicon into the cache.
func (c *Cache) PutBytes(data []byte) (string, error) {
	if int64(len(data)) > MaxAssetBytes {
		return "", ErrTooLarge
	}
	ext, err := DetectExtension(data)
	if err != nil {
		return "", err
	}
	sum := sha256.Sum256(data)
	filename := hex.EncodeToString(sum[:]) + "." + ext

	c.mu.Lock()
	defer c.mu.Unlock()

	target := filepath.Join(c.dir, filename)
	if info, err := os.Stat(target); err == nil && !info.IsDir() {
		now := time.Now()
		_ = os.Chtimes(target, now, now)
		return filename, nil
	}

	tmp, err := os.CreateTemp(c.dir, "stage-*.tmp")
	if err != nil {
		return "", fmt.Errorf("stage media file: %w", err)
	}
	tmpPath := tmp.Name()
	cleanup := func() {
		_ = tmp.Close()
		_ = os.Remove(tmpPath)
	}

	if _, err := tmp.Write(data); err != nil {
		cleanup()
		return "", fmt.Errorf("write media file: %w", err)
	}
	if err := tmp.Sync(); err != nil {
		cleanup()
		return "", fmt.Errorf("sync media file: %w", err)
	}
	if err := tmp.Close(); err != nil {
		_ = os.Remove(tmpPath)
		return "", fmt.Errorf("close media file: %w", err)
	}
	if err := os.Rename(tmpPath, target); err != nil {
		// On Windows, Rename over existing file may fail if raced; check existence.
		if _, statErr := os.Stat(target); statErr == nil {
			_ = os.Remove(tmpPath)
			return filename, nil
		}
		_ = os.Remove(tmpPath)
		return "", fmt.Errorf("commit media file: %w", err)
	}
	return filename, nil
}

// PutReader reads up to MaxAssetBytes+1 from r and stores the validated asset.
func (c *Cache) PutReader(r io.Reader) (string, error) {
	limited := io.LimitReader(r, MaxAssetBytes+1)
	data, err := io.ReadAll(limited)
	if err != nil {
		return "", err
	}
	if int64(len(data)) > MaxAssetBytes {
		return "", ErrTooLarge
	}
	return c.PutBytes(data)
}

// ReadSafe opens and reads a validated media file using os.OpenRoot to confine access strictly to the cache directory.
func (c *Cache) ReadSafe(filename string) ([]byte, string, error) {
	ct, err := ContentTypeForFilename(filename)
	if err != nil {
		return nil, "", err
	}
	root, err := os.OpenRoot(c.dir)
	if err != nil {
		return nil, "", fmt.Errorf("open media root: %w", err)
	}
	defer root.Close()

	f, err := root.Open(filename)
	if err != nil {
		return nil, "", err
	}
	defer f.Close()

	info, err := f.Stat()
	if err != nil {
		return nil, "", err
	}
	if info.IsDir() || info.Size() > MaxAssetBytes {
		return nil, "", ErrInvalidName
	}
	data, err := io.ReadAll(io.LimitReader(f, MaxAssetBytes+1))
	if err != nil {
		return nil, "", err
	}
	return data, ct, nil
}

// Stats returns total byte size and count of valid cached media files.
func (c *Cache) Stats() (Stats, error) {
	entries, err := os.ReadDir(c.dir)
	if err != nil {
		return Stats{}, err
	}
	var st Stats
	for _, entry := range entries {
		if entry.IsDir() || !IsValidFilename(entry.Name()) {
			continue
		}
		info, err := entry.Info()
		if err != nil {
			continue
		}
		st.FileCount++
		st.TotalBytes += info.Size()
	}
	return st, nil
}

type cacheEntry struct {
	name    string
	size    int64
	modTime time.Time
}

// Prune evicts least-recently-used unpinned files until cache usage is <= maxBytes.
// pinned contains filenames (e.g. favicons and starred article images) that should not be deleted.
func (c *Cache) Prune(maxBytes int64, pinned map[string]bool) (removedFiles int, reclaimedBytes int64, err error) {
	c.mu.Lock()
	defer c.mu.Unlock()

	entries, err := os.ReadDir(c.dir)
	if err != nil {
		return 0, 0, err
	}

	var total int64
	var candidates []cacheEntry
	for _, e := range entries {
		if e.IsDir() || !IsValidFilename(e.Name()) {
			continue
		}
		info, err := e.Info()
		if err != nil {
			continue
		}
		total += info.Size()
		if !pinned[e.Name()] {
			candidates = append(candidates, cacheEntry{
				name:    e.Name(),
				size:    info.Size(),
				modTime: info.ModTime(),
			})
		}
	}

	if total <= maxBytes {
		return 0, 0, nil
	}

	// Oldest modified first
	sort.Slice(candidates, func(i, j int) bool {
		return candidates[i].modTime.Before(candidates[j].modTime)
	})

	for _, cand := range candidates {
		if total <= maxBytes {
			break
		}
		if rmErr := os.Remove(filepath.Join(c.dir, cand.name)); rmErr == nil {
			total -= cand.size
			removedFiles++
			reclaimedBytes += cand.size
		}
	}
	return removedFiles, reclaimedBytes, nil
}
