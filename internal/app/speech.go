package app

import (
	"context"
	"fmt"
	"golang.org/x/net/html"
	"rsssplat/internal/platform/speech"
	"strings"
)

// SpeakArticle reads only locally stored article text, never markup, URLs or scripts.
func (s *Service) SpeakArticle(id int64, rate float64) error {
	a, err := s.store.GetArticle(context.Background(), id)
	if err != nil {
		return err
	}
	if strings.HasPrefix(a.Summary, "This entry is in your shared reading list.") && a.ContentHTML == "" {
		return fmt.Errorf("Refresh this subscription to download its article text first.")
	}
	body := a.ContentHTML
	if body == "" {
		body = a.Summary
	}
	return s.speech.Start(id, a.Title+". "+speechText(body), rate)
}
func (s *Service) PauseSpeech(paused bool) error { return s.speech.Pause(paused) }
func (s *Service) StopSpeech()                   { s.speech.Stop() }
func (s *Service) GetSpeechState() speech.State  { return s.speech.State() }
func speechText(source string) string {
	root, err := html.Parse(strings.NewReader(source))
	if err != nil {
		return ""
	}
	var out strings.Builder
	var walk func(*html.Node)
	walk = func(n *html.Node) {
		if n.Type == html.ElementNode {
			switch n.Data {
			case "script", "style", "iframe", "audio", "video", "svg", "math":
				return
			}
		}
		if n.Type == html.TextNode {
			out.WriteString(n.Data)
			return
		}
		for child := n.FirstChild; child != nil; child = child.NextSibling {
			walk(child)
		}
		if n.Type == html.ElementNode {
			switch n.Data {
			case "p", "div", "br", "li", "h1", "h2", "h3", "blockquote", "tr":
				out.WriteString(" ")
			}
		}
	}
	walk(root)
	return strings.Join(strings.Fields(out.String()), " ")
}
