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

func TestMacLanguageCopiesPreserveEditsAndRemovals(t *testing.T) {
	source, destination := t.TempDir(), t.TempDir()
	if err := os.WriteFile(filepath.Join(source, "es.json"), []byte(`{"code":"es"}`), 0600); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(source, "vi.json"), []byte(`{"code":"vi"}`), 0600); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(destination, "es.json"), []byte("custom pack"), 0600); err != nil {
		t.Fatal(err)
	}
	if err := seedLanguagePacks(source, destination); err != nil {
		t.Fatal(err)
	}
	data, err := os.ReadFile(filepath.Join(destination, "es.json"))
	if err != nil || string(data) != "custom pack" {
		t.Fatal("custom pack overwritten", err)
	}
	if err := os.Remove(filepath.Join(destination, "vi.json")); err != nil {
		t.Fatal(err)
	}
	if err := seedLanguagePacks(source, destination); err != nil {
		t.Fatal(err)
	}
	if _, err := os.Stat(filepath.Join(destination, "vi.json")); !os.IsNotExist(err) {
		t.Fatal("removed pack restored", err)
	}
}
