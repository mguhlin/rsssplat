//go:build !linux && !windows && !darwin

package speech

import (
	"fmt"
	"io"
	"os/exec"
)

func command(string, float64) (*exec.Cmd, io.WriteCloser, error) {
	return nil, nil, fmt.Errorf("Read aloud is supported on Windows and Linux.")
}
func pause(*exec.Cmd, io.WriteCloser, bool) error { return nil }
