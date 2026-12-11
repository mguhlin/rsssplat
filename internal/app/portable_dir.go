package app

import (
	"fmt"
	"os"
	"path/filepath"
	"runtime"
	"strings"
)

// ResolveDataDir determines the portable ./data directory beside the executable,
// unless overridden explicitly via --data-dir.
func ResolveDataDir(override string) (string, error) {
	if strings.TrimSpace(override) != "" {
		abs, err := filepath.Abs(strings.TrimSpace(override))
		if err != nil {
			return "", fmt.Errorf("resolve data dir: %w", err)
		}
		if err := os.MkdirAll(abs, 0o755); err != nil {
			return "", fmt.Errorf("create data dir: %w", err)
		}
		return abs, nil
	}

	exePath, err := os.Executable()
	if err != nil {
		return "", fmt.Errorf("locate executable: %w", err)
	}
	// Resolve symlink only if executable itself is invoked via symlink.
	if resolved, err := filepath.EvalSymlinks(exePath); err == nil {
		exePath = resolved
	}
	dir, err := defaultDataDir(runtime.GOOS, exePath, os.UserConfigDir)
	if err != nil {
		return "", err
	}
	if err := os.MkdirAll(dir, 0o755); err != nil {
		return "", fmt.Errorf("create portable data dir %s: %w", dir, err)
	}
	return dir, nil
}

// macOS bundles are immutable and may be translocated by Gatekeeper. Keep user
// state in Application Support instead of writing inside the signed app.
func defaultDataDir(platform, executable string, userConfigDir func() (string, error)) (string, error) {
	if platform == "darwin" {
		config, err := userConfigDir()
		if err != nil {
			return "", fmt.Errorf("locate application support: %w", err)
		}
		return filepath.Join(config, "RSSSplat"), nil
	}
	return filepath.Join(filepath.Dir(executable), "data"), nil
}

// WriteFileAtomic stages bytes in a private temp file inside the destination directory,
// flushes to disk, closes, and replaces dest.
func WriteFileAtomic(dest string, data []byte) error {
	dir := filepath.Dir(dest)
	tmp, err := os.CreateTemp(dir, ".rsssplat-export-*.tmp")
	if err != nil {
		return fmt.Errorf("stage export file: %w", err)
	}
	tmpPath := tmp.Name()
	cleanup := func() {
		_ = tmp.Close()
		_ = os.Remove(tmpPath)
	}
	if _, err := tmp.Write(data); err != nil {
		cleanup()
		return fmt.Errorf("write export file: %w", err)
	}
	if err := tmp.Sync(); err != nil {
		cleanup()
		return fmt.Errorf("sync export file: %w", err)
	}
	if err := tmp.Close(); err != nil {
		_ = os.Remove(tmpPath)
		return fmt.Errorf("close export file: %w", err)
	}
	if err := os.Rename(tmpPath, dest); err != nil {
		// On Windows, os.Rename cannot overwrite an existing file atomically;
		// remove existing target only after staged file is flushed and closed.
		if rmErr := os.Remove(dest); rmErr == nil {
			if err2 := os.Rename(tmpPath, dest); err2 == nil {
				return nil
			}
		}
		_ = os.Remove(tmpPath)
		return fmt.Errorf("commit export file: %w", err)
	}
	return nil
}
