package app

import (
	"encoding/json"
	"io"
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"sort"
	"strings"
)

type Language struct {
	Code      string `json:"code"`
	Name      string `json:"name"`
	Direction string `json:"direction"`
}
type languagePack struct {
	Language
	Strings map[string]string `json:"strings"`
}

var languageCode = regexp.MustCompile(`^[a-z]{2}$`)

// Packs are ordinary optional files beside the executable, never embedded in Go.
// Removing a pack removes it from the selector and falls back to English.
func readLanguages(dir, selected string) ([]Language, map[string]string) {
	languages := []Language{{"en_US", "English", "ltr"}}
	dict := map[string]string{}
	entries, _ := os.ReadDir(dir)
	for _, entry := range entries {
		code := entry.Name()
		if filepath.Ext(code) != ".json" {
			continue
		}
		code = code[:len(code)-5]
		if !languageCode.MatchString(code) || entry.Type()&os.ModeSymlink != 0 {
			continue
		}
		f, err := os.Open(filepath.Join(dir, entry.Name()))
		if err != nil {
			continue
		}
		var pack languagePack
		err = json.NewDecoder(io.LimitReader(f, 512*1024)).Decode(&pack)
		f.Close()
		if err != nil || pack.Code != code || pack.Name == "" || (pack.Direction != "ltr" && pack.Direction != "rtl") {
			continue
		}
		languages = append(languages, pack.Language)
		if selected == code {
			dict = pack.Strings
		}
	}
	sort.Slice(languages[1:], func(i, j int) bool { return languages[i+1].Name < languages[j+1].Name })
	return languages, dict
}

func executableLanguages(selected, dataDir string) ([]Language, map[string]string) {
	exe, err := os.Executable()
	if err != nil {
		return readLanguages("", selected)
	}
	if runtime.GOOS == "darwin" {
		dir := filepath.Join(dataDir, "languages")
		// Keep removable per-user copies outside the immutable app bundle.
		_ = seedLanguagePacks(filepath.Join(filepath.Dir(filepath.Dir(exe)), "Resources", "languages"), dir)
		return readLanguages(dir, selected)
	}
	return readLanguages(filepath.Join(filepath.Dir(exe), "languages"), selected)
}

func seedLanguagePacks(source, destination string) error {
	marker := filepath.Join(destination, ".seeded")
	if _, err := os.Stat(marker); err == nil {
		return nil
	} else if !os.IsNotExist(err) {
		return err
	}
	if err := os.MkdirAll(destination, 0700); err != nil {
		return err
	}
	entries, err := os.ReadDir(source)
	if err != nil {
		return err
	}
	for _, entry := range entries {
		name := entry.Name()
		if entry.Type()&os.ModeSymlink != 0 || entry.IsDir() || !languageCode.MatchString(strings.TrimSuffix(name, ".json")) || filepath.Ext(name) != ".json" {
			continue
		}
		input, err := os.Open(filepath.Join(source, name))
		if err != nil {
			return err
		}
		data, err := io.ReadAll(io.LimitReader(input, 512*1024+1))
		input.Close()
		if err != nil {
			return err
		}
		if len(data) > 512*1024 {
			continue
		}
		out, err := os.OpenFile(filepath.Join(destination, name), os.O_WRONLY|os.O_CREATE|os.O_EXCL, 0600)
		if os.IsExist(err) {
			continue
		}
		if err != nil {
			return err
		}
		_, writeErr := out.Write(data)
		closeErr := out.Close()
		if writeErr != nil || closeErr != nil {
			_ = os.Remove(filepath.Join(destination, name))
			if writeErr != nil {
				return writeErr
			}
			return closeErr
		}
	}
	return os.WriteFile(marker, []byte("Optional language packs copied. Removed packs stay removed.\n"), 0600)
}
