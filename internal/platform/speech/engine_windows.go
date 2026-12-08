package speech

import (
	"encoding/base64"
	"encoding/binary"
	"fmt"
	"io"
	"os"
	"os/exec"
	"path/filepath"
	"strconv"
	"sync"
	"syscall"
	"unicode/utf16"
)

// The fixed helper receives article text as base64 data, never executable code.
// Its C# loop can read controls while System.Speech produces audio asynchronously.
const helper = `$ErrorActionPreference='Stop'
Add-Type -AssemblyName System.Speech
Add-Type -ReferencedAssemblies ([System.Speech.Synthesis.SpeechSynthesizer].Assembly.Location) -TypeDefinition @'
using System;
using System.Speech.Synthesis;
using System.Text;
using System.Collections.Concurrent;
using System.Threading;
public class RSSLocalSpeech {
 public static void Run() {
  using(var voice=new SpeechSynthesizer()) {
   voice.SetOutputToDefaultAudioDevice();
   voice.Rate=Int32.Parse(Console.ReadLine());
   string text=Encoding.UTF8.GetString(Convert.FromBase64String(Console.ReadLine()));
   var prompt=voice.SpeakAsync(text);
   var controls=new ConcurrentQueue<string>();
   var input=new Thread(delegate() {string line;while((line=Console.ReadLine())!=null)controls.Enqueue(line);controls.Enqueue("stop");});
   input.IsBackground=true;input.Start();
   while(!prompt.IsCompleted) {
    string cmd;
    if(controls.TryDequeue(out cmd)) {
     if(cmd==null||cmd=="stop") {voice.SpeakAsyncCancelAll();break;}
     if(cmd=="pause")voice.Pause();
     if(cmd=="resume")voice.Resume();
    }
    Thread.Sleep(80);
   }
  }
 }
}
'@
[RSSLocalSpeech]::Run()
`

func command(text string, rate float64) (*exec.Cmd, io.WriteCloser, error) {
	path := filepath.Join(os.Getenv("SystemRoot"), "System32", "WindowsPowerShell", "v1.0", "powershell.exe")
	if _, err := os.Stat(path); err != nil {
		return nil, nil, fmt.Errorf("Read aloud needs Windows PowerShell and an installed Windows speech voice.")
	}
	words := utf16.Encode([]rune(helper))
	bytes := make([]byte, len(words)*2)
	for i, w := range words {
		binary.LittleEndian.PutUint16(bytes[i*2:], w)
	}
	cmd := exec.Command(path, "-NoLogo", "-NoProfile", "-NonInteractive", "-EncodedCommand", base64.StdEncoding.EncodeToString(bytes))
	cmd.SysProcAttr = &syscall.SysProcAttr{HideWindow: true}
	writer, err := cmd.StdinPipe()
	if err != nil {
		return nil, nil, err
	}
	input := &speechInput{WriteCloser: writer}
	input.mu.Lock()
	go func() {
		defer input.mu.Unlock()
		_, err := io.WriteString(writer, strconv.Itoa(int((rate-1)*5))+"\n"+base64.StdEncoding.EncodeToString([]byte(text))+"\n")
		if err != nil {
			writer.Close()
		}
	}()
	return cmd, input, nil
}

type speechInput struct {
	io.WriteCloser
	mu sync.Mutex
}

func (s *speechInput) Write(data []byte) (int, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.WriteCloser.Write(data)
}

func pause(_ *exec.Cmd, input io.WriteCloser, paused bool) error {
	value := "resume\n"
	if paused {
		value = "pause\n"
	}
	_, err := io.WriteString(input, value)
	return err
}
