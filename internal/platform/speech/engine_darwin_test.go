package speech

import (
	"io"
	"path/filepath"
	"strings"
	"testing"
)

func TestMacSpeechUsesPlainStdin(t *testing.T) {
	text := "Local speech; $(never-run) `never-run` --voice=untrusted"
	cmd, _, err := command(text, 1.5)
	if err != nil {
		t.Fatal(err)
	}
	if cmd.Path != "/usr/bin/say" || strings.Join(cmd.Args[1:], " ") != "-r 262" {
		t.Fatal(cmd.Args)
	}
	data, err := io.ReadAll(cmd.Stdin)
	if err != nil || string(data) != text {
		t.Fatal("speech text changed", err)
	}
	// Render to a local AIFF file instead of playing sound in the CI worker.
	cmd, _, err = command("RSSSplat offline reading check.", 1)
	if err != nil {
		t.Fatal(err)
	}
	cmd.Args = append(cmd.Args, "-o", filepath.Join(t.TempDir(), "speech.aiff"))
	if err = cmd.Run(); err != nil {
		t.Fatal("installed macOS voice could not render local speech", err)
	}
}
