package portable

import (
	"bytes"
	"encoding/json"
	"encoding/xml"
	"errors"
	"fmt"
	"io"
	"strings"
	"time"

	"golang.org/x/net/html"

	"rsssplat/internal/core/model"
	"rsssplat/internal/core/rules"
	"rsssplat/internal/core/sanitize"
)

const (
	// MaxImportBytes limits OPML, Rules JSON, and Firefox HTML imports to 25 MiB.
	MaxImportBytes int64 = 25 * 1024 * 1024
	RulesSchemaV1        = "rsssplat-rules/v1"
)

var (
	ErrImportTooLarge = errors.New("import file exceeds 25 MiB limit")
)

// OPMLFeed is a parsed feed entry from an OPML or bookmark import.
type OPMLFeed struct {
	FolderPath []string
	Title      string
	FeedURL    string
	SiteURL    string
}

type opmlDoc struct {
	XMLName xml.Name `xml:"opml"`
	Version string   `xml:"version,attr"`
	Head    opmlHead `xml:"head"`
	Body    opmlBody `xml:"body"`
}

type opmlHead struct {
	Title       string `xml:"title"`
	DateCreated string `xml:"dateCreated,omitempty"`
}

type opmlBody struct {
	Outlines []opmlOutline `xml:"outline"`
}

type opmlOutline struct {
	Text     string        `xml:"text,attr,omitempty"`
	Title    string        `xml:"title,attr,omitempty"`
	Type     string        `xml:"type,attr,omitempty"`
	XMLURL   string        `xml:"xmlUrl,attr,omitempty"`
	HTMLURL  string        `xml:"htmlUrl,attr,omitempty"`
	Outlines []opmlOutline `xml:"outline,omitempty"`
}

// ParseOPML parses an OPML 1.x/2.0 document into flat feed records with folder paths.
func ParseOPML(r io.Reader) ([]OPMLFeed, []string, error) {
	data, err := readBounded(r, MaxImportBytes)
	if err != nil {
		return nil, nil, err
	}
	var doc opmlDoc
	dec := xml.NewDecoder(bytes.NewReader(data))
	dec.Strict = false
	dec.Entity = xml.HTMLEntity
	if err := dec.Decode(&doc); err != nil {
		return nil, nil, fmt.Errorf("invalid OPML XML: %w", err)
	}

	var feeds []OPMLFeed
	var warnings []string
	var walk func(outlines []opmlOutline, path []string, depth int)
	walk = func(outlines []opmlOutline, path []string, depth int) {
		if depth > 16 {
			warnings = append(warnings, "skipped outline deeper than 16 levels")
			return
		}
		for _, o := range outlines {
			label := strings.TrimSpace(o.Title)
			if label == "" {
				label = strings.TrimSpace(o.Text)
			}
			if strings.TrimSpace(o.XMLURL) != "" {
				cleanFeedURL, err := sanitize.ValidateExternalURL(o.XMLURL)
				if err != nil {
					warnings = append(warnings, fmt.Sprintf("skipped invalid feed URL %q", o.XMLURL))
					continue
				}
				cleanSiteURL, _ := sanitize.ValidateExternalURL(o.HTMLURL)
				if label == "" {
					label = cleanFeedURL
				}
				folderCopy := make([]string, len(path))
				copy(folderCopy, path)
				feeds = append(feeds, OPMLFeed{
					FolderPath: folderCopy,
					Title:      label,
					FeedURL:    cleanFeedURL,
					SiteURL:    cleanSiteURL,
				})
				continue
			}
			if len(o.Outlines) > 0 {
				nextPath := path
				if label != "" {
					nextPath = append(append([]string{}, path...), label)
				}
				walk(o.Outlines, nextPath, depth+1)
			}
		}
	}
	walk(doc.Body.Outlines, nil, 0)
	return feeds, warnings, nil
}

// ExportOPML serializes folders and feeds into a standards-compliant OPML 2.0 XML document.
func ExportOPML(folders []model.Folder, feeds []model.Feed) ([]byte, error) {
	feedsByFolder := make(map[int64][]model.Feed)
	for _, f := range feeds {
		feedsByFolder[f.FolderID] = append(feedsByFolder[f.FolderID], f)
	}

	var bodyOutlines []opmlOutline
	// Top-level ungrouped feeds first
	for _, f := range feedsByFolder[0] {
		bodyOutlines = append(bodyOutlines, opmlOutline{
			Text:    f.Title,
			Title:   f.Title,
			Type:    "rss",
			XMLURL:  f.FeedURL,
			HTMLURL: f.SiteURL,
		})
	}
	// Folders and their feeds
	for _, folder := range folders {
		fo := opmlOutline{
			Text:  folder.Name,
			Title: folder.Name,
		}
		for _, f := range feedsByFolder[folder.ID] {
			fo.Outlines = append(fo.Outlines, opmlOutline{
				Text:    f.Title,
				Title:   f.Title,
				Type:    "rss",
				XMLURL:  f.FeedURL,
				HTMLURL: f.SiteURL,
			})
		}
		bodyOutlines = append(bodyOutlines, fo)
	}

	doc := opmlDoc{
		Version: "2.0",
		Head: opmlHead{
			Title:       "RSSsplat Subscriptions",
			DateCreated: time.Now().UTC().Format(time.RFC1123Z),
		},
		Body: opmlBody{Outlines: bodyOutlines},
	}

	var buf bytes.Buffer
	buf.WriteString(xml.Header)
	enc := xml.NewEncoder(&buf)
	enc.Indent("", "  ")
	if err := enc.Encode(doc); err != nil {
		return nil, err
	}
	buf.WriteByte('\n')
	return buf.Bytes(), nil
}

// RulesExportEnvelope wraps exported rules with an explicit schema version.
type RulesExportEnvelope struct {
	Schema     string       `json:"schema"`
	ExportedAt string       `json:"exportedAt"`
	Rules      []model.Rule `json:"rules"`
}

// ExportRulesJSON serializes rules into versioned JSON.
func ExportRulesJSON(ruleList []model.Rule) ([]byte, error) {
	env := RulesExportEnvelope{
		Schema:     RulesSchemaV1,
		ExportedAt: time.Now().UTC().Format(time.RFC3339),
		Rules:      ruleList,
	}
	if env.Rules == nil {
		env.Rules = []model.Rule{}
	}
	return json.MarshalIndent(env, "", "  ")
}

// ParseRulesJSON parses either an RSSsplat envelope or a plain JSON array of rules.
func ParseRulesJSON(r io.Reader) ([]model.Rule, []string, error) {
	data, err := readBounded(r, MaxImportBytes)
	if err != nil {
		return nil, nil, err
	}
	trimmed := bytes.TrimSpace(data)
	if len(trimmed) == 0 {
		return nil, nil, fmt.Errorf("empty rules JSON")
	}

	var parsed []model.Rule
	if trimmed[0] == '[' {
		if err := json.Unmarshal(trimmed, &parsed); err != nil {
			return nil, nil, fmt.Errorf("invalid rules JSON array: %w", err)
		}
	} else {
		var env RulesExportEnvelope
		if err := json.Unmarshal(trimmed, &env); err != nil {
			return nil, nil, fmt.Errorf("invalid rules JSON: %w", err)
		}
		if env.Schema != "" && env.Schema != RulesSchemaV1 {
			return nil, nil, fmt.Errorf("unsupported rules schema %q", env.Schema)
		}
		parsed = env.Rules
	}

	var valid []model.Rule
	var warnings []string
	for i, rl := range parsed {
		rl.ID = 0
		if rl.MatchMode == "" {
			rl.MatchMode = "all"
		}
		if err := rules.Validate(rl); err != nil {
			warnings = append(warnings, fmt.Sprintf("skipped rule %d (%s): %v", i+1, rl.Name, err))
			continue
		}
		valid = append(valid, rl)
	}
	return valid, warnings, nil
}

// ParseFirefoxBookmarksHTML extracts links and folder names from a Firefox Netscape Bookmarks HTML export.
func ParseFirefoxBookmarksHTML(r io.Reader) ([]OPMLFeed, []string, error) {
	data, err := readBounded(r, MaxImportBytes)
	if err != nil {
		return nil, nil, err
	}
	doc, err := html.Parse(bytes.NewReader(data))
	if err != nil {
		return nil, nil, fmt.Errorf("invalid Firefox bookmarks HTML: %w", err)
	}

	var feeds []OPMLFeed
	var warnings []string
	seen := make(map[string]bool)

	var walk func(n *html.Node, folderStack []string)
	walk = func(n *html.Node, folderStack []string) {
		currentFolder := ""
		for c := n.FirstChild; c != nil; c = c.NextSibling {
			if c.Type != html.ElementNode {
				continue
			}
			switch strings.ToLower(c.Data) {
			case "dt":
				var nextFolder string
				for gc := c.FirstChild; gc != nil; gc = gc.NextSibling {
					if gc.Type != html.ElementNode {
						continue
					}
					tag := strings.ToLower(gc.Data)
					switch tag {
					case "h3":
						nextFolder = strings.TrimSpace(textContent(gc))
					case "a":
						href := attrVal(gc, "feedurl")
						site := attrVal(gc, "href")
						if href == "" {
							href = site
						}
						cleanURL, err := sanitize.ValidateExternalURL(href)
						if err != nil {
							continue
						}
						if seen[cleanURL] {
							continue
						}
						seen[cleanURL] = true
						title := strings.TrimSpace(textContent(gc))
						if title == "" {
							title = cleanURL
						}
						cleanSite, _ := sanitize.ValidateExternalURL(site)
						fp := make([]string, len(folderStack))
						copy(fp, folderStack)
						feeds = append(feeds, OPMLFeed{
							FolderPath: fp,
							Title:      title,
							FeedURL:    cleanURL,
							SiteURL:    cleanSite,
						})
					case "dl":
						sub := folderStack
						if nextFolder != "" {
							sub = append(append([]string{}, folderStack...), nextFolder)
						}
						walk(gc, sub)
					}
				}
				if nextFolder != "" {
					currentFolder = nextFolder
				}
			case "dl":
				sub := folderStack
				if currentFolder != "" {
					sub = append(append([]string{}, folderStack...), currentFolder)
					currentFolder = ""
				}
				walk(c, sub)
			default:
				walk(c, folderStack)
			}
		}
	}
	walk(doc, nil)
	return feeds, warnings, nil
}

func readBounded(r io.Reader, limit int64) ([]byte, error) {
	data, err := io.ReadAll(io.LimitReader(r, limit+1))
	if err != nil {
		return nil, err
	}
	if int64(len(data)) > limit {
		return nil, ErrImportTooLarge
	}
	return data, nil
}

func attrVal(n *html.Node, key string) string {
	for _, a := range n.Attr {
		if strings.EqualFold(a.Key, key) {
			return strings.TrimSpace(a.Val)
		}
	}
	return ""
}

func textContent(n *html.Node) string {
	var b strings.Builder
	var walk func(*html.Node)
	walk = func(cur *html.Node) {
		if cur.Type == html.TextNode {
			b.WriteString(cur.Data)
		}
		for c := cur.FirstChild; c != nil; c = c.NextSibling {
			walk(c)
		}
	}
	walk(n)
	return b.String()
}
