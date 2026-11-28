//go:build ignore

// Emits a Go-authored interoperability fixture for the installed Android suite.
package main

import (
	"fmt"
	"rsssplat/internal/core/syncfile"
)

func main() {
	read := false
	v := syncfile.Value{Feed: "https://example.org/rss", GUID: "id", URL: "https://example.org/a", Title: "日本語 · مثال", Bool: &read}
	r, e := syncfile.Change(syncfile.Record{}, "read", syncfile.ArticleKey(v.Feed, v.GUID, v.URL), v, "go-fixture", 1, 7)
	if e != nil {
		panic(e)
	}
	b, e := syncfile.Encode(syncfile.Document{Format: syncfile.Format, Records: []syncfile.Record{r}})
	if e != nil {
		panic(e)
	}
	fmt.Print(string(b))
}
