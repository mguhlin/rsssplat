package speech

import (
	"io"
	"os/exec"
	"strconv"
	"strings"
	"syscall"
)

// macOS say reads plain text from stdin; article text never becomes shell code
// or command-line options. The installed system voice works offline.
func command(text string, rate float64) (*exec.Cmd, io.WriteCloser, error) {
	cmd := exec.Command("/usr/bin/say", "-r", strconv.Itoa(int(175*rate)))
	cmd.Stdin = strings.NewReader(text)
	return cmd, nil, nil
}

func pause(cmd *exec.Cmd, _ io.WriteCloser, paused bool) error {
	signal := syscall.SIGCONT
	if paused {
		signal = syscall.SIGSTOP
	}
	return cmd.Process.Signal(signal)
}
