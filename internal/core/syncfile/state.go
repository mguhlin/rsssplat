// Package syncfile merges optional reader state without sharing databases or caches.
package syncfile

import (
	"bytes"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/url"
	"regexp"
	"sort"
	"strconv"
	"strings"
)

const Format = "rsssplat-sync/v2"
const LegacyFormat = "rsssplat-sync/v1"
const MaxBytes = 16 << 20
const MaxRecords = 100000
const MaxCounter int64 = 9007199254740991

var actorRE = regexp.MustCompile(`^[A-Za-z0-9-]{1,64}$`)

type Value struct {
	Feed      string `json:"feed"`
	GUID      string `json:"guid,omitempty"`
	URL       string `json:"url,omitempty"`
	Title     string `json:"title,omitempty"`
	Folder    string `json:"folder,omitempty"`
	Bool      *bool  `json:"value,omitempty"`
	Position  int    `json:"position,omitempty"`
	Published int64  `json:"published,omitempty"`
}

// ReadVersion is an active causal edit (a device/counter dot). Only concurrent
// edits remain active; the clock retains knowledge of superseded edits.
type ReadVersion struct {
	Actor   string `json:"actor"`
	Counter int64  `json:"counter"`
	Value   *bool  `json:"value"`
}
type Record struct {
	ReadVersions []ReadVersion    `json:"read_versions,omitempty"`
	Kind         string           `json:"kind"`
	Key          string           `json:"key"`
	Value        Value            `json:"value"`
	Clock        map[string]int64 `json:"clock"`
	Stamp        int64            `json:"stamp"`
	Actor        string           `json:"actor"`
}
type Document struct {
	Format  string   `json:"format"`
	Records []Record `json:"records"`
}

func ArticleKey(feed, guid, link string) string {
	id := "guid:" + strings.TrimSpace(guid)
	if strings.TrimSpace(guid) == "" {
		id = "url:" + link
	}
	sum := sha256.Sum256([]byte(feed + "\n" + id))
	return hex.EncodeToString(sum[:])
}

func Index(r Record) string { return r.Kind + "\n" + r.Key }
func Empty() Document       { return Document{Format: Format, Records: []Record{}} }
func Valid(r Record) error {
	if !actorRE.MatchString(r.Actor) || r.Stamp < 0 || r.Stamp > MaxCounter || len(r.Clock) == 0 || len(r.Clock) > 32 {
		return errors.New("invalid sync clock")
	}
	for actor, n := range r.Clock {
		if !actorRE.MatchString(actor) || n < 1 || n > MaxCounter {
			return errors.New("invalid sync counter")
		}
	}
	if r.Clock[r.Actor] == 0 {
		return errors.New("sync actor missing from clock")
	}
	u, e := url.Parse(r.Value.Feed)
	if e != nil || u.Host == "" || (u.Scheme != "https" && u.Scheme != "http") || u.User != nil {
		return errors.New("invalid subscription URL")
	}
	for _, text := range []string{r.Key, r.Value.Feed, r.Value.GUID, r.Value.URL, r.Value.Title, r.Value.Folder} {
		if len(text) > 8192 || strings.ContainsRune(text, 0) {
			return errors.New("invalid sync text")
		}
	}
	if r.Value.URL != "" {
		link, err := url.Parse(r.Value.URL)
		if err != nil || link.Host == "" || link.User != nil || (link.Scheme != "http" && link.Scheme != "https") {
			return errors.New("invalid article URL")
		}
	}
	if r.Value.Published < 0 || r.Value.Published > MaxCounter {
		return errors.New("invalid publication time")
	}
	if len(r.Value.Feed) > 4096 || len(r.Value.URL) > 4096 || r.Value.Position < 0 || r.Value.Position > 10000 {
		return errors.New("invalid reading position")
	}
	switch r.Kind {
	case "feed":
		if r.Key != r.Value.Feed {
			return errors.New("invalid feed identity")
		}
	case "read", "star":
		if r.Value.Bool == nil || r.Key != ArticleKey(r.Value.Feed, r.Value.GUID, r.Value.URL) {
			return errors.New("invalid article state")
		}
	case "position", "entry":
		if r.Key != ArticleKey(r.Value.Feed, r.Value.GUID, r.Value.URL) {
			return errors.New("invalid article position")
		}
	case "session":
		if r.Key != "last" {
			return errors.New("invalid session identity")
		}
	default:
		return errors.New("unsupported sync record")
	}
	if r.ReadVersions != nil && len(r.ReadVersions) == 0 {
		return errors.New("empty causal read versions")
	}
	if r.Kind != "read" && r.ReadVersions != nil {
		return errors.New("read versions on another field")
	}
	if r.Kind == "read" && len(r.ReadVersions) > 0 {
		if len(r.ReadVersions) > 32 {
			return errors.New("too many concurrent read versions")
		}
		seen := map[string]bool{}
		read := true
		for _, v := range r.ReadVersions {
			if !actorRE.MatchString(v.Actor) || v.Counter < 1 || v.Counter != r.Clock[v.Actor] || v.Value == nil || seen[v.Actor] {
				return errors.New("invalid causal read version")
			}
			seen[v.Actor] = true
			read = read && *v.Value
		}
		if read != *r.Value.Bool {
			return errors.New("read value differs from causal versions")
		}
	}
	return nil
}

// Normalize imports an already-resolved v1/local record as a single baseline.
// It cannot reconstruct conflicts that the old timestamp policy already lost.
func Normalize(r Record) (Record, error) {
	if err := Valid(r); err != nil {
		return r, err
	}
	if r.Kind == "read" && len(r.ReadVersions) == 0 {
		r.ReadVersions = []ReadVersion{{Actor: r.Actor, Counter: r.Clock[r.Actor], Value: r.Value.Bool}}
	}
	if len(r.ReadVersions) > 0 {
		r.ReadVersions = append([]ReadVersion(nil), r.ReadVersions...)
		sort.Slice(r.ReadVersions, func(i, j int) bool { return r.ReadVersions[i].Actor < r.ReadVersions[j].Actor })
	}
	return r, nil
}

// IsLegacy is used only after Decode succeeds, to preserve pre-upgrade bytes.
func IsLegacy(data []byte) bool {
	var header struct {
		Format string `json:"format"`
	}
	return json.Unmarshal(data, &header) == nil && header.Format == LegacyFormat
}
func Decode(data []byte) (Document, error) {
	if len(data) == 0 || len(data) > MaxBytes {
		return Document{}, errors.New("sync file is empty or exceeds 16 MiB")
	}
	// Bound nested input before the JSON decoder allocates maps.
	depth := 0
	quoted, escape := false, false
	for _, c := range data {
		if quoted {
			if escape {
				escape = false
			} else if c == '\\' {
				escape = true
			} else if c == '"' {
				quoted = false
			}
			continue
		}
		if c == '"' {
			quoted = true
		} else if c == '{' || c == '[' {
			depth++
			if depth > 12 {
				return Document{}, errors.New("sync JSON is too deeply nested")
			}
		} else if c == '}' || c == ']' {
			depth--
		}
	}
	decoder := json.NewDecoder(bytes.NewReader(data))
	var document Document
	if e := decoder.Decode(&document); e != nil {
		return document, e
	}
	var trailing any
	if e := decoder.Decode(&trailing); e != io.EOF {
		return document, errors.New("trailing sync data")
	}
	if (document.Format != Format && document.Format != LegacyFormat) || document.Records == nil || len(document.Records) > MaxRecords {
		return document, errors.New("unsupported sync format or size")
	}
	for i, record := range document.Records {
		if record.Kind == "read" && ((document.Format == Format && len(record.ReadVersions) == 0) || (document.Format == LegacyFormat && record.ReadVersions != nil)) {
			return document, errors.New("read metadata does not match sync format; upgrade every device")
		}
		normalized, err := Normalize(record)
		if err != nil {
			return document, err
		}
		document.Records[i] = normalized
	}
	document.Format = Format
	return document, nil
}
func Encode(d Document) ([]byte, error) {
	if d.Format != Format || len(d.Records) > MaxRecords {
		return nil, errors.New("invalid sync document")
	}
	sort.Slice(d.Records, func(i, j int) bool { return Index(d.Records[i]) < Index(d.Records[j]) })
	for i, r := range d.Records {
		normalized, err := Normalize(r)
		if err != nil {
			return nil, err
		}
		d.Records[i] = normalized
	}
	b, e := json.Marshal(d)
	if len(b) > MaxBytes {
		return nil, errors.New("sync file exceeds 16 MiB")
	}
	return b, e
}
func Fingerprint(v Value) string {
	boolean := ""
	if v.Bool != nil {
		boolean = strconv.FormatBool(*v.Bool)
	}
	return strings.Join([]string{v.Feed, v.GUID, v.URL, v.Title, v.Folder, boolean, strconv.Itoa(v.Position), strconv.FormatInt(v.Published, 10)}, "\x00")
}
func order(a, b Record) int {
	if a.Stamp != b.Stamp {
		if a.Stamp > b.Stamp {
			return 1
		}
		return -1
	}
	if n := strings.Compare(a.Actor, b.Actor); n != 0 {
		return n
	}
	av, bv := a.Value, b.Value
	if a.Kind == "read" {
		av.Bool = nil
		bv.Bool = nil
	} // Metadata ranking is independent of the resolved read bit.
	return strings.Compare(Fingerprint(av), Fingerprint(bv))
}
func MergeRecord(a, b Record) (Record, error) {
	if Index(a) != Index(b) {
		return a, errors.New("different sync identities")
	}
	var err error
	a, err = Normalize(a)
	if err != nil {
		return a, err
	}
	b, err = Normalize(b)
	if err != nil {
		return a, err
	}
	clock := map[string]int64{}
	for actor, n := range a.Clock {
		clock[actor] = n
	}
	for actor, n := range b.Clock {
		if n > clock[actor] {
			clock[actor] = n
		}
	}
	chosen := a
	if order(b, a) > 0 {
		chosen = b
	}
	chosen.Clock = clock
	if a.Kind == "read" {
		// Observed-remove multi-value register: retain an edit present on both
		// sides, or one the other side has not yet observed. Joining only clocks
		// and a chosen boolean would lose concurrency and break associativity.
		versions := map[string]ReadVersion{}
		for _, v := range a.ReadVersions {
			for _, w := range b.ReadVersions {
				if v.Actor == w.Actor && v.Counter == w.Counter && *v.Value != *w.Value {
					return chosen, errors.New("conflicting values for one read edit")
				}
			}
		}
		retain := func(local, remote Record) {
			for _, v := range local.ReadVersions {
				present := false
				for _, w := range remote.ReadVersions {
					if v.Actor == w.Actor && v.Counter == w.Counter {
						present = true
					}
				}
				if present || v.Counter > remote.Clock[v.Actor] {
					versions[v.Actor] = v
				}
			}
		}
		retain(a, b)
		retain(b, a)
		if len(versions) == 0 {
			return chosen, errors.New("inconsistent causal read history")
		}
		chosen.ReadVersions = nil
		read := true
		for _, v := range versions {
			chosen.ReadVersions = append(chosen.ReadVersions, v)
			read = read && *v.Value
		}
		sort.Slice(chosen.ReadVersions, func(i, j int) bool { return chosen.ReadVersions[i].Actor < chosen.ReadVersions[j].Actor })
		chosen.Value.Bool = &read
	}
	if len(clock) > 32 {
		return chosen, errors.New("sync record exceeds 32 device clocks")
	}
	return chosen, nil
}
func Merge(documents ...Document) (Document, error) {
	records := map[string]Record{}
	for _, d := range documents {
		if d.Format != Format {
			return Empty(), errors.New("unsupported sync format")
		}
		for _, r := range d.Records {
			var normalizeErr error
			r, normalizeErr = Normalize(r)
			if normalizeErr != nil {
				return Empty(), normalizeErr
			}
			index := Index(r)
			if old, ok := records[index]; ok {
				var e error
				r, e = MergeRecord(old, r)
				if e != nil {
					return Empty(), e
				}
			}
			records[index] = r
			if len(records) > MaxRecords {
				return Empty(), errors.New("too many sync records")
			}
		}
	}
	result := Empty()
	for _, r := range records {
		result.Records = append(result.Records, r)
	}
	sort.Slice(result.Records, func(i, j int) bool { return Index(result.Records[i]) < Index(result.Records[j]) })
	return result, nil
}
func Change(old Record, kind, key string, value Value, actor string, sequence, stamp int64) (Record, error) {
	clock := map[string]int64{}
	for a, n := range old.Clock {
		clock[a] = n
	}
	if sequence <= clock[actor] {
		sequence = clock[actor] + 1
	}
	clock[actor] = sequence
	if stamp <= old.Stamp {
		stamp = old.Stamp + 1
	}
	r := Record{Kind: kind, Key: key, Value: value, Clock: clock, Stamp: stamp, Actor: actor}
	if kind == "read" {
		r.ReadVersions = []ReadVersion{{Actor: actor, Counter: sequence, Value: value.Bool}}
	}
	if e := Valid(r); e != nil {
		return r, fmt.Errorf("local sync change: %w", e)
	}
	return r, nil
}
