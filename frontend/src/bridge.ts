import type {
  AppInfo,
 CloudSyncInfo,
  Article,
  ArticleQuery,
  DashboardStats,
  DialogResult,
  Feed,
  Folder,
  ImportSummary,
  PruneResult,
  Rule,
  Settings,
  SyncProgress,
  SyncSummary,
  WorkspaceSnapshot,
} from './types';

interface WailsServiceProxy {
 MoveFeedsToFolder(ids:number[],folderId:number,newName:string):Promise<Folder>;
 SpeakArticle(id:number,rate:number):Promise<void>;
 PauseSpeech(paused:boolean):Promise<void>;
 StopSpeech():Promise<void>;
 GetSpeechState():Promise<{articleId:number;active:boolean;paused:boolean;error:string}>;
 GetCloudSyncInfo(): Promise<CloudSyncInfo>;
 ChooseCloudSyncFile(create: boolean): Promise<CloudSyncInfo>;
 CloudSyncNow(): Promise<CloudSyncInfo>;
 DisconnectCloudSync(): Promise<void>;
 SaveReadingPosition(id:number,position:number):Promise<void>;
 GetReadingPosition(id:number):Promise<number>;
 ContinueCloudReading():Promise<Article>;
 LoadSyncedArticle(id:number):Promise<Article>;
  GetAppInfo(): Promise<AppInfo>;
  GetWorkspace(): Promise<WorkspaceSnapshot>;
  GetSettings(): Promise<Settings>;
  SaveSettings(cfg: Settings): Promise<Settings>;
  CreateFolder(name: string, parentId: number): Promise<Folder>;
  RenameFolder(id: number, name: string): Promise<void>;
  SetFolderExpanded(id: number, expanded: boolean): Promise<void>;
  DeleteFolder(id: number, deleteFeeds: boolean): Promise<void>;
  AddFeed(rawUrl: string, customTitle: string, folderId: number): Promise<Feed>;
  UpdateFeed(fd: Feed): Promise<void>;
  DeleteFeed(id: number): Promise<void>;
  QueryArticles(q: ArticleQuery): Promise<Article[]>;
  GetArticle(id: number): Promise<Article>;
  OpenReadArticle(id: number): Promise<number>;
  LeaveReadArticle(id: number): Promise<number>;
  SetArticleRead(id: number, isRead: boolean): Promise<void>;
  SetArticleStarred(id: number, starred: boolean): Promise<void>;
  DeleteArticle(id: number): Promise<void>;
  SetReadByScope(scope: string, targetId: number, tagName: string, read: boolean): Promise<number>;
  MarkReadByScope(scope: string, targetId: number, tagName: string): Promise<number>;
  ToggleArticleTag(articleId: number, tagName: string): Promise<boolean>;
  DeleteTag(tagId: number): Promise<void>;
  SaveRule(r: Rule): Promise<Rule>;
  DeleteRule(id: number): Promise<void>;
  RunRulesNow(): Promise<number>;
  SyncAllFeeds(): Promise<SyncSummary>;
  SyncFeed(feedId: number): Promise<SyncSummary>;
  SyncFolder(folderId: number): Promise<SyncSummary>;
  CancelSync(): Promise<void>;
  GetDashboardStats(): Promise<DashboardStats>;
  PruneMediaCache(clearUnpinned: boolean): Promise<PruneResult>;
  OpenExternalURL(rawUrl: string): Promise<void>;
  ImportOPMLDialog(): Promise<ImportSummary>;
  ExportOPMLDialog(): Promise<DialogResult>;
  ImportRulesDialog(): Promise<ImportSummary>;
  ExportRulesDialog(): Promise<DialogResult>;
  ImportFirefoxBookmarksDialog(): Promise<ImportSummary>;
  ImportLocaleDialog(): Promise<DialogResult>;
  ExportLocaleTemplateDialog(): Promise<DialogResult>;
  DeleteAllFeedsAndFolders(): Promise<DialogResult>;
  DeleteAllRules(): Promise<DialogResult>;
  CreateBackupNow(): Promise<DialogResult>;
  EraseAllLocalData(): Promise<DialogResult>;
}

declare global {
  interface Window {
    go?: {
      app?: {
        Service?: WailsServiceProxy;
      };
    };
    runtime?: {
      EventsOn(eventName: string, callback: (...data: unknown[]) => void): () => void;
    };
  }
}

function svc(): WailsServiceProxy {
  const s = window.go?.app?.Service;
  if (!s) {
    throw new Error('RSSsplat desktop backend is not attached.');
  }
  return s;
}

export const api: WailsServiceProxy = {
 MoveFeedsToFolder:(ids,folderId,newName)=>svc().MoveFeedsToFolder(ids,folderId,newName),
 SpeakArticle:(id,rate)=>svc().SpeakArticle(id,rate),
 PauseSpeech:(paused)=>svc().PauseSpeech(paused),
 StopSpeech:()=>svc().StopSpeech(),
 GetSpeechState:()=>svc().GetSpeechState(),
 GetCloudSyncInfo:()=>svc().GetCloudSyncInfo(),
 ChooseCloudSyncFile:(create)=>svc().ChooseCloudSyncFile(create),
 CloudSyncNow:()=>svc().CloudSyncNow(),
 DisconnectCloudSync:()=>svc().DisconnectCloudSync(),
 SaveReadingPosition:(id,position)=>svc().SaveReadingPosition(id,position),
 GetReadingPosition:(id)=>svc().GetReadingPosition(id),
 ContinueCloudReading:()=>svc().ContinueCloudReading(),
 LoadSyncedArticle:(id)=>svc().LoadSyncedArticle(id),
  GetAppInfo: () => svc().GetAppInfo(),
  GetWorkspace: () => svc().GetWorkspace(),
  GetSettings: () => svc().GetSettings(),
  SaveSettings: (cfg) => svc().SaveSettings(cfg),
  CreateFolder: (name, parentId) => svc().CreateFolder(name, parentId),
  RenameFolder: (id, name) => svc().RenameFolder(id, name),
  SetFolderExpanded: (id, expanded) => svc().SetFolderExpanded(id, expanded),
  DeleteFolder: (id, deleteFeeds) => svc().DeleteFolder(id, deleteFeeds),
  AddFeed: (rawUrl, customTitle, folderId) => svc().AddFeed(rawUrl, customTitle, folderId),
  UpdateFeed: (fd) => svc().UpdateFeed(fd),
  DeleteFeed: (id) => svc().DeleteFeed(id),
  QueryArticles: (q) => svc().QueryArticles(q),
  GetArticle: (id) => svc().GetArticle(id),
  OpenReadArticle: (id) => svc().OpenReadArticle(id),
  LeaveReadArticle: (id) => svc().LeaveReadArticle(id),
  SetArticleRead: (id, isRead) => svc().SetArticleRead(id, isRead),
  SetArticleStarred: (id, starred) => svc().SetArticleStarred(id, starred),
  DeleteArticle: (id) => svc().DeleteArticle(id),
  SetReadByScope: (scope, targetId, tagName, read) => svc().SetReadByScope(scope, targetId, tagName, read),
  MarkReadByScope: (scope, targetId, tagName) => svc().MarkReadByScope(scope, targetId, tagName),
  ToggleArticleTag: (articleId, tagName) => svc().ToggleArticleTag(articleId, tagName),
  DeleteTag: (tagId) => svc().DeleteTag(tagId),
  SaveRule: (r) => svc().SaveRule(r),
  DeleteRule: (id) => svc().DeleteRule(id),
  RunRulesNow: () => svc().RunRulesNow(),
  SyncAllFeeds: () => svc().SyncAllFeeds(),
  SyncFeed: (feedId) => svc().SyncFeed(feedId),
  SyncFolder: (folderId) => svc().SyncFolder(folderId),
  CancelSync: () => svc().CancelSync(),
  GetDashboardStats: () => svc().GetDashboardStats(),
  PruneMediaCache: (clearUnpinned) => svc().PruneMediaCache(clearUnpinned),
  OpenExternalURL: (rawUrl) => svc().OpenExternalURL(rawUrl),
  ImportOPMLDialog: () => svc().ImportOPMLDialog(),
  ExportOPMLDialog: () => svc().ExportOPMLDialog(),
  ImportRulesDialog: () => svc().ImportRulesDialog(),
  ExportRulesDialog: () => svc().ExportRulesDialog(),
  ImportFirefoxBookmarksDialog: () => svc().ImportFirefoxBookmarksDialog(),
  ImportLocaleDialog: () => svc().ImportLocaleDialog(),
  ExportLocaleTemplateDialog: () => svc().ExportLocaleTemplateDialog(),
  DeleteAllFeedsAndFolders: () => svc().DeleteAllFeedsAndFolders(),
  DeleteAllRules: () => svc().DeleteAllRules(),
  CreateBackupNow: () => svc().CreateBackupNow(),
  EraseAllLocalData: () => svc().EraseAllLocalData(),
};

export function onSyncProgress(cb: (ev: SyncProgress) => void): () => void {
  if (window.runtime?.EventsOn) {
    return window.runtime.EventsOn('sync:progress', (data) => cb(data as SyncProgress));
  }
  return () => {};
}

export function onSyncDone(cb: (summary: SyncSummary) => void): () => void {
  if (window.runtime?.EventsOn) {
    return window.runtime.EventsOn('sync:done', (data) => cb(data as SyncSummary));
  }
  return () => {};
}
