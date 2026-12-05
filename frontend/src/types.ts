export interface Folder {
  id: number;
  name: string;
  parentId: number;
  sortOrder: number;
  expanded: boolean;
  createdAt: number;
}

export interface Feed {
  id: number;
  folderId: number;
  title: string;
  feedUrl: string;
  siteUrl: string;
  description: string;
  faviconFile: string;
  etag: string;
  lastModified: string;
  scanIntervalMins: number;
  maxItems: number;
  lastFetchedAt: number;
  lastItemAt: number;
  lastError: string;
  errorCount: number;
  unreadCount: number;
  totalCount: number;
  sortOrder: number;
  createdAt: number;
}

export interface Article {
  readHideAfter?: number;
  id: number;
  feedId: number;
  feedTitle: string;
  feedFaviconFile: string;
  guid: string;
  title: string;
  url: string;
  author: string;
  summary: string;
  contentHtml: string;
  thumbnailFile: string;
  publishedAt: number;
  fetchedAt: number;
  isRead: boolean;
  isStarred: boolean;
  isDeleted: boolean;
  tags: string[];
}

export interface Tag {
  id: number;
  name: string;
  color: string;
  count: number;
}

export interface RuleCondition {
  field: 'feed_id' | 'folder_id' | 'title' | 'content' | 'author' | 'url';
  operator: 'contains' | 'not_contains' | 'equals' | 'regex';
  value: string;
  caseSensitive: boolean;
}

export interface RuleAction {
  type: 'add_tag' | 'star' | 'mark_read' | 'delete' | 'notify' | 'sound';
  value: string;
}

export interface Rule {
  id: number;
  name: string;
  enabled: boolean;
  priority: number;
  matchMode: 'all' | 'any';
  conditions: RuleCondition[];
  actions: RuleAction[];
  createdAt: number;
}

export interface Settings {
  theme: 'light' | 'dark';
  locale: string;
  feedTimeoutSeconds: number;
  scanIntervalMinutes: number;
  autoRefreshWifiOnly: boolean;
  feedUpdateThreads: number;
  maxEntriesPerFeed: number;
  inactiveFeedDays: number;
  dateFormat: 'full' | 'iso' | 'us' | 'eu';
  articleTitleFontSize: number;
  articleBodyFontSize: number;
  articleBodyLineHeight: number;
  articleFontFamily: string;
  articleWidths: Record<string, string>;
  articleCardHeight: number;
  markReadMode: 'auto_view' | 'auto_title' | 'manual';
  confirmMarkRead: 'all_items' | 'always' | 'never';
  faviconProvider: 'direct' | 'duckduckgo' | 'google' | 'none';
  tagShortcuts: [string, string, string, string, string];
  removeTags: Record<string, boolean>;
  hideReadArticles: boolean;
  disableAutoScan: boolean;
  doNotOpenFirstArticle: boolean;
  refreshListOnOpen: boolean;
  openAllItemsAtStart: boolean;
  soundEnabled: boolean;
  notificationsEnabled: boolean;
  useFaviconsNavigator: boolean;
  useFavicons3Panel: boolean;
  useFaviconsFromLine: boolean;
  mathEnabled: boolean;
  justifyText: boolean;
  skipExistingOpml: boolean;
  truncateLongTitles: boolean;
  cacheImagesOffline: boolean;
  mediaCacheMaxMb: number;
  defaultViewMode: number;
  defaultSort: 'newest' | 'oldest';
  defaultMaxAgeDays: number;
}

export interface ArticleQuery {
  scope: 'all' | 'starred' | 'feed' | 'folder' | 'tag';
  targetId: number;
  tagName: string;
  sort: 'newest' | 'oldest';
  maxAgeDays: number;
  starredOnly: boolean;
  unreadOnly: boolean;
  readOnly: boolean;
  search: string;
  limit: number;
  offset: number;
}

export interface AppInfo {
  name: string;
  version: string;
  dataDir: string;
  platform: string;
  arch: string;
  portableMode: boolean;
}

export interface WorkspaceSnapshot {
 cloudSync?: CloudSyncInfo;
  info: AppInfo;
  folders: Folder[];
  feeds: Feed[];
  tags: Tag[];
  rules: Rule[];
  settings: Settings;
  customLocale: Record<string, string> | null;
  languages: {code: string; name: string; direction: string}[];
  allUnread: number;
  starredCount: number;
}

export interface SyncProgress {
  operationId: string;
  completed: number;
  total: number;
  currentFeed: string;
}

export interface SyncNotification {
  articleId: number;
  feedTitle: string;
  title: string;
  ruleName: string;
  playSound: boolean;
}

export interface SyncSummary {
  operationId: string;
  startedAt: number;
  completedAt: number;
  cancelled: boolean;
  totalFeeds: number;
  succeeded: number;
  failed: number;
  newArticles: number;
  playSound: boolean;
  notifications: SyncNotification[];
}

export interface FeedStat {
  feedId: number;
  title: string;
  faviconFile: string;
  totalArticles: number;
  unreadCount: number;
  starredCount: number;
  lastItemAt: number;
  lastError: string;
  isInactive: boolean;
}

export interface DashboardStats {
  totalFeeds: number;
  totalFolders: number;
  totalArticles: number;
  unreadArticles: number;
  starredArticles: number;
  totalTags: number;
  totalRules: number;
  inactiveFeeds: number;
  databaseBytes: number;
  mediaCacheBytes: number;
  mediaFileCount: number;
  dailyVolume: { day: string; count: number }[];
  topFeeds: FeedStat[];
  inactiveList: FeedStat[];
  errorFeeds: FeedStat[];
}

export interface ImportSummary {
  foldersAdded: number;
  feedsAdded: number;
  feedsSkipped: number;
  rulesAdded: number;
  warnings?: string[];
}

export interface DialogResult {
  cancelled: boolean;
  fileName?: string;
  message?: string;
}

export interface PruneResult {
  removedFiles: number;
  reclaimedBytes: number;
}

export interface CloudSyncInfo { enabled: boolean; fileName: string; status: string; lastArticleId: number; lastTitle: string; lastPosition: number; }
