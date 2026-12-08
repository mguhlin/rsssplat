// Package speech runs only installed local speech engines, never a shell or service.
package speech

import (
	"fmt"
	"io"
	"math"
	"os/exec"
	"strings"
	"sync"
)

type State struct {
	ArticleID int64  `json:"articleId"`
	Active    bool   `json:"active"`
	Paused    bool   `json:"paused"`
	Error     string `json:"error"`
}

type Player struct {
	mu    sync.Mutex
	cmd   *exec.Cmd
	input io.WriteCloser
	state State
}

func (p *Player) Start(id int64, text string, rate float64) error {
	if id <= 0 || strings.TrimSpace(text) == "" {
		return fmt.Errorf("This article has no saved text to read aloud.")
	}
	if len(text) > 1024*1024 {
		return fmt.Errorf("This article is too long to read aloud (maximum 1 MiB of text).")
	}
	if math.IsNaN(rate) || math.IsInf(rate, 0) || rate < 0.5 || rate > 2 {
		return fmt.Errorf("Choose a speech speed between 0.5 and 2.")
	}
	p.mu.Lock()
	defer p.mu.Unlock()
	p.stopLocked()
	cmd, input, err := command(text, rate)
	if err != nil {
		return err
	}
	if err = cmd.Start(); err != nil {
		if input != nil {
			input.Close()
		}
		return fmt.Errorf("Could not start the installed speech engine: %w", err)
	}
	p.cmd = cmd
	p.input = input
	p.state = State{ArticleID: id, Active: true}
	go func() {
		err := cmd.Wait()
		p.mu.Lock()
		defer p.mu.Unlock()
		if p.cmd != cmd {
			return
		}
		if p.input != nil {
			p.input.Close()
		}
		p.input = nil
		p.cmd = nil
		p.state.Active = false
		p.state.Paused = false
		if err != nil {
			p.state.Error = "The speech engine could not finish. Check your installed voice and audio output, then try again."
		}
	}()
	return nil
}
func (p *Player) State() State { p.mu.Lock(); defer p.mu.Unlock(); return p.state }
func (p *Player) Pause(paused bool) error {
	p.mu.Lock()
	defer p.mu.Unlock()
	if p.cmd == nil || p.state.Paused == paused {
		return nil
	}
	if err := pause(p.cmd, p.input, paused); err != nil {
		return err
	}
	p.state.Paused = paused
	return nil
}
func (p *Player) Stop() { p.mu.Lock(); defer p.mu.Unlock(); p.stopLocked() }
func (p *Player) stopLocked() {
	if p.cmd != nil {
		p.cmd.Process.Kill()
	}
	if p.input != nil {
		p.input.Close()
	}
	p.cmd = nil
	p.input = nil
	p.state = State{}
}
