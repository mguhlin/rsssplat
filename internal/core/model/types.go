package model

import (
	"regexp"
	"time"
)

var (
	validWidthRe      = regexp.MustCompile(`^(default|100%|[0-9]{3,4}px)$`)
	validFontFamilyRe = regexp.MustCompile(`^[a-zA-Z0-9 ,"'_\-]{1,220}$`)
)

// Folder groups feeds in the left navigator.
type Folder struct {
	ID        int64  `json:"id"`
	Name      string `json:"name"`
	ParentID  int64  `json:"parentId"`
	SortOrder int    `json:"sortOrder"`
	Expanded  bool   `json:"expanded"`
	CreatedAt int64  `json:"createdAt"`
}

// Feed represents a subscribed RSS/Atom/RDF/JSON source.
type Feed struct {
	ID               int64  `json:"id"`
	FolderID         int64  `json:"folderId"`
	Title            string `json:"title"`
	FeedURL          string `json:"feedUrl"`
	SiteURL          string `json:"siteUrl"`
	Description      string `json:"description"`
	FaviconFile      string `json:"faviconFile"`
	ETag             string `json:"etag"`
	LastModified     string `json:"lastModified"`
	ScanIntervalMins int    `json:"scanIntervalMins"`
	MaxItems         int    `json:"maxItems"`
	LastFetchedAt    int64  `json:"lastFetchedAt"`
	LastItemAt       int64  `json:"lastItemAt"`
	LastError        string `json:"lastError"`
	ErrorCount       int    `json:"errorCount"`
	UnreadCount      int    `json:"unreadCount"`
	TotalCount       int    `json:"totalCount"`
	SortOrder        int    `json:"sortOrder"`
	CreatedAt        int64  `json:"createdAt"`
}

// Article represents a single feed item stored locally.
type Article struct {
	ReadHideAfter   int64    `json:"readHideAfter"` // local navigation deadline in Unix milliseconds
	ID              int64    `json:"id"`
	FeedID          int64    `json:"feedId"`
	FeedTitle       string   `json:"feedTitle"`
	FeedFaviconFile string   `json:"feedFaviconFile"`
	GUID            string   `json:"guid"`
	Title           string   `json:"title"`
	URL             string   `json:"url"`
	Author          string   `json:"author"`
	Summary         string   `json:"summary"`
	ContentHTML     string   `json:"contentHtml"`
	ThumbnailFile   string   `json:"thumbnailFile"`
	PublishedAt     int64    `json:"publishedAt"`
	FetchedAt       int64    `json:"fetchedAt"`
	IsRead          bool     `json:"isRead"`
	IsStarred       bool     `json:"isStarred"`
	IsDeleted       bool     `json:"isDeleted"`
	Tags            []string `json:"tags"`
}

// Tag represents a user-defined label applied to articles.
type Tag struct {
	ID    int64  `json:"id"`
	Name  string `json:"name"`
	Color string `json:"color"`
	Count int    `json:"count"`
}

// RuleCondition defines one predicate of a rule.
type RuleCondition struct {
	Field         string `json:"field"`    // feed_id, folder_id, title, content, author, url
	Operator      string `json:"operator"` // contains, not_contains, equals, regex
	Value         string `json:"value"`
	CaseSensitive bool   `json:"caseSensitive"`
}

// RuleAction defines one effect of a matching rule.
type RuleAction struct {
	Type  string `json:"type"`  // add_tag, star, mark_read, delete, notify, sound
	Value string `json:"value"` // tag name or optional note
}

// Rule defines automated processing on incoming or existing articles.
type Rule struct {
	ID         int64           `json:"id"`
	Name       string          `json:"name"`
	Enabled    bool            `json:"enabled"`
	Priority   int             `json:"priority"`
	MatchMode  string          `json:"matchMode"` // "all" or "any"
	Conditions []RuleCondition `json:"conditions"`
	Actions    []RuleAction    `json:"actions"`
	CreatedAt  int64           `json:"createdAt"`
}

// Settings holds all user-configurable preferences.
type Settings struct {
	Theme                 string            `json:"theme"`               // light, dark
	Locale                string            `json:"locale"`              // en_US or custom
	FeedTimeoutSeconds    int               `json:"feedTimeoutSeconds"`  // default 25
	ScanIntervalMinutes   int               `json:"scanIntervalMinutes"` // default 60
	AutoRefreshWiFiOnly   bool              `json:"autoRefreshWifiOnly"`
	FeedUpdateThreads     int               `json:"feedUpdateThreads"`     // default 4
	MaxEntriesPerFeed     int               `json:"maxEntriesPerFeed"`     // default 20
	InactiveFeedDays      int               `json:"inactiveFeedDays"`      // default 180
	DateFormat            string            `json:"dateFormat"`            // full, iso, us, eu
	ArticleTitleFontSize  int               `json:"articleTitleFontSize"`  // percent, default 100
	ArticleBodyFontSize   int               `json:"articleBodyFontSize"`   // percent, default 110
	ArticleBodyLineHeight float64           `json:"articleBodyLineHeight"` // default 1.45
	ArticleFontFamily     string            `json:"articleFontFamily"`
	ArticleWidths         map[string]string `json:"articleWidths"`     // "1".."6"
	ArticleCardHeight     int               `json:"articleCardHeight"` // px, default 450
	MarkReadMode          string            `json:"markReadMode"`      // auto_view, auto_title, manual
	ConfirmMarkRead       string            `json:"confirmMarkRead"`   // all_items, always, never
	FaviconProvider       string            `json:"faviconProvider"`   // direct, duckduckgo, google, none
	TagShortcuts          [5]string         `json:"tagShortcuts"`      // Alt+1..Alt+5
	RemoveTags            map[string]bool   `json:"removeTags"`        // script, object, applet, iframe, embed
	HideReadArticles      bool              `json:"hideReadArticles"`
	DisableAutoScan       bool              `json:"disableAutoScan"`
	DoNotOpenFirstArticle bool              `json:"doNotOpenFirstArticle"`
	RefreshListOnOpen     bool              `json:"refreshListOnOpen"`
	OpenAllItemsAtStart   bool              `json:"openAllItemsAtStart"`
	SoundEnabled          bool              `json:"soundEnabled"`
	NotificationsEnabled  bool              `json:"notificationsEnabled"`
	UseFaviconsNavigator  bool              `json:"useFaviconsNavigator"`
	UseFavicons3Panel     bool              `json:"useFavicons3Panel"`
	UseFaviconsFromLine   bool              `json:"useFaviconsFromLine"`
	MathEnabled           bool              `json:"mathEnabled"`
	JustifyText           bool              `json:"justifyText"`
	SkipExistingOPML      bool              `json:"skipExistingOpml"`
	TruncateLongTitles    bool              `json:"truncateLongTitles"`
	CacheImagesOffline    bool              `json:"cacheImagesOffline"`
	MediaCacheMaxMB       int               `json:"mediaCacheMaxMb"`
	DefaultViewMode       int               `json:"defaultViewMode"`   // 1..6
	DefaultSort           string            `json:"defaultSort"`       // newest, oldest
	DefaultMaxAgeDays     int               `json:"defaultMaxAgeDays"` // 0 = unlimited
}

// DefaultSettings returns sensible initial defaults matching the reader design.
func DefaultSettings() Settings {
	return Settings{
		Theme:                 "light",
		Locale:                "en_US",
		FeedTimeoutSeconds:    25,
		ScanIntervalMinutes:   60,
		FeedUpdateThreads:     4,
		MaxEntriesPerFeed:     20,
		InactiveFeedDays:      180,
		DateFormat:            "full",
		ArticleTitleFontSize:  100,
		ArticleBodyFontSize:   110,
		ArticleBodyLineHeight: 1.45,
		ArticleFontFamily:     `-apple-system, BlinkMacSystemFont, "Segoe UI", "Roboto", "Oxygen", "Ubuntu", "Cantarell", "Helvetica Neue", sans-serif`,
		ArticleWidths: map[string]string{
			"1": "950px",
			"2": "900px",
			"3": "default",
			"4": "900px",
			"5": "900px",
			"6": "default",
		},
		ArticleCardHeight:     450,
		MarkReadMode:          "auto_view",
		ConfirmMarkRead:       "all_items",
		FaviconProvider:       "direct",
		TagShortcuts:          [5]string{"", "", "", "", ""},
		RemoveTags:            map[string]bool{"script": true, "object": true, "applet": true, "iframe": false, "embed": false},
		HideReadArticles:      true,
		DisableAutoScan:       false,
		DoNotOpenFirstArticle: false,
		RefreshListOnOpen:     false,
		OpenAllItemsAtStart:   false,
		SoundEnabled:          true,
		NotificationsEnabled:  true,
		UseFaviconsNavigator:  true,
		UseFavicons3Panel:     true,
		UseFaviconsFromLine:   false,
		MathEnabled:           false,
		JustifyText:           false,
		SkipExistingOPML:      true,
		TruncateLongTitles:    true,
		CacheImagesOffline:    true,
		MediaCacheMaxMB:       500,
		DefaultViewMode:       3,
		DefaultSort:           "newest",
		DefaultMaxAgeDays:     0,
	}
}

// Normalize clamps settings values into safe bounds and fills missing map keys.
func (s *Settings) Normalize() {
	def := DefaultSettings()
	if s.Theme != "light" && s.Theme != "dark" {
		s.Theme = def.Theme
	}
	if s.Locale == "" {
		s.Locale = def.Locale
	}
	if s.FeedTimeoutSeconds < 5 || s.FeedTimeoutSeconds > 120 {
		s.FeedTimeoutSeconds = def.FeedTimeoutSeconds
	}
	if s.ScanIntervalMinutes < 5 || s.ScanIntervalMinutes > 1440 {
		s.ScanIntervalMinutes = def.ScanIntervalMinutes
	}
	if s.FeedUpdateThreads < 1 || s.FeedUpdateThreads > 16 {
		s.FeedUpdateThreads = def.FeedUpdateThreads
	}
	if s.MaxEntriesPerFeed < 5 || s.MaxEntriesPerFeed > 2000 {
		s.MaxEntriesPerFeed = def.MaxEntriesPerFeed
	}
	if s.InactiveFeedDays < 7 || s.InactiveFeedDays > 3650 {
		s.InactiveFeedDays = def.InactiveFeedDays
	}
	if s.DateFormat == "" {
		s.DateFormat = def.DateFormat
	}
	if s.ArticleTitleFontSize < 70 || s.ArticleTitleFontSize > 220 {
		s.ArticleTitleFontSize = def.ArticleTitleFontSize
	}
	if s.ArticleBodyFontSize < 70 || s.ArticleBodyFontSize > 220 {
		s.ArticleBodyFontSize = def.ArticleBodyFontSize
	}
	if s.ArticleBodyLineHeight < 1.1 || s.ArticleBodyLineHeight > 2.5 {
		s.ArticleBodyLineHeight = def.ArticleBodyLineHeight
	}
	if !validFontFamilyRe.MatchString(s.ArticleFontFamily) {
		s.ArticleFontFamily = def.ArticleFontFamily
	}
	cleanWidths := make(map[string]string, 6)
	for k, defVal := range def.ArticleWidths {
		if s.ArticleWidths != nil && validWidthRe.MatchString(s.ArticleWidths[k]) {
			cleanWidths[k] = s.ArticleWidths[k]
		} else {
			cleanWidths[k] = defVal
		}
	}
	s.ArticleWidths = cleanWidths
	if s.ArticleCardHeight < 220 || s.ArticleCardHeight > 900 {
		s.ArticleCardHeight = def.ArticleCardHeight
	}
	if s.MarkReadMode != "auto_view" && s.MarkReadMode != "auto_title" && s.MarkReadMode != "manual" {
		s.MarkReadMode = def.MarkReadMode
	}
	if s.ConfirmMarkRead != "all_items" && s.ConfirmMarkRead != "always" && s.ConfirmMarkRead != "never" {
		s.ConfirmMarkRead = def.ConfirmMarkRead
	}
	if s.FaviconProvider != "direct" && s.FaviconProvider != "duckduckgo" && s.FaviconProvider != "google" && s.FaviconProvider != "none" {
		s.FaviconProvider = def.FaviconProvider
	}
	if s.RemoveTags == nil {
		s.RemoveTags = def.RemoveTags
	}
	// Security invariant: script, object, applet are always stripped.
	s.RemoveTags["script"] = true
	s.RemoveTags["object"] = true
	s.RemoveTags["applet"] = true
	if s.MediaCacheMaxMB < 25 || s.MediaCacheMaxMB > 16384 {
		s.MediaCacheMaxMB = def.MediaCacheMaxMB
	}
	if s.DefaultViewMode < 1 || s.DefaultViewMode > 6 {
		s.DefaultViewMode = def.DefaultViewMode
	}
	if s.DefaultSort != "newest" && s.DefaultSort != "oldest" {
		s.DefaultSort = def.DefaultSort
	}
	if s.DefaultMaxAgeDays < 0 {
		s.DefaultMaxAgeDays = 0
	}
}

// ArticleQuery specifies article filtering and sorting criteria.
type ArticleQuery struct {
	Scope       string `json:"scope"` // all, starred, feed, folder, tag
	TargetID    int64  `json:"targetId"`
	TagName     string `json:"tagName"`
	Sort        string `json:"sort"`       // newest, oldest
	MaxAgeDays  int    `json:"maxAgeDays"` // 0 = unlimited
	StarredOnly bool   `json:"starredOnly"`
	UnreadOnly  bool   `json:"unreadOnly"`
	ReadOnly    bool   `json:"readOnly"`
	Search      string `json:"search"`
	Limit       int    `json:"limit"`
	Offset      int    `json:"offset"`
}

// SyncNotification represents an alert triggered by a rule during sync.
type SyncNotification struct {
	ArticleID int64  `json:"articleId"`
	FeedTitle string `json:"feedTitle"`
	Title     string `json:"title"`
	RuleName  string `json:"ruleName"`
	PlaySound bool   `json:"playSound"`
}

// SyncFeedResult captures per-feed refresh outcome.
type SyncFeedResult struct {
	FeedID        int64  `json:"feedId"`
	FeedTitle     string `json:"feedTitle"`
	NewArticles   int    `json:"newArticles"`
	NotModified   bool   `json:"notModified"`
	Error         string `json:"error,omitempty"`
	DurationMilli int64  `json:"durationMs"`
}

// SyncSummary summarizes a completed or cancelled refresh operation.
type SyncSummary struct {
	OperationID   string             `json:"operationId"`
	StartedAt     int64              `json:"startedAt"`
	CompletedAt   int64              `json:"completedAt"`
	Cancelled     bool               `json:"cancelled"`
	TotalFeeds    int                `json:"totalFeeds"`
	Succeeded     int                `json:"succeeded"`
	Failed        int                `json:"failed"`
	NewArticles   int                `json:"newArticles"`
	PlaySound     bool               `json:"playSound"`
	Notifications []SyncNotification `json:"notifications"`
	Results       []SyncFeedResult   `json:"results"`
}

// FeedStat summarizes activity for one feed.
type FeedStat struct {
	FeedID        int64  `json:"feedId"`
	Title         string `json:"title"`
	FaviconFile   string `json:"faviconFile"`
	TotalArticles int    `json:"totalArticles"`
	UnreadCount   int    `json:"unreadCount"`
	StarredCount  int    `json:"starredCount"`
	LastItemAt    int64  `json:"lastItemAt"`
	LastError     string `json:"lastError"`
	IsInactive    bool   `json:"isInactive"`
}

// DailyBucket holds daily article volume counts.
type DailyBucket struct {
	Day   string `json:"day"` // YYYY-MM-DD
	Count int    `json:"count"`
}

// DashboardStats drives the Statistics view.
type DashboardStats struct {
	TotalFeeds      int           `json:"totalFeeds"`
	TotalFolders    int           `json:"totalFolders"`
	TotalArticles   int           `json:"totalArticles"`
	UnreadArticles  int           `json:"unreadArticles"`
	StarredArticles int           `json:"starredArticles"`
	TotalTags       int           `json:"totalTags"`
	TotalRules      int           `json:"totalRules"`
	InactiveFeeds   int           `json:"inactiveFeeds"`
	DatabaseBytes   int64         `json:"databaseBytes"`
	MediaCacheBytes int64         `json:"mediaCacheBytes"`
	MediaFileCount  int           `json:"mediaFileCount"`
	DailyVolume     []DailyBucket `json:"dailyVolume"`
	TopFeeds        []FeedStat    `json:"topFeeds"`
	InactiveList    []FeedStat    `json:"inactiveList"`
	ErrorFeeds      []FeedStat    `json:"errorFeeds"`
}

// ImportSummary reports results of OPML, Rules JSON, or Bookmarks import.
type ImportSummary struct {
	FoldersAdded int      `json:"foldersAdded"`
	FeedsAdded   int      `json:"feedsAdded"`
	FeedsSkipped int      `json:"feedsSkipped"`
	RulesAdded   int      `json:"rulesAdded"`
	Warnings     []string `json:"warnings,omitempty"`
}

// NowUnix returns current UTC Unix seconds.
func NowUnix() int64 {
	return time.Now().UTC().Unix()
}
