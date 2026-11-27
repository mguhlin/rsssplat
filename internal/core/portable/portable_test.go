package portable

import (
	"bytes"
	"strings"
	"testing"

	"rsssplat/internal/core/model"
)

func TestOPMLRoundTrip(t *testing.T) {
	folders := []model.Folder{
		{ID: 1, Name: "EdTech & Blogs"},
	}
	feeds := []model.Feed{
		{ID: 10, FolderID: 0, Title: "Top Feed", FeedURL: "https://example.com/rss.xml", SiteURL: "https://example.com"},
		{ID: 11, FolderID: 1, Title: "Another Think Coming", FeedURL: "https://blog.example.org/feed.xml", SiteURL: "https://blog.example.org"},
	}
	data, err := ExportOPML(folders, feeds)
	if err != nil {
		t.Fatalf("ExportOPML: %v", err)
	}
	parsed, warnings, err := ParseOPML(bytes.NewReader(data))
	if err != nil {
		t.Fatalf("ParseOPML: %v", err)
	}
	if len(warnings) != 0 {
		t.Fatalf("unexpected warnings: %v", warnings)
	}
	if len(parsed) != 2 {
		t.Fatalf("expected 2 feeds, got %d", len(parsed))
	}
	if parsed[1].Title != "Another Think Coming" || len(parsed[1].FolderPath) != 1 || parsed[1].FolderPath[0] != "EdTech & Blogs" {
		t.Fatalf("unexpected parsed folder feed: %+v", parsed[1])
	}
}

func TestRulesJSONRoundTrip(t *testing.T) {
	in := []model.Rule{
		{
			Name:      "Tag Security",
			Enabled:   true,
			MatchMode: "any",
			Conditions: []model.RuleCondition{
				{Field: "title", Operator: "contains", Value: "breach"},
			},
			Actions: []model.RuleAction{
				{Type: "add_tag", Value: "Security"},
			},
		},
	}
	raw, err := ExportRulesJSON(in)
	if err != nil {
		t.Fatalf("ExportRulesJSON: %v", err)
	}
	out, warnings, err := ParseRulesJSON(bytes.NewReader(raw))
	if err != nil {
		t.Fatalf("ParseRulesJSON: %v", err)
	}
	if len(warnings) != 0 || len(out) != 1 || out[0].Name != "Tag Security" {
		t.Fatalf("unexpected round trip: out=%+v warnings=%v", out, warnings)
	}
}

func TestParseFirefoxBookmarksHTML(t *testing.T) {
	sample := `<!DOCTYPE NETSCAPE-Bookmark-file-1>
	<DL><p>
		<DT><H3>Bookmarks Menu</H3>
		<DL><p>
			<DT><H3>RSS Feeds</H3>
			<DL><p>
				<DT><A HREF="https://site.example.com" FEEDURL="https://site.example.com/feed.xml">Example Site</A>
				<DT><A HREF="javascript:alert(1)">Bad Bookmarklet</A>
			</DL><p>
		</DL><p>
	</DL><p>`
	items, _, err := ParseFirefoxBookmarksHTML(strings.NewReader(sample))
	if err != nil {
		t.Fatalf("ParseFirefoxBookmarksHTML: %v", err)
	}
	if len(items) != 1 {
		t.Fatalf("expected 1 valid bookmark, got %+v", items)
	}
	if items[0].FeedURL != "https://site.example.com/feed.xml" || len(items[0].FolderPath) != 2 || items[0].FolderPath[1] != "RSS Feeds" {
		t.Fatalf("unexpected bookmark parse: %+v", items[0])
	}
}

func FuzzParseOPML(f *testing.F) {
	f.Add(`<?xml version="1.0"?><opml version="2.0"><body><outline text="A" xmlUrl="https://example.com/rss"/></body></opml>`)
	f.Add(`<opml><body><outline xmlUrl="javascript:alert(1)"/></body></opml>`)
	f.Fuzz(func(t *testing.T, input string) {
		feeds, _, err := ParseOPML(strings.NewReader(input))
		if err != nil {
			return
		}
		for _, fd := range feeds {
			if !strings.HasPrefix(fd.FeedURL, "http://") && !strings.HasPrefix(fd.FeedURL, "https://") {
				t.Fatalf("non-http URL escaped OPML parser: %q", fd.FeedURL)
			}
		}
	})
}
