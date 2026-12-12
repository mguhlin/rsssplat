package syncfile

import (
	"encoding/json"
	"fmt"
	"math/rand"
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

func TestCausalUnreadConflictAndLaterRead(t *testing.T) {
	baseline := state(t, "read", "seed", 1000, Record{}, true)
	phone := state(t, "read", "phone", 1, baseline, false)
	laptop := state(t, "read", "laptop", 900000000, baseline, true)
	merged, err := MergeRecord(phone, laptop)
	if err != nil {
		t.Fatal(err)
	}
	if *merged.Value.Bool || len(merged.ReadVersions) != 2 {
		t.Fatalf("offline unread was lost: %+v", merged)
	}
	// Reading after receiving the conflict replaces both active edits, even when
	// this device's wall clock is behind every other device.
	later := state(t, "read", "laptop", 2, merged, true)
	result, err := MergeRecord(merged, later)
	if err != nil || !*result.Value.Bool || len(result.ReadVersions) != 1 {
		t.Fatalf("later observed read did not clear unread: %+v %v", result, err)
	}
	stale, err := MergeRecord(result, phone)
	if err != nil || !*stale.Value.Bool {
		t.Fatal("stale unread returned", err)
	}
}

func TestReadRegisterMergePermutationsAndReplay(t *testing.T) {
	a := state(t, "read", "a", 10000, Record{}, false)
	b := state(t, "read", "b", 1, a, true)
	c := state(t, "read", "c", 500, Record{}, true)
	// A boolean-only winner plus joined clock fails this three-device history.
	var expected string
	permutations := [][]Record{{a, b, c}, {a, c, b}, {b, a, c}, {b, c, a}, {c, a, b}, {c, b, a}}
	for _, p := range permutations {
		left, e := MergeRecord(p[0], p[1])
		if e != nil {
			t.Fatal(e)
		}
		left, e = MergeRecord(left, p[2])
		if e != nil {
			t.Fatal(e)
		}
		right, e := MergeRecord(p[1], p[2])
		if e != nil {
			t.Fatal(e)
		}
		right, e = MergeRecord(p[0], right)
		if e != nil {
			t.Fatal(e)
		}
		for _, r := range []Record{left, right} {
			if !*r.Value.Bool {
				t.Fatal("causally superseded unread resurrected", r)
			}
			data, e := Encode(Document{Format: Format, Records: []Record{r}})
			if e != nil {
				t.Fatal(e)
			}
			if expected == "" {
				expected = string(data)
			}
			if string(data) != expected {
				t.Fatalf("group/order changed result\n%s\n%s", expected, data)
			}
			replay, e := MergeRecord(r, a)
			if e != nil || !*replay.Value.Bool {
				t.Fatal("replay changed winner", e)
			}
		}
	}
}

func TestReadFormatUpgradeAndInvalidFrontiers(t *testing.T) {
	a := state(t, "read", "phone", 5, Record{}, false)
	data, e := Encode(Document{Format: Format, Records: []Record{a}})
	if e != nil {
		t.Fatal(e)
	}
	legacy := a
	legacy.ReadVersions = nil
	raw, e := json.Marshal(Document{Format: LegacyFormat, Records: []Record{legacy}})
	if e != nil {
		t.Fatal(e)
	}
	upgraded, e := Decode(raw)
	if e != nil || upgraded.Format != Format || len(upgraded.Records[0].ReadVersions) != 1 || *upgraded.Records[0].Value.Bool {
		t.Fatal("v1 baseline migration failed", e)
	}
	wrong := strings.Replace(string(raw), LegacyFormat, Format, 1)
	if _, e = Decode([]byte(wrong)); e == nil {
		t.Fatal("v2 accepted missing causal versions")
	}
	if _, e = Decode([]byte(strings.Replace(string(data), Format, LegacyFormat, 1))); e == nil {
		t.Fatal("legacy file accepted v2 metadata")
	}
	for _, bad := range []ReadVersion{{Actor: "bad space", Counter: 5, Value: boolean(false)}, {Actor: "phone", Counter: 4, Value: boolean(false)}, {Actor: "phone", Counter: 5}} {
		broken := a
		broken.ReadVersions = []ReadVersion{bad}
		if Valid(broken) == nil {
			t.Fatal("accepted invalid read version", bad)
		}
	}
	bad := a
	bad.ReadVersions = []ReadVersion{a.ReadVersions[0], a.ReadVersions[0]}
	if Valid(bad) == nil {
		t.Fatal("duplicate device version accepted")
	}
	bad = a
	bad.Value.Bool = boolean(true)
	if Valid(bad) == nil {
		t.Fatal("inconsistent resolved boolean accepted")
	}
}

// Independent full-event reference model checks bounded frontiers against
// histories containing clock skew, reordered delivery and repeated merges.
func TestReadRegisterAgainstFullHistory(t *testing.T) {
	type event struct {
		read bool
		seen map[string]bool
	}
	events := map[string]event{}
	known := make([]map[string]bool, 4)
	replicas := make([]Record, 4)
	seq := make([]int64, 4)
	for i := range known {
		known[i] = map[string]bool{}
	}
	random := rand.New(rand.NewSource(991))
	for step := 0; step < 600; step++ {
		i := random.Intn(4)
		if step > 10 && step%3 == 0 {
			j := random.Intn(4)
			if replicas[j].Kind == "" {
				continue
			}
			if replicas[i].Kind == "" {
				replicas[i] = replicas[j]
			} else {
				r, e := MergeRecord(replicas[i], replicas[j])
				if e != nil {
					t.Fatal(e)
				}
				replicas[i] = r
			}
			for id := range known[j] {
				known[i][id] = true
			}
		} else {
			actor := fmt.Sprintf("device-%d", i)
			seq[i]++
			read := random.Intn(2) == 0
			seen := map[string]bool{}
			for id := range known[i] {
				seen[id] = true
			}
			id := fmt.Sprintf("%s/%d", actor, seq[i])
			events[id] = event{read, seen}
			known[i][id] = true
			v := Value{Feed: "https://example.org/rss", GUID: "id", URL: "https://example.org/item", Title: "日本語 · مثال", Bool: boolean(read)}
			var e error
			replicas[i], e = Change(replicas[i], "read", ArticleKey(v.Feed, v.GUID, v.URL), v, actor, seq[i], int64(random.Intn(2))*9000000000000+int64(step))
			if e != nil {
				t.Fatal(e)
			}
		}
		for k, r := range replicas {
			if r.Kind == "" {
				continue
			}
			active := map[string]bool{}
			read := true
			for id := range known[k] {
				superseded := false
				for other := range known[k] {
					if events[other].seen[id] {
						superseded = true
						break
					}
				}
				if !superseded {
					active[id] = true
					read = read && events[id].read
				}
			}
			if *r.Value.Bool != read || len(r.ReadVersions) != len(active) {
				t.Fatalf("step %d replica %d differs from full-history model", step, k)
			}
			for _, v := range r.ReadVersions {
				if !active[fmt.Sprintf("%s/%d", v.Actor, v.Counter)] {
					t.Fatalf("unexpected active version at step %d", step)
				}
			}
		}
	}
}

// Captured from the installed Android Java implementation, not Go encoding.
func TestAndroidV2Frontier(t *testing.T) {
	data, err := os.ReadFile("testdata/android-v2.json")
	if err != nil {
		t.Fatal(err)
	}
	d, err := Decode(data)
	if err != nil {
		t.Fatal(err)
	}
	if len(d.Records) != 1 || *d.Records[0].Value.Bool || len(d.Records[0].ReadVersions) != 2 {
		t.Fatal("Android conflict frontier lost")
	}
	old := d.Records[0]
	read := true
	next, err := Change(old, old.Kind, old.Key, Value{Feed: old.Value.Feed, GUID: old.Value.GUID, URL: old.Value.URL, Bool: &read}, "desktop", 1, 1)
	if err != nil {
		t.Fatal(err)
	}
	result, err := MergeRecord(old, next)
	if err != nil || !*result.Value.Bool || len(result.ReadVersions) != 1 {
		t.Fatalf("observed Android reminder not cleared: %+v %v", result, err)
	}
	for i := 0; i < 3; i++ {
		result, err = MergeRecord(result, old)
		if err != nil || !*result.Value.Bool {
			t.Fatalf("stale Android replay: %v", err)
		}
	}
}
