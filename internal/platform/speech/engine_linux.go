package speech

import (
	"fmt"
	"io"
	"os/exec"
	"strconv"
	"strings"
	"syscall"
)

func command(text string, rate float64) (*exec.Cmd, io.WriteCloser, error) {
	path, err := exec.LookPath("espeak-ng")
	if err != nil {
		path, err = exec.LookPath("espeak")
	}
	if err != nil {
		return nil, nil, fmt.Errorf("Read aloud needs eSpeak NG on Linux. Install your distribution's espeak-ng package, then try again.")
	}
	cmd := exec.Command(path, "--stdin", "-s", strconv.Itoa(int(175*rate)))
	cmd.Stdin = strings.NewReader(text)
	return cmd, nil, nil
}
func pause(cmd *exec.Cmd, _ io.WriteCloser, paused bool) error {
	sig := syscall.SIGCONT
	if paused {
		sig = syscall.SIGSTOP
	}
	return cmd.Process.Signal(sig)
}
