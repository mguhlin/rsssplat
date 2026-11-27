package app

import (
	"encoding/json"
	"io"
	"os"
	"path/filepath"
	"regexp"
	"sort"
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

func executableLanguages(selected string) ([]Language, map[string]string) {
	exe, err := os.Executable()
	if err != nil {
		return readLanguages("", selected)
	}
	return readLanguages(filepath.Join(filepath.Dir(exe), "languages"), selected)
}
