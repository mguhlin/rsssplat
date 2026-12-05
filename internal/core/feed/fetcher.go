package feed

import (
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/hex"
	"errors"
	"fmt"
	stdhtml "html"
	"io"
	"net"
	"net/http"
	"net/netip"
	"net/url"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strings"
	"sync"
	"syscall"
	"time"

	"github.com/mmcdole/gofeed"
	"golang.org/x/net/html"

	"rsssplat/internal/core/model"
	"rsssplat/internal/core/rules"
	"rsssplat/internal/core/sanitize"
	"rsssplat/internal/storage/mediacache"
	"rsssplat/internal/storage/sqlite"
)

var (
	audioPathRe       = regexp.MustCompile(`(?i)\.(mp3|m4a|ogg|oga|opus|wav|aac)$`)
	videoPathRe       = regexp.MustCompile(`(?i)\.(mp4|m4v|webm|ogv)$`)
	urlDateSlugRe     = regexp.MustCompile(`(?:^|[^0-9])(20[0-9]{2})[-/](0[1-9]|1[0-2])[-/](0[1-9]|[12][0-9]|3[01])(?:[^0-9]|$)`)
	cgnatPrefix       = netip.MustParsePrefix("100.64.0.0/10")
	ErrBlockedAddress = errors.New("blocked connection to local or private network address")
)

// SafeDialControl rejects connections to loopback, private LAN, link-local, cloud metadata,
// CGNAT, multicast, and unspecified IP addresses after DNS resolution (SSRF defense).
func SafeDialControl(_ string, address string, _ syscall.RawConn) error {
	host, _, err := net.SplitHostPort(address)
	if err != nil {
		return ErrBlockedAddress
	}
	addr, err := netip.ParseAddr(host)
	if err != nil {
		return ErrBlockedAddress
	}
	addr = addr.Unmap()
	if addr.IsLoopback() || addr.IsPrivate() || addr.IsLinkLocalUnicast() ||
		addr.IsLinkLocalMulticast() || addr.IsMulticast() || addr.IsUnspecified() ||
		cgnatPrefix.Contains(addr) {
		return fmt.Errorf("%w: %s", ErrBlockedAddress, addr.String())
	}
	return nil
}

const (
	MaxFeedResponseBytes int64 = 10 * 1024 * 1024 // 10 MiB max per feed
	MaxImagesPerArticle        = 24
	UserAgent                  = "RSSsplat/0.3.10 (Portable Offline Desktop Reader)"
)

// ProgressEvent reports real-time sync progress to callers/UI.
type ProgressEvent struct {
	OperationID string `json:"operationId"`
	Completed   int    `json:"completed"`
	Total       int    `json:"total"`
	CurrentFeed string `json:"currentFeed"`
}

// Fetcher coordinates concurrent RSS/Atom/RDF fetching, sanitization, offline image caching, and rules.
type Fetcher struct {
	store        *sqlite.Store
	media        *mediacache.Cache
	httpClient   *http.Client
	imageMu      sync.Mutex
	imageURLs    map[string]string
	imagePending map[string]chan struct{}
}

// NewFetcher constructs a Fetcher with a configurable HTTP client (nil uses default SSRF-hardened client).
func NewFetcher(store *sqlite.Store, media *mediacache.Cache, client *http.Client) *Fetcher {
	if client == nil {
		dialer := &net.Dialer{
			Timeout:   10 * time.Second,
			KeepAlive: 30 * time.Second,
			Control:   SafeDialControl,
		}
		transport := &http.Transport{
			Proxy:                 http.ProxyFromEnvironment,
			DialContext:           dialer.DialContext,
			ForceAttemptHTTP2:     true,
			MaxIdleConns:          32,
			IdleConnTimeout:       60 * time.Second,
			TLSHandshakeTimeout:   10 * time.Second,
			ResponseHeaderTimeout: 20 * time.Second,
		}
		client = &http.Client{
			Timeout:   25 * time.Second,
			Transport: transport,
			CheckRedirect: func(req *http.Request, via []*http.Request) error {
				if len(via) >= 6 {
					return fmt.Errorf("too many redirects")
				}
				if _, err := sanitize.ValidateExternalURL(req.URL.String()); err != nil {
					return err
				}
				return nil
			},
		}
	}
	return &Fetcher{store: store, media: media, httpClient: client, imageURLs: make(map[string]string), imagePending: make(map[string]chan struct{})}
}

// SyncFeeds refreshes the specified feeds concurrently, respecting context cancellation and settings.
func (f *Fetcher) SyncFeeds(ctx context.Context, opID string, feeds []model.Feed, cfg model.Settings, onProgress func(ProgressEvent)) model.SyncSummary {
	started := model.NowUnix()
	summary := model.SyncSummary{
		OperationID:   opID,
		StartedAt:     started,
		TotalFeeds:    len(feeds),
		Notifications: []model.SyncNotification{},
		Results:       make([]model.SyncFeedResult, 0, len(feeds)),
	}
	if len(feeds) == 0 {
		summary.CompletedAt = model.NowUnix()
		return summary
	}

	ruleList, _ := f.store.ListRules(ctx)

	threads := cfg.FeedUpdateThreads
	if threads < 1 {
		threads = 1
	}
	if threads > 16 {
		threads = 16
	}
	if threads > len(feeds) {
		threads = len(feeds)
	}

	jobs := make(chan model.Feed)
	var mu sync.Mutex
	completed := 0

	var wg sync.WaitGroup
	for i := 0; i < threads; i++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			for fd := range jobs {
				if ctx.Err() != nil {
					return
				}
				res, notes, playSound := f.syncOne(ctx, fd, cfg, ruleList)
				mu.Lock()
				completed++
				summary.Results = append(summary.Results, res)
				if res.Error != "" {
					summary.Failed++
				} else {
					summary.Succeeded++
					summary.NewArticles += res.NewArticles
				}
				if playSound {
					summary.PlaySound = true
				}
				if len(notes) > 0 {
					summary.Notifications = append(summary.Notifications, notes...)
				}
				doneCount := completed

				if onProgress != nil {
					onProgress(ProgressEvent{
						OperationID: opID,
						Completed:   doneCount,
						Total:       len(feeds),
						CurrentFeed: fd.Title,
					})
				}
				mu.Unlock()
			}
		}()
	}

	for _, fd := range feeds {
		select {
		case <-ctx.Done():
			summary.Cancelled = true
		case jobs <- fd:
		}
		if ctx.Err() != nil {
			summary.Cancelled = true
			break
		}
	}
	close(jobs)
	wg.Wait()

	// Prune media cache after sync to honor flash-drive budget
	if cfg.CacheImagesOffline && f.media != nil && ctx.Err() == nil {
		pinned, _ := f.store.ListPinnedMediaFiles(ctx)
		maxBytes := int64(cfg.MediaCacheMaxMB) * 1024 * 1024
		_, _, _ = f.media.Prune(maxBytes, pinned)
	}

	summary.CompletedAt = model.NowUnix()
	if ctx.Err() != nil {
		summary.Cancelled = true
	}
	return summary
}

func (f *Fetcher) syncOne(ctx context.Context, fd model.Feed, cfg model.Settings, ruleList []model.Rule) (model.SyncFeedResult, []model.SyncNotification, bool) {
	t0 := time.Now()
	res := model.SyncFeedResult{
		FeedID:    fd.ID,
		FeedTitle: fd.Title,
	}
	reqCtx, cancel := context.WithTimeout(ctx, time.Duration(cfg.FeedTimeoutSeconds)*time.Second)
	defer cancel()

	cleanURL, err := sanitize.ValidateExternalURL(fd.FeedURL)
	if err != nil {
		res.Error = "invalid feed URL"
		_ = f.store.UpdateFeedSyncState(ctx, fd.ID, "", "", "", "", fd.ETag, fd.LastModified, model.NowUnix(), 0, res.Error)
		res.DurationMilli = time.Since(t0).Milliseconds()
		return res, nil, false
	}

	req, err := http.NewRequestWithContext(reqCtx, http.MethodGet, cleanURL, nil)
	if err != nil {
		res.Error = err.Error()
		res.DurationMilli = time.Since(t0).Milliseconds()
		return res, nil, false
	}
	req.Header.Set("User-Agent", UserAgent)
	req.Header.Set("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, application/feed+json, */*;q=0.5")
	if fd.ETag != "" {
		req.Header.Set("If-None-Match", fd.ETag)
	}
	if fd.LastModified != "" {
		req.Header.Set("If-Modified-Since", fd.LastModified)
	}

	resp, err := f.httpClient.Do(req)
	if err != nil {
		res.Error = err.Error()
		_ = f.store.UpdateFeedSyncState(ctx, fd.ID, "", "", "", "", fd.ETag, fd.LastModified, model.NowUnix(), 0, res.Error)
		res.DurationMilli = time.Since(t0).Milliseconds()
		return res, nil, false
	}
	defer resp.Body.Close()

	now := model.NowUnix()
	if resp.StatusCode == http.StatusNotModified {
		res.NotModified = true
		_ = f.store.UpdateFeedSyncState(ctx, fd.ID, "", "", "", "", fd.ETag, fd.LastModified, now, 0, "")
		res.DurationMilli = time.Since(t0).Milliseconds()
		return res, nil, false
	}
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		res.Error = fmt.Sprintf("HTTP %d", resp.StatusCode)
		_ = f.store.UpdateFeedSyncState(ctx, fd.ID, "", "", "", "", fd.ETag, fd.LastModified, now, 0, res.Error)
		res.DurationMilli = time.Since(t0).Milliseconds()
		return res, nil, false
	}

	body, err := io.ReadAll(io.LimitReader(resp.Body, MaxFeedResponseBytes+1))
	if err != nil {
		res.Error = fmt.Sprintf("read feed: %v", err)
		_ = f.store.UpdateFeedSyncState(ctx, fd.ID, "", "", "", "", fd.ETag, fd.LastModified, now, 0, res.Error)
		res.DurationMilli = time.Since(t0).Milliseconds()
		return res, nil, false
	}
	if int64(len(body)) > MaxFeedResponseBytes {
		res.Error = "feed response exceeded 10 MiB limit"
		_ = f.store.UpdateFeedSyncState(ctx, fd.ID, "", "", "", "", fd.ETag, fd.LastModified, now, 0, res.Error)
		res.DurationMilli = time.Since(t0).Milliseconds()
		return res, nil, false
	}

	fp := gofeed.NewParser()
	parsed, err := fp.Parse(bytes.NewReader(body))
	if err != nil {
		res.Error = fmt.Sprintf("parse feed: %v", err)
		_ = f.store.UpdateFeedSyncState(ctx, fd.ID, "", "", "", "", fd.ETag, fd.LastModified, now, 0, res.Error)
		res.DurationMilli = time.Since(t0).Milliseconds()
		return res, nil, false
	}

	siteURL := strings.TrimSpace(parsed.Link)
	if siteURL == "" {
		siteURL = fd.SiteURL
	}
	cleanSite, _ := sanitize.ValidateExternalURL(siteURL)

	// Fetch favicon if missing and enabled
	faviconFile := fd.FaviconFile
	if faviconFile == "" && cfg.FaviconProvider != "none" && f.media != nil {
		faviconFile = f.fetchFavicon(reqCtx, parsed, cleanSite, cleanURL, cfg.FaviconProvider)
	}

	sanOpts := sanitize.Options{
		RemoveIframe: cfg.RemoveTags["iframe"],
		RemoveEmbed:  cfg.RemoveTags["embed"],
	}

	var latestItemAt int64
	var notes []model.SyncNotification
	playSound := false

	maxKeep := fd.MaxItems
	if maxKeep <= 0 {
		maxKeep = cfg.MaxEntriesPerFeed
	}

	type datedItem struct {
		item   *gofeed.Item
		pubAt  int64
		hasTS  bool
		origIx int
	}
	dated := make([]datedItem, len(parsed.Items))
	anyExplicitDate := false
	for idx, it := range parsed.Items {
		ts, ok := resolveItemTimestamp(it, now, idx)
		if ok {
			anyExplicitDate = true
		}
		dated[idx] = datedItem{item: it, pubAt: ts, hasTS: ok, origIx: idx}
	}
	// Sort newest-first before applying maxKeep so oldest-first feeds never drop their newest items,
	// while preserving canonical top-to-bottom feed order when timestamps tie or are absent.
	if anyExplicitDate {
		sort.SliceStable(dated, func(i, j int) bool {
			if dated[i].pubAt != dated[j].pubAt {
				return dated[i].pubAt > dated[j].pubAt
			}
			return dated[i].origIx < dated[j].origIx
		})
	}
	if len(dated) > maxKeep && maxKeep > 0 {
		dated = dated[:maxKeep]
	}

	for _, di := range dated {
		if ctx.Err() != nil {
			break
		}
		art := f.buildArticle(reqCtx, fd, di.item, cleanSite, sanOpts, cfg.CacheImagesOffline, now, di.pubAt)
		if art.PublishedAt > latestItemAt {
			latestItemAt = art.PublishedAt
		}

		// Evaluate rules before insertion
		eval := rules.Evaluate(ruleList, rules.EvalContext{Article: art, FolderID: fd.FolderID})
		if eval.Star {
			art.IsStarred = true
		}
		if eval.MarkRead {
			art.IsRead = true
		}
		if eval.Delete {
			art.IsDeleted = true
			art.IsRead = true
		}
		if len(eval.AddTags) > 0 {
			art.Tags = append(art.Tags, eval.AddTags...)
		}

		aid, isNew, err := f.store.UpsertArticle(ctx, art)
		if err != nil {
			continue
		}
		if isNew {
			res.NewArticles++
			if eval.PlaySound && cfg.SoundEnabled {
				playSound = true
			}
			if eval.Notify && cfg.NotificationsEnabled && !art.IsDeleted {
				notes = append(notes, model.SyncNotification{
					ArticleID: aid,
					FeedTitle: fd.Title,
					Title:     art.Title,
					RuleName:  eval.NotifyRuleName,
					PlaySound: eval.PlaySound && cfg.SoundEnabled,
				})
			}
		}
	}

	_ = f.store.PruneFeedArticles(ctx, fd.ID, maxKeep)
	_ = f.store.UpdateFeedSyncState(
		ctx, fd.ID,
		strings.TrimSpace(parsed.Title),
		cleanSite,
		strings.TrimSpace(parsed.Description),
		faviconFile,
		resp.Header.Get("ETag"),
		resp.Header.Get("Last-Modified"),
		now, latestItemAt, "",
	)

	res.DurationMilli = time.Since(t0).Milliseconds()
	return res, notes, playSound
}

func (f *Fetcher) buildArticle(ctx context.Context, fd model.Feed, item *gofeed.Item, siteBase string, sanOpts sanitize.Options, cacheImages bool, now int64, pubAt int64) model.Article {
	link, _ := sanitize.ValidateExternalURL(item.Link)
	baseURL := link
	if baseURL == "" {
		baseURL = siteBase
	}

	guid := strings.TrimSpace(item.GUID)
	if guid == "" {
		guid = link
	}
	if guid == "" {
		sum := sha256.Sum256([]byte(item.Title + "|" + item.Published + "|" + item.Description))
		guid = hex.EncodeToString(sum[:16])
	}

	rawHTML := item.Content
	if strings.TrimSpace(rawHTML) == "" {
		rawHTML = item.Description
	}

	for _, enc := range item.Enclosures {
		kind := ""
		mediaType := strings.ToLower(strings.Split(enc.Type, ";")[0])
		if strings.HasPrefix(mediaType, "audio/") || mediaType == "application/ogg" {
			kind = "audio"
		}
		if strings.HasPrefix(mediaType, "video/") {
			kind = "video"
		}
		mediaURL := sanitize.ResolveURL(baseURL, enc.URL)
		if kind == "" {
			if u, err := url.Parse(mediaURL); err == nil {
				switch {
				case audioPathRe.MatchString(u.Path):
					kind = "audio"
				case videoPathRe.MatchString(u.Path):
					kind = "video"
				}
			}
		}
		if kind != "" && mediaURL != "" {
			rawHTML += fmt.Sprintf(`<p><%s controls="" preload="none" src="%s"></%s></p>`, kind, stdhtml.EscapeString(mediaURL), kind)
		}
	}

	// Include media enclosure image if not already present in body
	var extraImgURL string
	if item.Image != nil && item.Image.URL != "" {
		extraImgURL = sanitize.ResolveURL(baseURL, item.Image.URL)
	}
	if extraImgURL == "" {
		for _, enc := range item.Enclosures {
			if strings.HasPrefix(strings.ToLower(enc.Type), "image/") && enc.URL != "" {
				extraImgURL = sanitize.ResolveURL(baseURL, enc.URL)
				break
			}
		}
	}
	if extraImgURL != "" && !strings.Contains(rawHTML, extraImgURL) {
		rawHTML = fmt.Sprintf(`<p><img src="%s" alt="" /></p>%s`, extraImgURL, rawHTML)
	}

	// Resolve relative/protocol-relative URLs, lazy data-src attributes, and decode pasted
	// data:image/*;base64 payloads into mediacache BEFORE HTML allowlist sanitization.
	var storeFn func([]byte) (string, error)
	if f.media != nil {
		storeFn = f.media.PutBytes
	}
	normalizedHTML, inlineCachedFiles := sanitize.NormalizeBeforeSanitize(rawHTML, baseURL, storeFn)
	cleanedHTML := sanitize.ArticleHTML(normalizedHTML, sanOpts)

	var thumbFile string
	if len(inlineCachedFiles) > 0 {
		thumbFile = inlineCachedFiles[0]
	}
	if cacheImages && f.media != nil {
		imgURLs := sanitize.ExtractImageURLs(cleanedHTML, baseURL, MaxImagesPerArticle)
		if len(imgURLs) > 0 {
			urlMap := f.downloadImages(ctx, imgURLs)
			if len(urlMap) > 0 {
				cleanedHTML = sanitize.RewriteImages(cleanedHTML, baseURL, urlMap)
				if thumbFile == "" {
					for _, u := range imgURLs {
						if fn, ok := urlMap[u]; ok {
							thumbFile = fn
							break
						}
					}
				}
			}
		}
	}

	author := ""
	if item.Author != nil && strings.TrimSpace(item.Author.Name) != "" {
		author = strings.TrimSpace(item.Author.Name)
	} else if len(item.Authors) > 0 && item.Authors[0] != nil {
		author = strings.TrimSpace(item.Authors[0].Name)
	}

	title := strings.TrimSpace(item.Title)
	if title == "" {
		title = "(Untitled)"
	}

	return model.Article{
		FeedID:        fd.ID,
		FeedTitle:     fd.Title,
		GUID:          guid,
		Title:         title,
		URL:           link,
		Author:        author,
		Summary:       sanitize.StripToPlainText(cleanedHTML, 320),
		ContentHTML:   cleanedHTML,
		ThumbnailFile: thumbFile,
		PublishedAt:   pubAt,
		FetchedAt:     now,
	}
}

func resolveItemTimestamp(item *gofeed.Item, now int64, origIdx int) (int64, bool) {
	if item.PublishedParsed != nil {
		return item.PublishedParsed.UTC().Unix(), true
	}
	if item.UpdatedParsed != nil {
		return item.UpdatedParsed.UTC().Unix(), true
	}
	layouts := []string{
		time.RFC3339,
		time.RFC1123Z,
		time.RFC1123,
		"2006-01-02 15:04:05",
		"2006-01-02",
		"Jan 2, 2006",
		"January 2, 2006",
	}
	for _, raw := range []string{item.Published, item.Updated} {
		s := strings.TrimSpace(raw)
		if s == "" {
			continue
		}
		for _, layout := range layouts {
			if t, err := time.Parse(layout, s); err == nil {
				return t.UTC().Unix(), true
			}
		}
	}
	// Fallback: extract explicit YYYY-MM-DD / YYYY/MM/DD date from item URL or GUID (common on static blogs)
	for _, candidate := range []string{item.Link, item.GUID} {
		if m := urlDateSlugRe.FindStringSubmatch(candidate); len(m) == 4 {
			if t, err := time.Parse("2006-01-02", m[1]+"-"+m[2]+"-"+m[3]); err == nil {
				// Offset slightly by feed order so multiple posts on the same date stay in feed order
				return t.UTC().Add(12*time.Hour).Unix() - int64(origIdx), true
			}
		}
	}
	// Final fallback: strictly decreasing timestamp from now so top-of-feed stays newest
	return now - int64(origIdx), false
}

func (f *Fetcher) downloadImages(ctx context.Context, urls []string) map[string]string {
	out := make(map[string]string)
	var mu sync.Mutex
	sem := make(chan struct{}, 4)
	var wg sync.WaitGroup

	for _, imgURL := range urls {
		if ctx.Err() != nil {
			break
		}
		wg.Add(1)
		sem <- struct{}{}
		go func(u string) {
			defer wg.Done()
			defer func() { <-sem }()
			filename := f.cachedImage(ctx, u)
			if filename == "" {
				return
			}

			mu.Lock()
			out[u] = filename
			mu.Unlock()
		}(imgURL)
	}
	wg.Wait()
	return out
}

// Cached image URLs are reused during this app session. Pruned/cleared files are fetched again.
// Waiting for another worker respects this feed's deadline.
func (f *Fetcher) cachedImage(ctx context.Context, u string) string {
	for {
		f.imageMu.Lock()
		if filename := f.imageURLs[u]; filename != "" {
			if info, err := os.Stat(filepath.Join(f.media.Dir(), filename)); err == nil && !info.IsDir() {
				f.imageMu.Unlock()
				return filename
			}
			delete(f.imageURLs, u)
		}
		if pending := f.imagePending[u]; pending != nil {
			f.imageMu.Unlock()
			select {
			case <-ctx.Done():
				return ""
			case <-pending:
				continue
			}
		}
		done := make(chan struct{})
		f.imagePending[u] = done
		f.imageMu.Unlock()
		filename := f.fetchImage(ctx, u)
		f.imageMu.Lock()
		if filename != "" {
			if len(f.imageURLs) >= 2048 {
				clear(f.imageURLs)
			}
			f.imageURLs[u] = filename
		}
		delete(f.imagePending, u)
		close(done)
		f.imageMu.Unlock()
		return filename
	}
}
func (f *Fetcher) fetchImage(ctx context.Context, u string) string {
	imgCtx, cancel := context.WithTimeout(ctx, 12*time.Second)
	defer cancel()
	req, err := http.NewRequestWithContext(imgCtx, http.MethodGet, u, nil)
	if err != nil {
		return ""
	}
	req.Header.Set("User-Agent", UserAgent)
	req.Header.Set("Accept", "image/webp,image/png,image/jpeg,image/gif,*/*;q=0.5")
	resp, err := f.httpClient.Do(req)
	if err != nil {
		return ""
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return ""
	}
	filename, err := f.media.PutReader(resp.Body)
	if err != nil {
		return ""
	}
	return filename
}

func (f *Fetcher) fetchFavicon(ctx context.Context, parsed *gofeed.Feed, siteURL, feedURL, provider string) string {
	var candidates []string
	if parsed != nil && parsed.Image != nil && parsed.Image.URL != "" {
		if u := sanitize.ResolveURL(siteURL, parsed.Image.URL); u != "" {
			candidates = append(candidates, u)
		}
	}

	host := extractHost(siteURL)
	if host == "" {
		host = extractHost(feedURL)
	}

	if host != "" {
		switch provider {
		case "duckduckgo":
			candidates = append(candidates, "https://icons.duckduckgo.com/ip3/"+url.PathEscape(host)+".ico")
		case "google":
			candidates = append(candidates, "https://www.google.com/s2/favicons?sz=32&domain="+url.QueryEscape(host))
		}
		// Always try direct site /favicon.ico as primary or fallback
		base := siteURL
		if base == "" {
			base = feedURL
		}
		if u, err := url.Parse(base); err == nil && u.Scheme != "" && u.Host != "" {
			directIco := u.Scheme + "://" + u.Host + "/favicon.ico"
			if provider == "direct" {
				candidates = append([]string{directIco}, candidates...)
			} else {
				candidates = append(candidates, directIco)
			}
		}
	}

	for _, cand := range candidates {
		icoCtx, cancel := context.WithTimeout(ctx, 8*time.Second)
		req, err := http.NewRequestWithContext(icoCtx, http.MethodGet, cand, nil)
		if err != nil {
			cancel()
			continue
		}
		req.Header.Set("User-Agent", UserAgent)
		resp, err := f.httpClient.Do(req)
		if err != nil {
			cancel()
			continue
		}
		if resp.StatusCode >= 200 && resp.StatusCode < 300 {
			fn, err := f.media.PutReader(resp.Body)
			resp.Body.Close()
			cancel()
			if err == nil && fn != "" {
				return fn
			}
			continue
		}
		resp.Body.Close()
		cancel()
	}
	return ""
}

// DiscoverFeedURL checks if rawURL is already a feed; if it's an HTML webpage, discovers <link rel="alternate"> feeds.
func (f *Fetcher) DiscoverFeedURL(ctx context.Context, rawURL string) (feedURL string, title string, siteURL string, err error) {
	cleanURL, err := sanitize.ValidateExternalURL(rawURL)
	if err != nil {
		return "", "", "", err
	}
	reqCtx, cancel := context.WithTimeout(ctx, 15*time.Second)
	defer cancel()

	req, err := http.NewRequestWithContext(reqCtx, http.MethodGet, cleanURL, nil)
	if err != nil {
		return "", "", "", err
	}
	req.Header.Set("User-Agent", UserAgent)
	resp, err := f.httpClient.Do(req)
	if err != nil {
		return "", "", "", err
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return "", "", "", fmt.Errorf("HTTP %d fetching %s", resp.StatusCode, cleanURL)
	}
	body, err := io.ReadAll(io.LimitReader(resp.Body, 4*1024*1024))
	if err != nil {
		return "", "", "", err
	}

	// First try parsing directly as a feed
	fp := gofeed.NewParser()
	if parsed, parseErr := fp.Parse(bytes.NewReader(body)); parseErr == nil && parsed != nil {
		st, _ := sanitize.ValidateExternalURL(parsed.Link)
		return cleanURL, strings.TrimSpace(parsed.Title), st, nil
	}

	// Otherwise inspect HTML for <link rel="alternate" type="application/rss+xml|atom+xml">
	doc, err := html.Parse(bytes.NewReader(body))
	if err != nil {
		return "", "", "", fmt.Errorf("URL is not a valid RSS/Atom feed")
	}
	var discovered string
	var pageTitle string
	var walk func(*html.Node)
	walk = func(n *html.Node) {
		if n.Type == html.ElementNode {
			if n.Data == "title" && n.FirstChild != nil && pageTitle == "" {
				pageTitle = strings.TrimSpace(n.FirstChild.Data)
			}
			if n.Data == "link" && discovered == "" {
				var rel, typ, href string
				for _, a := range n.Attr {
					switch strings.ToLower(a.Key) {
					case "rel":
						rel = strings.ToLower(a.Val)
					case "type":
						typ = strings.ToLower(a.Val)
					case "href":
						href = strings.TrimSpace(a.Val)
					}
				}
				if strings.Contains(rel, "alternate") && (strings.Contains(typ, "rss") || strings.Contains(typ, "atom") || strings.Contains(typ, "feed+json")) && href != "" {
					discovered = sanitize.ResolveURL(cleanURL, href)
				}
			}
		}
		for c := n.FirstChild; c != nil; c = c.NextSibling {
			walk(c)
		}
	}
	walk(doc)
	if discovered == "" {
		return "", "", "", fmt.Errorf("no RSS or Atom feed found at %s", cleanURL)
	}
	return discovered, pageTitle, cleanURL, nil
}

func extractHost(raw string) string {
	u, err := url.Parse(raw)
	if err != nil {
		return ""
	}
	return u.Hostname()
}
