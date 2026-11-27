package app

import (
	"os"
	"path/filepath"
	"testing"
)

func TestOptionalLanguagePacks(t *testing.T) {
	dir := t.TempDir()
	pack := `{"code":"es","name":"Español","direction":"ltr","strings":{"Settings":"Configuración","Save":"<img onerror=bad>"}}`
	if e := os.WriteFile(filepath.Join(dir, "es.json"), []byte(pack), 0600); e != nil {
		t.Fatal(e)
	}
	os.WriteFile(filepath.Join(dir, "vi.json"), []byte(`{"code":"wrong","name":"Invalid","direction":"ltr"}`), 0600)
	os.WriteFile(filepath.Join(dir, "ar.json"), []byte(`{"code":"ar","name":"Arabic","direction":"invalid"}`), 0600)
	langs, dict := readLanguages(dir, "es")
	if len(langs) != 2 || dict["Settings"] != "Configuración" {
		t.Fatal(langs, dict)
	}
	// Imported text is escaped by the frontend; it is never evaluated here.
	if dict["Save"] != "<img onerror=bad>" {
		t.Fatal("unexpected string mutation")
	}
	os.Remove(filepath.Join(dir, "es.json"))
	langs, dict = readLanguages(dir, "es")
	if len(langs) != 1 || len(dict) != 0 {
		t.Fatal("missing pack must fall back", langs, dict)
	}
	_, dict = readLanguages(dir, "../../private")
	if len(dict) != 0 {
		t.Fatal("unsafe locale selected")
	}
}
