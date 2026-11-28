package syncfile

import (
	"encoding/json"
	"os"
	"strings"
	"testing"
)

func boolean(value bool) *bool { return &value }
func state(t *testing.T, kind, actor string, stamp int64, old Record, value bool) Record {
	t.Helper()
	v := Value{Feed: "https://example.org/rss", URL: "https://example.org/item", GUID: "id", Title: "日本語 · مثال", Bool: boolean(value)}
	r, e := Change(old, kind, ArticleKey(v.Feed, v.GUID, v.URL), v, actor, stamp, stamp)
	if e != nil {
		t.Fatal(e)
	}
	return r
}
func TestOfflineMergeConvergesAcrossGrouping(t *testing.T) {
	a := state(t, "read", "device-a", 1, Record{}, false)
	b := state(t, "read", "device-b", 2, Record{}, true)
	c := state(t, "read", "device-a", 3, a, true)
	ab, e := MergeRecord(a, b)
	if e != nil {
		t.Fatal(e)
	}
	left, e := MergeRecord(ab, c)
	if e != nil {
		t.Fatal(e)
	}
	ac, _ := MergeRecord(a, c)
	right, _ := MergeRecord(ac, b)
	if Fingerprint(left.Value) != Fingerprint(right.Value) || !*left.Value.Bool {
		t.Fatalf("non-convergent merge: %+v %+v", left, right)
	}
	reverse, _ := MergeRecord(b, a)
	if Fingerprint(reverse.Value) != Fingerprint(ab.Value) {
		t.Fatal("merge is not commutative")
	}
	same, _ := MergeRecord(left, left)
	if Fingerprint(same.Value) != Fingerprint(left.Value) {
		t.Fatal("merge is not idempotent")
	}
	// A clock running behind still produces a later logical revision after observing remote state.
	changed, e := Change(left, "read", left.Key, Value{Feed: left.Value.Feed, URL: left.Value.URL, GUID: left.Value.GUID, Bool: boolean(false)}, "device-b", 4, 0)
	if e != nil {
		t.Fatal(e)
	}
	result, _ := MergeRecord(left, changed)
	if *result.Value.Bool || changed.Stamp <= left.Stamp {
		t.Fatal("later intentional unread edit lost")
	}
}
func TestRoundTripAndRejectUntrustedInputs(t *testing.T) {
	r := state(t, "read", "phone", 1, Record{}, true)
	d := Document{Format: Format, Records: []Record{r}}
	b, e := Encode(d)
	if e != nil {
		t.Fatal(e)
	}
	out, e := Decode(b)
	if e != nil || len(out.Records) != 1 || Fingerprint(out.Records[0].Value) != Fingerprint(r.Value) {
		t.Fatalf("roundtrip: %v", e)
	}
	cases := [][]byte{nil, []byte(`{}`), append(append([]byte{}, b...), []byte(` {}`)...), []byte(strings.Replace(string(b), r.Value.URL, "javascript:alert(1)", 1)), []byte(strings.Repeat("[", 13) + strings.Repeat("]", 13))}
	for _, input := range cases {
		if _, e = Decode(input); e == nil {
			t.Fatalf("accepted invalid sync bytes: %.80s", input)
		}
	}
	var object map[string]any
	_ = json.Unmarshal(b, &object)
	object["format"] = "rsssplat-sync/v99"
	wrong, _ := json.Marshal(object)
	if _, e = Decode(wrong); e == nil {
		t.Fatal("future format accepted")
	}
}

func TestAndroidGoldenFixture(t *testing.T) {
	// Emitted by native Android UpgradeChecks, with deliberately non-ASCII metadata.
	b, err := os.ReadFile("testdata/android.json")
	if err != nil {
		t.Fatal(err)
	}
	raw := string(b)
	d, e := Decode([]byte(raw))
	if e != nil || len(d.Records) != 1 || *d.Records[0].Value.Bool {
		t.Fatalf("native fixture: %v", e)
	}
	if ArticleKey("https://example.org/rss", " id ", "https://example.org/a") != ArticleKey("https://example.org/rss", "id", "https://example.org/b") {
		t.Fatal("publisher GUID identity changed with URL")
	}
}
