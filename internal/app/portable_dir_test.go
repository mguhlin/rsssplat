package app

import (
	"errors"
	"path/filepath"
	"testing"
)

func TestDefaultDataDirKeepsMacBundleImmutable(t *testing.T) {
	support := filepath.Join(t.TempDir(), "Library", "Application Support")
	for _, executable := range []string{"/Applications/RSSsplat.app/Contents/MacOS/rsssplat", "/private/var/folders/translocated/RSSsplat.app/Contents/MacOS/rsssplat"} {
		dir, err := defaultDataDir("darwin", executable, func() (string, error) { return support, nil })
		if err != nil || dir != filepath.Join(support, "RSSSplat") {
			t.Fatalf("%s: %s %v", executable, dir, err)
		}
	}
	if _, err := defaultDataDir("darwin", "/Applications/RSSsplat.app", func() (string, error) { return "", errors.New("missing home") }); err == nil {
		t.Fatal("missing Application Support accepted")
	}
	for _, platform := range []string{"linux", "windows"} {
		dir, err := defaultDataDir(platform, "/portable/rssplease", func() (string, error) { t.Fatal("portable storage requested user config"); return "", nil })
		if err != nil || dir != "/portable/data" {
			t.Fatalf("portable behavior changed: %s %v", dir, err)
		}
	}
}
