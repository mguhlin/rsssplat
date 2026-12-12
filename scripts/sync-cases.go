//go:build ignore

// Cross-runtime cases consumed by the installed Android sync suite.
package main

import (
	"encoding/json"
	"os"
	"rsssplat/internal/core/syncfile"
)

type scenario struct {
	Name     string              `json:"name"`
	Inputs   []syncfile.Document `json:"inputs"`
	Expected syncfile.Document   `json:"expected"`
}

func edit(actor string, seq, stamp int64, old syncfile.Record, read bool) syncfile.Record {
	v := syncfile.Value{Feed: "https://example.org/rss", GUID: "causal", URL: "https://example.org/causal", Title: "日本語 · مثال", Bool: &read}
	r, e := syncfile.Change(old, "read", syncfile.ArticleKey(v.Feed, v.GUID, v.URL), v, actor, seq, stamp)
	if e != nil {
		panic(e)
	}
	return r
}
func doc(r syncfile.Record) syncfile.Document {
	return syncfile.Document{Format: syncfile.Format, Records: []syncfile.Record{r}}
}
func main() {
	base := edit("seed", 1, 100, syncfile.Record{}, true)
	phone := edit("phone", 2, 1, base, false)
	laptop := edit("laptop", 2, 9000000000000000, base, true)
	merged, e := syncfile.MergeRecord(phone, laptop)
	if e != nil {
		panic(e)
	}
	later := edit("laptop", 3, 0, merged, true)
	var cases []scenario
	add := func(name string, records ...syncfile.Record) {
		inputs := []syncfile.Document{}
		for _, r := range records {
			inputs = append(inputs, doc(r))
		}
		expected, e := syncfile.Merge(inputs...)
		if e != nil {
			panic(e)
		}
		cases = append(cases, scenario{name, inputs, expected})
	}
	add("offline-unread-wins-clock-skew", phone, laptop)
	add("reverse-sync-order", laptop, phone)
	add("observed-read-clears-reminder", merged, later)
	add("stale-unread-replay", later, phone, laptop)
	a := edit("a", 1, 9000, syncfile.Record{}, false)
	b := edit("b", 1, 1, a, true)
	c := edit("c", 1, 300, syncfile.Record{}, true)
	for n, p := range [][]syncfile.Record{{a, b, c}, {a, c, b}, {b, a, c}, {b, c, a}, {c, a, b}, {c, b, a}} {
		add("three-device-order-"+string(rune('0'+n)), p...)
	}
	if e = json.NewEncoder(os.Stdout).Encode(map[string]any{"cases": cases}); e != nil {
		panic(e)
	}
}
