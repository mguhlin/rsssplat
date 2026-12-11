import { th, setLanguage, t } from './i18n';
import 'katex/dist/katex.min.css';
import './styles/app.css';

import { api, onSyncDone, onSyncProgress } from './bridge';
import { escapeHtml, faviconMarkup, formatBytes, playRuleChime } from './format';
import { icons } from './icons';
import { mountAccessibleModal } from './modal';
import { mountPullRefresh } from './pull_refresh';
import { ReadAloud } from './read_aloud';
import type {
  Article,
  ArticleQuery,
  DashboardStats,
  Feed,
  Folder,
  Settings,
  SyncProgress,
  WorkspaceSnapshot,
} from './types';
import { openFirstRunSplash, renderArticlesWorkspace, renderWelcome } from './views/reader_views';
import { renderRulesView } from './views/rules';
import { renderSettingsView } from './views/settings';
import { renderStatsView, renderTagsView } from './views/tags_stats';

type PageKind = 'welcome' | 'articles' | 'rules' | 'tags' | 'stats' | 'settings';

class RSSsplatApp {
  private root: HTMLElement;
  private speech = new ReadAloud(message=>this.toast(message,true));
  private workspace!: WorkspaceSnapshot;
  private page: PageKind = 'welcome';
  private viewMode = 3;
  private sidebarCollapsed = false;
  private expandedFolderIds = new Set<number>();
  private organizingFeeds = false;
  private selectedFeedIds = new Set<number>();
  private lastPickedFeedId:number|null = null;
  private articles: Article[] = [];
  private selectedArticleId: number | null = null;
  private retainedArticle: Article | null = null;
  private activeReadArticleId: number | null = null;
  private readExpiryTimer: number | null = null;
  private articleFetchGeneration = 0;
  private selectionGeneration = 0;
  private renderedScope = "";
  private lastSidebarTop = 0;
  private expandedTitleIds = new Set<number>();
  private statsCache: DashboardStats | null = null;
  private syncing = false;
  private syncProgress: SyncProgress | null = null;
  private searchTimer: number | null = null;

  private cloudBusy = false;
  private cloudTimer: number | null = null;
  private readingPositions = new Map<number, number>();

  private scheduleCloud(): void {
    if (!this.workspace?.cloudSync?.enabled) return;
    if (this.cloudTimer !== null) window.clearTimeout(this.cloudTimer);
    this.cloudTimer = window.setTimeout(() => { this.cloudTimer = null; void this.syncCloud(false); }, 2000);
  }

  private async syncCloud(manual: boolean): Promise<void> {
    if (this.cloudBusy || !this.workspace?.cloudSync?.enabled) return;
    this.cloudBusy = true;
    try {
      await api.CloudSyncNow();
      await this.reloadWorkspace(true);
      if (manual) this.toast(t('Sync complete'));
    } catch (error) {
      if (manual) this.toast(String(error), true);
    } finally { this.cloudBusy = false; }
  }

  private async continueCloudReading(): Promise<void> {
    await this.runSafe('Continue reading', async () => {
      const article = await api.ContinueCloudReading();
      this.query.scope = 'feed'; this.query.targetId = article.feedId;
      this.query.search = ''; this.query.unreadOnly = false; this.query.readOnly = false; this.query.starredOnly = false;
      this.selectedArticleId = article.id; this.page = 'articles'; this.viewMode = 3;
      this.readingPositions.delete(article.id);
      await this.reloadWorkspace(true);
      if (!this.articles.some(a => a.id === article.id)) this.articles.unshift(article);
      this.render();
    });
  }

  private wireReadingPositions(container: HTMLElement): void {
    const bodies = [...container.querySelectorAll<HTMLElement>('[data-article-body]')];
    if (!bodies.length) return;
    let scroller: HTMLElement | null = bodies[0].parentElement;
    while (scroller && scroller !== container && !['auto', 'scroll'].includes(getComputedStyle(scroller).overflowY)) scroller = scroller.parentElement;
    if (!scroller) return;
    const pane = scroller;
    const active = bodies.find(b => Number(b.dataset.articleBody) === this.selectedArticleId) || bodies[0];
    const id = Number(active.dataset.articleBody);
    let touched = false;
    pane.addEventListener('pointerdown', () => { touched = true; }, { passive: true });
    pane.addEventListener('wheel', () => { touched = true; }, { passive: true });
    const restore = (position: number) => {
      if (!container.isConnected || touched) return;
      if (position === 0) { pane.scrollTop = active.closest<HTMLElement>('.stream-card,.title-line-item')?.offsetTop || 0; return; }
      const top = active.getBoundingClientRect().top - pane.getBoundingClientRect().top + pane.scrollTop;
      pane.scrollTop = top + position / 10000 * Math.max(0, active.scrollHeight - pane.clientHeight);
    };
    if (this.readingPositions.has(id)) requestAnimationFrame(() => restore(this.readingPositions.get(id)!));
    else void api.GetReadingPosition(id).then(position => { if (!touched) { this.readingPositions.set(id, position); restore(position); } }).catch(() => {});
    let timer: number | null = null;
    pane.addEventListener('scroll', () => {
      if (!touched) return;
      const bounds = pane.getBoundingClientRect();
      const current = bodies.find(b => b.getBoundingClientRect().bottom > bounds.top + 80 && b.getBoundingClientRect().top < bounds.bottom) || active;
      const currentId = Number(current.dataset.articleBody);
      const inside = Math.max(0, bounds.top - current.getBoundingClientRect().top);
      const fraction = Math.min(10000, Math.round(inside / Math.max(1, current.scrollHeight - pane.clientHeight) * 10000));
      this.readingPositions.set(currentId, fraction);
      if (timer !== null) window.clearTimeout(timer);
      timer = window.setTimeout(() => {
        if (!container.isConnected) return;
        void api.SaveReadingPosition(currentId, fraction).then(() => this.scheduleCloud()).catch(() => {});
      }, 700);
    }, { passive: true });
  }

  private query: ArticleQuery = {
    scope: 'all',
    targetId: 0,
    tagName: '',
    sort: 'newest',
    maxAgeDays: 0,
    starredOnly: false,
    unreadOnly: true,
    readOnly: false,
    search: '',
    limit: 500,
    offset: 0,
  };

  constructor(root: HTMLElement) {
    this.root = root;
  }

  async init(): Promise<void> {
    this.ensureToastContainer();
    window.addEventListener('focus',()=>void this.syncCloud(false));
    window.setInterval(()=>{if(document.visibilityState==='visible')void this.syncCloud(false);},120000);
    onSyncProgress((ev) => {
      this.syncing = true;
      this.syncProgress = ev;
      this.updateSyncBar();
    });
    onSyncDone(async (summary) => {
      this.syncing = false;
      this.syncProgress = null;
      this.updateSyncBar();
      if (summary.playSound && this.workspace?.settings?.soundEnabled) {
        playRuleChime();
      }
      for (const note of (summary.notifications || []).slice(0, 3)) {
        this.toast(`[${note.ruleName}] ${note.feedTitle}: ${note.title}`);
      }
      if (summary.cancelled) {
        this.toast('Feed sync cancelled.');
      } else if (summary.failed > 0) {
        this.toast(`Synced ${summary.succeeded}/${summary.totalFeeds} feeds (+${summary.newArticles} new, ${summary.failed} failed).`, true);
      } else if (summary.totalFeeds > 0) {
        this.toast(`Synced ${summary.succeeded} feed(s) — ${summary.newArticles} new article(s).`);
      }
      await this.reloadWorkspace(this.page === 'articles');
    });

    await this.reloadWorkspace(false);
    this.viewMode = this.workspace.settings.defaultViewMode || 3;
    this.query.unreadOnly = this.workspace.settings.hideReadArticles;
    this.query.sort = this.workspace.settings.defaultSort || 'newest';
    this.query.maxAgeDays = this.workspace.settings.defaultMaxAgeDays || 0;

    if (this.workspace.settings.openAllItemsAtStart && this.workspace.feeds.length > 0) {
      await this.openArticlesScope('all', 0, '');
    } else {
      this.page = 'welcome';
      this.render();
    }

    // Pop up the RSSsplat first-run splash page whenever no RSS subscriptions exist yet.
    if (this.workspace.feeds.length === 0) {
      this.showFirstRunSplash();
    }

    window.addEventListener('keydown', (e) => this.handleGlobalKey(e));
    window.addEventListener('click', () => this.closeContextMenu());
    void this.syncCloud(false);
  }

  private async reloadWorkspace(alsoReloadArticles: boolean): Promise<void> {
    this.workspace = await api.GetWorkspace();
    // Expansion belongs to this reader session; every launch starts collapsed.
    this.expandedFolderIds = new Set([...this.expandedFolderIds].filter(id => this.workspace.folders.some(f => f.id === id)));
    for (const folder of this.workspace.folders) folder.expanded = this.expandedFolderIds.has(folder.id);
    this.selectedFeedIds=new Set([...this.selectedFeedIds].filter(id=>this.workspace.feeds.some(f=>f.id===id)));
    setLanguage(this.workspace.settings.locale === 'custom' || this.workspace.languages.some(l => l.code === this.workspace.settings.locale) ? this.workspace.settings.locale : 'en_US', this.workspace.customLocale);
    this.applySettingsStyles(this.workspace.settings);
    if (alsoReloadArticles && this.page === 'articles') {
      await this.fetchArticles(false);
    }
    if (this.page === 'stats') {
      this.statsCache = await api.GetDashboardStats();
    }
    this.render();
  }

  private applySettingsStyles(cfg: Settings): void {
    document.documentElement.setAttribute('data-theme', cfg.theme || 'light');
    const st = document.documentElement.style;
    st.setProperty('--article-title-scale', `${cfg.articleTitleFontSize}%`);
    st.setProperty('--article-body-scale', `${cfg.articleBodyFontSize}%`);
    st.setProperty('--article-line-height', String(cfg.articleBodyLineHeight));
    st.setProperty('--article-font-family', cfg.articleFontFamily);
    st.setProperty('--article-card-height', `${cfg.articleCardHeight}px`);
  }

  private async openArticlesScope(
    scope: ArticleQuery['scope'],
    targetId: number,
    tagName: string,
  ): Promise<void> {
    this.speech.leave();
    this.selectionGeneration++;
    await this.leaveReadArticle();
    this.page = 'articles';
    this.retainedArticle = null;
    this.query = {
      ...this.query,
      scope,
      targetId,
      tagName,
      starredOnly: scope === 'starred' ? false : this.query.starredOnly,
    };
    this.selectedArticleId = null;
    this.expandedTitleIds.clear();
    await this.fetchArticles(true);
    this.render();
  }

  private async fetchArticles(autoSelectFirst: boolean): Promise<void> {
    this.retainedArticle = this.selectedArticleId === null ? null : (this.articles.find(a => a.id === this.selectedArticleId) || (this.retainedArticle?.id === this.selectedArticleId ? this.retainedArticle : null));
    const generation=++this.articleFetchGeneration;
    const articles=await api.QueryArticles({...this.query});
    if(generation!==this.articleFetchGeneration)return;
    this.articles=articles;
    if (this.articles.length === 0 && !this.retainedArticle) {
      this.selectedArticleId = null;
      return;
    }
    const stillPresent = this.selectedArticleId !== null && this.articles.some((a) => a.id === this.selectedArticleId);
    if (!stillPresent && autoSelectFirst && this.articles.length > 0) {
      const skipAuto = (this.viewMode === 3 || this.viewMode === 6) && this.workspace.settings.doNotOpenFirstArticle;
      if (!skipAuto && (this.viewMode === 3 || this.viewMode === 6)) {
        this.selectedArticleId = this.articles[0].id;
        // Subscription selection starts at the title; Continue reading restores progress.
        this.readingPositions.set(this.selectedArticleId,0);
        await this.maybeAutoMarkRead(this.articles[0]);
      }
    }
  }

  private rememberReadDeadline(id:number,until:number):void {
    const article=this.articles.find(a=>a.id===id) || (this.retainedArticle?.id===id?this.retainedArticle:null);
    if(article)article.readHideAfter=until;
  }

  private async leaveReadArticle():Promise<void> {
    const id=this.activeReadArticleId;this.activeReadArticleId=null;
    if(id===null)return;
    const until=await api.LeaveReadArticle(id);
    this.rememberReadDeadline(id,until);this.scheduleReadExpiry();
  }

  private scheduleReadExpiry():void {
    if(this.readExpiryTimer!==null)window.clearTimeout(this.readExpiryTimer);
    this.readExpiryTimer=null;
    if(this.page!=='articles'||!this.query.unreadOnly)return;
    const deadlines=this.articles.filter(a=>a.isRead&&a.readHideAfter&&a.id!==this.activeReadArticleId).map(a=>a.readHideAfter!);
    if(!deadlines.length)return;
    this.readExpiryTimer=window.setTimeout(()=>{
      this.readExpiryTimer=null;
      void this.fetchArticles(false).then(()=>this.render()).catch(error=>this.toast(String(error),true));
    },Math.max(1,Math.min(...deadlines)-Date.now()));
  }

  private async maybeAutoMarkRead(article: Article): Promise<void> {
    if (!article.contentHtml && article.summary.startsWith('This entry is in your shared reading list.')) return;
    if (this.workspace.settings.markReadMode === 'manual') return;
    const previous=this.activeReadArticleId,wasRead=article.isRead;
    const until=await api.OpenReadArticle(article.id);
    if(previous!==null&&previous!==article.id)this.rememberReadDeadline(previous,until);
    this.activeReadArticleId=article.id;article.readHideAfter=until;article.isRead=true;
    if(!wasRead){
      const fd=this.workspace.feeds.find(f=>f.id===article.feedId);
      if(fd&&fd.unreadCount>0)fd.unreadCount--;
      if(this.workspace.allUnread>0)this.workspace.allUnread--;
    }
    this.scheduleCloud();
  }

  private render(): void {
    if(this.page!=='articles')this.speech.leave();
    if(this.page!=='articles')void this.leaveReadArticle().catch(error=>this.toast(String(error),true));
    const oldSidebar=this.root.querySelector<HTMLElement>('.sidebar');
    const sidebarTop=oldSidebar&&oldSidebar.clientHeight>0?oldSidebar.scrollTop:this.lastSidebarTop;this.lastSidebarTop=sidebarTop;
    const scope=JSON.stringify([this.query.scope,this.query.targetId,this.query.tagName,this.query.search,this.query.sort,this.query.starredOnly,this.query.unreadOnly,this.query.readOnly,this.viewMode]);
    const listTop=scope===this.renderedScope?(this.root.querySelector<HTMLElement>('.article-list-pane')?.scrollTop??0):0;
    const active=document.activeElement instanceof HTMLElement&&this.root.contains(document.activeElement)?document.activeElement:null;
    let focusSelector=active?.id?'#'+CSS.escape(active.id):'';
    if(active&&!focusSelector)for(const name of ['data-select-feed','data-nav-feed','data-nav-folder','data-nav-smart','data-article-id','data-read','data-star']){const value=active.getAttribute(name);if(value!==null){focusSelector=`[${name}="${CSS.escape(value)}"]`;break;}}
    this.renderedScope=scope;
    const cfg = this.workspace.settings;
    const viewButtons = [
      { id: 1, icon: icons.view1, title: t("View 1: Full Articles Stream") },
      { id: 2, icon: icons.view2, title: t("View 2: Titles List") },
      { id: 3, icon: icons.view3, title: t("View 3: 3-Panel Vertical Split") },
      { id: 4, icon: icons.view4, title: t("View 4: Card Grid") },
      { id: 5, icon: icons.view5, title: t("View 5: Magazine") },
      { id: 6, icon: icons.view6, title: t("View 6: Horizontal Split") },
    ];

    this.root.innerHTML = `
      <header class="toolbar" role="toolbar" aria-label="${th("Main toolbar")}">
        <div class="toolbar-left">
          <button type="button" class="icon-btn" id="tb-toggle-sidebar" title="${th("Toggle sidebar")}" aria-label="${th("Toggle feed sidebar")}">${icons.menu}</button>
          <button type="button" class="brand-btn" id="tb-brand-home" title="${th("RSSsplat Home / Welcome")}" aria-label="${th("RSSsplat Home")}">
            ${icons.headerLogo}
            <span class="brand-wordmark">RSS<span class="brand-wordmark-accent">splat</span></span>
          </button>
          <span class="toolbar-sep"></span>
          <button type="button" class="icon-btn ${this.syncing ? 'spinning' : ''}" id="tb-refresh" title="${this.syncing ? 'Syncing… click to cancel' : 'Refresh feeds (r)'}" aria-label="${this.syncing ? 'Cancel feed sync' : 'Refresh feeds'}">${icons.refresh}</button>
          <button type="button" class="icon-btn" id="tb-add-feed" title="${th("Add a new Feed")}" aria-label="${th("Add a new Feed")}">${icons.addFeed}</button>
          <button type="button" class="icon-btn" id="tb-add-folder" title="${th("Add a new Folder")}" aria-label="${th("Add a new Folder")}">${icons.addFolder}</button>
          <button type="button" class="icon-btn" id="tb-mark-read" title="${th("Mark current view as read")}" aria-label="${th("Mark current view as read")}">${icons.markRead}</button>
        </div>

        <div class="toolbar-center">
          <input type="search" id="tb-search" class="search-input" placeholder="${th("Search offline articles… (/)")}" value="${escapeHtml(this.query.search)}" aria-label="${th("Search articles")}" />
        </div>

        <div class="toolbar-right">
          <select id="tb-read-filter" class="toolbar-select" aria-label="${th("Reading status")}">
            <option value="unread" ${this.query.unreadOnly ? 'selected' : ''}>${th("Unread")}</option>
            <option value="read" ${this.query.readOnly ? 'selected' : ''}>${th("Read")}</option>
            <option value="all" ${!this.query.unreadOnly && !this.query.readOnly ? 'selected' : ''}>${th("All articles")}</option>
          </select>
          <select id="tb-sort" class="toolbar-select" aria-label="${th("Sort articles")}">
            <option value="newest" ${this.query.sort === 'newest' ? 'selected' : ''}>${th("Sort by newest")}</option>
            <option value="oldest" ${this.query.sort === 'oldest' ? 'selected' : ''}>${th("Sort by oldest")}</option>
          </select>
          <select id="tb-age" class="toolbar-select" aria-label="${th("Article max age")}">
            <option value="0" ${this.query.maxAgeDays === 0 ? 'selected' : ''}>${th("Article max age unlimited")}</option>
            <option value="1" ${this.query.maxAgeDays === 1 ? 'selected' : ''}>${th("Max age: 1 day")}</option>
            <option value="3" ${this.query.maxAgeDays === 3 ? 'selected' : ''}>${th("Max age: 3 days")}</option>
            <option value="7" ${this.query.maxAgeDays === 7 ? 'selected' : ''}>${th("Max age: 7 days")}</option>
            <option value="30" ${this.query.maxAgeDays === 30 ? 'selected' : ''}>${th("Max age: 30 days")}</option>
            <option value="90" ${this.query.maxAgeDays === 90 ? 'selected' : ''}>${th("Max age: 90 days")}</option>
          </select>
          <button type="button" class="icon-btn ${this.query.starredOnly ? 'active' : ''}" id="tb-star-filter" title="${th("Filter starred articles only")}" aria-label="${th("Filter starred articles only")}" aria-pressed="${this.query.starredOnly}">
            ${this.query.starredOnly ? icons.starFilled : icons.starOutline}
          </button>
          <span class="toolbar-sep"></span>
          ${viewButtons
            .map(
              (v) =>
                `<button type="button" class="icon-btn ${this.viewMode === v.id ? 'active' : ''}" data-view-mode="${v.id}" title="${v.title}" aria-label="${v.title}" aria-pressed="${this.viewMode === v.id}">${v.icon}</button>`,
            )
            .join('')}
          <span class="toolbar-sep"></span>
          <button type="button" class="icon-btn" id="tb-help" title="${th("Help & Shortcuts")}" aria-label="${th("Help and Keyboard Shortcuts")}">${icons.help}</button>
          <button type="button" class="icon-btn ${this.page === 'settings' ? 'active' : ''}" id="tb-settings" title="${th("Settings")}" aria-label="${th("Settings")}" aria-pressed="${this.page === 'settings'}">${icons.settings}</button>
        </div>
      </header>

      ${this.speech.markup()}
      <div id="sync-bar" class="sync-bar ${this.syncing ? '' : 'hidden'}">
        <span id="sync-bar-text">${this.syncProgress ? `Syncing (${this.syncProgress.completed}/${this.syncProgress.total}): ${escapeHtml(this.syncProgress.currentFeed)}` : 'Syncing feeds…'}</span>
        <button type="button" class="btn" id="btn-cancel-sync" style="padding:2px 10px;">${th("Cancel")}</button>
      </div>

      <div class="workspace-body">
        <aside class="sidebar ${this.sidebarCollapsed ? 'collapsed' : ''}" aria-label="${th("Feed Navigator")}">
          ${this.renderSidebarHtml(cfg)}
        </aside>
        <main class="main-pane" id="main-pane"></main>
      </div>
    `;

    this.speech.mount(this.root);
    this.wireToolbar();
    this.wireSidebar();

    const mainPane = this.root.querySelector<HTMLElement>('#main-pane')!;
    this.renderMainPane(mainPane);
    const sidebar=this.root.querySelector<HTMLElement>('.sidebar');if(sidebar)sidebar.scrollTop=sidebarTop;
    const list=this.root.querySelector<HTMLElement>('.article-list-pane');if(list)list.scrollTop=listTop;
    if(focusSelector)this.root.querySelector<HTMLElement>(focusSelector)?.focus({preventScroll:true});
    this.scheduleReadExpiry();
  }

  private renderSidebarHtml(cfg: Settings): string {
    const isActiveScope = (sc: string, tid = 0) =>
      this.page === 'articles' && this.query.scope === sc && this.query.targetId === tid;

    const feedsByFolder = new Map<number, Feed[]>();
    for (const fd of this.workspace.feeds) {
      const list = feedsByFolder.get(fd.folderId) || [];
      list.push(fd);
      feedsByFolder.set(fd.folderId, list);
    }

    const renderFeedRow = (fd: Feed, nested: boolean) => {
      const active = isActiveScope('feed', fd.id) ? 'active' : '';
      const readCls = fd.unreadCount > 0 ? 'feed-unread' : 'feed-read';
      const iconHtml = cfg.useFaviconsNavigator
        ? faviconMarkup(fd.faviconFile, icons.feedDefault)
        : '';
      return `
        <div class="subscription-row ${this.selectedFeedIds.has(fd.id)&&this.organizingFeeds?'subscription-picked':''}">${this.organizingFeeds?`<input type="checkbox" class="feed-selection" data-select-feed="${fd.id}" aria-label="${escapeHtml(t('Select subscription')+': '+fd.title)}" ${this.selectedFeedIds.has(fd.id)?'checked':''}>`:''}<button type="button" class="nav-item ${nested ? 'nested' : ''} ${readCls} ${active}" data-nav-feed="${fd.id}" title="${escapeHtml(fd.lastError ? `${fd.title} — Error: ${fd.lastError}` : fd.title)}">
          ${iconHtml}
          <span class="nav-label">${escapeHtml(fd.title)}</span>
          ${fd.lastError ? `<span class="feed-err-dot" title="${escapeHtml(fd.lastError)}"></span>` : ''}
          ${fd.unreadCount > 0 ? `<span class="nav-count">${fd.unreadCount}</span>` : ''}
        </button><button type="button" class="subscription-actions" data-feed-actions="${fd.id}" aria-label="${escapeHtml(`${t('Subscription actions')}: ${fd.title}`)}" title="${escapeHtml(t('Subscription actions'))}">⋮</button></div>
      `;
    };

    const folderBlocks = this.workspace.folders
      .map((fl) => {
        const children = feedsByFolder.get(fl.id) || [];
        const folderUnread = children.reduce((sum, f) => sum + f.unreadCount, 0);
        const active = isActiveScope('folder', fl.id) ? 'active' : '';
        return `
          <div class="folder-block">
            <div class="subscription-row"><button type="button" class="folder-toggle" data-toggle-folder="${fl.id}" aria-expanded="${fl.expanded}" aria-controls="folder-feeds-${fl.id}" aria-label="${escapeHtml(`${t(fl.expanded ? 'Collapse folder' : 'Expand folder')}: ${fl.name}`)}">${fl.expanded ? '▾' : '▸'}</button><button type="button" class="nav-item folder-row ${active}" data-nav-folder="${fl.id}">
              ${icons.folderClosed}
              <span class="nav-label">${escapeHtml(fl.name)}</span>
              ${folderUnread > 0 ? `<span class="nav-count">${folderUnread}</span>` : ''}
            </button><button type="button" class="subscription-actions" data-folder-actions="${fl.id}" aria-label="${escapeHtml(t("Folder actions")+": "+fl.name)}" title="${th("Folder actions")}">⋮</button></div>
            <div id="folder-feeds-${fl.id}" ${fl.expanded ? '' : 'hidden'}>${fl.expanded ? children.map((f) => renderFeedRow(f, true)).join('') : ''}</div>
          </div>
        `;
      })
      .join('');

    const topFeeds = (feedsByFolder.get(0) || []).map((f) => renderFeedRow(f, false)).join('');

    return `
      <nav class="nav-section">
        <button type="button" class="nav-item ${isActiveScope('all') ? 'active' : ''}" data-nav-smart="all">
          ${icons.allItems}
          <span class="nav-label">${th("All Items")}</span>
          ${this.workspace.allUnread > 0 ? `<span class="nav-count">${this.workspace.allUnread}</span>` : ''}
        </button>
        <button type="button" class="nav-item ${isActiveScope('starred') ? 'active' : ''}" data-nav-smart="starred">
          ${icons.starOutline}
          <span class="nav-label">${th("Starred Items")}</span>
          ${this.workspace.starredCount > 0 ? `<span class="nav-count">${this.workspace.starredCount}</span>` : ''}
        </button>
        <button type="button" class="nav-item ${this.page === 'rules' ? 'active' : ''}" data-nav-smart="rules">
          ${icons.rules}
          <span class="nav-label">${th("Rules")}</span>
          ${this.workspace.rules.length > 0 ? `<span class="nav-count">${this.workspace.rules.length}</span>` : ''}
        </button>
        <button type="button" class="nav-item ${this.page === 'tags' ? 'active' : ''}" data-nav-smart="tags">
          ${icons.tags}
          <span class="nav-label">${th("Tags")}</span>
          ${this.workspace.tags.length > 0 ? `<span class="nav-count">${this.workspace.tags.length}</span>` : ''}
        </button>
        <button type="button" class="nav-item ${this.page === 'stats' ? 'active' : ''}" data-nav-smart="stats">
          ${icons.stats}
          <span class="nav-label">${th("Statistics")}</span>
        </button>
      </nav>

      <div class="nav-divider"></div>

      <div class="nav-section">
        <div class="subscription-organizer">
          ${this.organizingFeeds?`<span role="status">${this.selectedFeedIds.size} ${th('subscriptions selected')}</span>
          <div><button type="button" class="btn btn-primary" id="move-selected-feeds" ${this.selectedFeedIds.size?'':'disabled'}>${th('Move selected…')}</button><button type="button" class="btn" id="organize-done">${th('Done')}</button></div>
          <div><button type="button" class="btn" id="select-all-feeds">${th('Select all subscriptions')}</button><button type="button" class="btn" id="clear-feed-selection">${th('Clear')}</button></div>`:`<button type="button" class="btn" id="organize-feeds">${th('Organize feeds')}</button>`}
        </div>
        ${folderBlocks}
        ${topFeeds}
      </div>
    `;
  }

  private renderMainPane(container: HTMLElement): void {
    const readerCb = {
      onReadAloud: (id:number)=>this.speech.start(id),
      speechMarkup: ()=>this.speech.markup(),
      mountSpeech: (root:HTMLElement)=>this.speech.mount(root),
      onSelectArticle: async (id: number) => {
        this.speech.leave(id);
        const generation=++this.selectionGeneration;
        this.selectedArticleId = id;
        let art = this.articles.find((a) => a.id === id) || (this.retainedArticle?.id === id ? this.retainedArticle : undefined);
        if(art && !art.contentHtml && art.summary.startsWith('This entry is in your shared reading list.')) {try {const loaded=await api.LoadSyncedArticle(id);Object.assign(art,loaded);}catch(error){this.toast(String(error),true);}}
        if(generation!==this.selectionGeneration)return;
        if (art) {await this.maybeAutoMarkRead(art);if(generation!==this.selectionGeneration)return;const position=this.readingPositions.get(id)??await api.GetReadingPosition(id);this.readingPositions.set(id,position);await api.SaveReadingPosition(id,position);this.scheduleCloud();}
        if(generation!==this.selectionGeneration)return;
        this.render();
      },
      onCloseArticle: async () => {this.speech.leave();await this.leaveReadArticle();this.selectedArticleId=null;this.render();},
      onToggleStar: async (id: number, starred: boolean) => {
        await api.SetArticleStarred(id, starred);
        this.scheduleCloud();
        const art = this.articles.find((a) => a.id === id) || (this.retainedArticle?.id === id ? this.retainedArticle : undefined);
        if (art) art.isStarred = starred;
        this.workspace.starredCount = Math.max(0, this.workspace.starredCount + (starred ? 1 : -1));
        this.render();
      },
      onToggleRead: async (id: number, isRead: boolean) => {
        await api.SetArticleRead(id, isRead);
        const art = this.articles.find(a => a.id === id) || this.retainedArticle;
        if (art?.id === id) {art.isRead = isRead;art.readHideAfter=0;}
        this.scheduleCloud();
        await this.reloadWorkspace(true);
      },
      onDeleteArticle: async (id: number) => {
        this.speech.leave();
        await api.DeleteArticle(id);
        if (this.retainedArticle?.id === id) this.retainedArticle = null;
        this.articles = this.articles.filter((a) => a.id !== id);
        if (this.selectedArticleId === id) {
          this.selectedArticleId = this.articles[0]?.id ?? null;
        }
        await this.reloadWorkspace(false);
      },
      onOpenExternal: async (url: string) => {
        try {
          await api.OpenExternalURL(url);
        } catch (err) {
          this.toast(String(err), true);
        }
      },
      onAddTag: async (articleId: number, tag: string) => {
        await api.ToggleArticleTag(articleId, tag);
        await this.reloadWorkspace(true);
      },
      onRemoveTag: async (articleId: number, tag: string) => {
        await api.ToggleArticleTag(articleId, tag);
        await this.reloadWorkspace(true);
      },
      onNotify: (msg: string) => this.toast(msg),
      onWelcomeAction: async (action: 'add_folder' | 'add_feed' | 'import_opml' | 'settings' | 'help') => {
        if (action === 'add_folder') this.openAddFolderModal();
        if (action === 'add_feed') this.openAddFeedModal();
        if (action === 'import_opml') await this.handleImportOPML();
        if (action === 'settings') {
          this.page = 'settings';
          this.render();
        }
        if (action === 'help') this.openHelpModal();
      },
    };

    if (this.page === 'welcome') {
      renderWelcome(container, this.workspace.info, readerCb);
      return;
    }

    if (this.page === 'articles') {
      renderArticlesWorkspace(
        container,
        this.viewMode,
        this.articles.filter(a => (!this.query.unreadOnly || !a.isRead || (a.readHideAfter||0)>Date.now() || (a.id===this.activeReadArticleId&&!!a.readHideAfter)) && (!this.query.readOnly || a.isRead)),
        this.selectedArticleId,
        this.expandedTitleIds,
        this.workspace.settings,
        readerCb,
        this.articles.find(a => a.id === this.selectedArticleId) || this.retainedArticle,
      );
      mountPullRefresh(container, () => !this.syncing, () => this.triggerRefresh());
      this.wireReadingPositions(container);
      return;
    }

    if (this.page === 'settings') {
      renderSettingsView(container, this.workspace.settings, {
        onChooseCloudSync:(create)=>this.runSafe('Connect optional sync',async()=>{await api.ChooseCloudSyncFile(create);await this.reloadWorkspace(false);}),
        onCloudSync:()=>this.syncCloud(true),
        onDisconnectCloudSync:()=>this.runSafe('Disconnect sync',async()=>{await api.DisconnectCloudSync();await this.reloadWorkspace(false);this.toast(t('Sync disconnected. Local data is kept.'));}),
        onContinueReading:()=>this.continueCloudReading(),
        onSaveSettings: (next) =>
          this.runSafe('Save settings', async () => {
            const readingFilterChanged = next.hideReadArticles !== this.workspace.settings.hideReadArticles;
            await api.SaveSettings(next);
            if (readingFilterChanged) {
              this.query.unreadOnly = next.hideReadArticles; this.query.readOnly = false;
              await this.fetchArticles(false);
            }
            await this.reloadWorkspace(false);
            this.toast('Settings saved.');
          }),
        onImportOPML: () => this.handleImportOPML(),
        onExportOPML: () =>
          this.runSafe('Export OPML', async () => {
            const res = await api.ExportOPMLDialog();
            if (!res.cancelled) this.toast(res.message || `Exported ${res.fileName}`);
          }),
        onDeleteAllFeeds: () =>
          this.runSafe('Delete feeds', async () => {
            const ok = await this.confirmDialog(
              'Delete All Feeds & Folders',
              'This will remove all subscribed feeds, folders, and articles. An automatic database backup will be created in data/backups/ first.',
            );
            if (!ok) return;
            const res = await api.DeleteAllFeedsAndFolders();
            this.toast(res.message || 'All feeds deleted.');
            this.articles = [];
            this.selectedArticleId = null;
            await this.reloadWorkspace(false);
          }),
        onImportRules: () =>
          this.runSafe('Import rules', async () => {
            const sum = await api.ImportRulesDialog();
            if (sum.rulesAdded > 0) {
              this.toast(`Imported ${sum.rulesAdded} rule(s).`);
              await this.reloadWorkspace(false);
            }
          }),
        onExportRules: () =>
          this.runSafe('Export rules', async () => {
            const res = await api.ExportRulesDialog();
            if (!res.cancelled) this.toast(res.message || 'Rules exported.');
          }),
        onDeleteAllRules: () =>
          this.runSafe('Delete rules', async () => {
            const ok = await this.confirmDialog(
              'Delete All Rules',
              'Remove all automation rules? A backup snapshot will be saved in data/backups/ first.',
            );
            if (!ok) return;
            const res = await api.DeleteAllRules();
            this.toast(res.message || 'Rules deleted.');
            await this.reloadWorkspace(false);
          }),
        onImportFirefoxBookmarks: () =>
          this.runSafe('Import Firefox bookmarks', async () => {
            const sum = await api.ImportFirefoxBookmarksDialog();
            if (sum.feedsAdded > 0 || sum.feedsSkipped > 0) {
              this.toast(`Imported ${sum.feedsAdded} bookmark feed(s) (${sum.feedsSkipped} skipped).`);
              await this.reloadWorkspace(false);
            }
          }),
        onImportLocale: () =>
          this.runSafe('Import locale', async () => {
            const res = await api.ImportLocaleDialog();
            if (!res.cancelled) {
              this.toast(res.message || 'Locale imported.');
              await this.reloadWorkspace(false);
            }
          }),
        onExportLocaleTemplate: () =>
          this.runSafe('Export locale template', async () => {
            const res = await api.ExportLocaleTemplateDialog();
            if (!res.cancelled) this.toast(res.message || 'Locale template saved.');
          }),
        onCreateBackup: () =>
          this.runSafe('Create backup', async () => {
            const res = await api.CreateBackupNow();
            this.toast(res.message || `Backup saved: ${res.fileName}`);
          }),
        onPruneCache: (clearAll) =>
          this.runSafe('Prune cache', async () => {
            const res = await api.PruneMediaCache(clearAll);
            this.toast(`Pruned ${res.removedFiles} file(s), freed ${formatBytes(res.reclaimedBytes)}.`);
          }),
        onEraseAllLocalData: () =>
          this.runSafe('Erase local data', async () => {
            const ok = await this.confirmDialog(
              'Erase All Local Data',
              'This permanently clears all feeds, articles, rules, settings, cached images, backup snapshots, and local logs in the portable data folder. Continue?',
            );
            if (!ok) return;
            const res = await api.EraseAllLocalData();
            this.articles = [];
            this.selectedArticleId = null; this.retainedArticle = null;
            this.page = 'welcome';
            this.toast(res.message || 'All local data erased.');
            await this.reloadWorkspace(false);
            this.showFirstRunSplash();
          }),
      }, this.workspace.languages,this.workspace.cloudSync);
      return;
    }

    if (this.page === 'rules') {
      renderRulesView(container, this.workspace.rules, this.workspace.feeds, this.workspace.folders, {
        onSaveRule: (rule) =>
          this.runSafe('Save rule', async () => {
            await api.SaveRule(rule);
            this.toast(`Saved rule "${rule.name}".`);
            await this.reloadWorkspace(false);
          }),
        onDeleteRule: (id) =>
          this.runSafe('Delete rule', async () => {
            await api.DeleteRule(id);
            this.toast('Rule deleted.');
            await this.reloadWorkspace(false);
          }),
        onRunRulesNow: () =>
          this.runSafe('Run rules', async () => {
            const n = await api.RunRulesNow();
            this.toast(`Applied rules to ${n} matching article(s).`);
            await this.reloadWorkspace(false);
          }),
        onImportRules: () =>
          this.runSafe('Import rules', async () => {
            const sum = await api.ImportRulesDialog();
            if (sum.rulesAdded > 0) {
              this.toast(`Imported ${sum.rulesAdded} rule(s).`);
              await this.reloadWorkspace(false);
            }
          }),
        onExportRules: () =>
          this.runSafe('Export rules', async () => {
            const res = await api.ExportRulesDialog();
            if (!res.cancelled) this.toast(res.message || 'Rules exported.');
          }),
      });
      return;
    }

    const tagsStatsCb = {
      onSelectTag: async (tagName: string) => {
        await this.openArticlesScope('tag', 0, tagName);
      },
      onDeleteTag: (tagId: number) =>
        this.runSafe('Delete tag', async () => {
          await api.DeleteTag(tagId);
          this.toast('Tag deleted.');
          await this.reloadWorkspace(false);
        }),
      onSelectFeed: async (feedId: number) => {
        await this.openArticlesScope('feed', feedId, '');
      },
      onPruneCache: (clearUnpinned: boolean) =>
        this.runSafe('Prune cache', async () => {
          const res = await api.PruneMediaCache(clearUnpinned);
          this.toast(`Pruned ${res.removedFiles} cached file(s), freed ${formatBytes(res.reclaimedBytes)}.`);
          this.statsCache = await api.GetDashboardStats();
          this.render();
        }),
      onCreateBackup: () =>
        this.runSafe('Create backup', async () => {
          const res = await api.CreateBackupNow();
          this.toast(res.message || `Backup created: ${res.fileName}`);
        }),
    };

    if (this.page === 'tags') {
      renderTagsView(container, this.workspace.tags, this.workspace.settings, tagsStatsCb);
      return;
    }

    if (this.page === 'stats' && this.statsCache) {
      renderStatsView(container, this.statsCache, this.workspace.settings, tagsStatsCb);
    }
  }

  private showFirstRunSplash(): void {
    openFirstRunSplash(this.workspace.info, {
      onImportOPML: () => this.handleImportOPML(),
      onAddFeed: () => this.openAddFeedModal(),
      onAddFolder: () => this.openAddFolderModal(),
      onImportBookmarks: async () => {
        const sum = await api.ImportFirefoxBookmarksDialog();
        if (sum.feedsAdded > 0 || sum.feedsSkipped > 0) {
          this.toast(`Imported ${sum.feedsAdded} bookmark feed(s) (${sum.feedsSkipped} skipped).`);
          await this.reloadWorkspace(false);
        }
      },
      onOpenSettings: () => {
        this.page = 'settings';
        this.render();
      },
    });
  }

  private wireToolbar(): void {
    this.root.querySelector('#tb-toggle-sidebar')?.addEventListener('click', () => {
      this.sidebarCollapsed = !this.sidebarCollapsed;
      this.render();
    });

    this.root.querySelector('#tb-brand-home')?.addEventListener('click', () => {
      if (this.workspace.feeds.length === 0) {
        this.showFirstRunSplash();
      } else {
        this.page = 'welcome';
        this.render();
      }
    });

    this.root.querySelector('#tb-refresh')?.addEventListener('click', async () => {
      if (this.syncing) {
        await api.CancelSync();
        return;
      }
      await this.triggerRefresh();
    });

    this.root.querySelector('#btn-cancel-sync')?.addEventListener('click', () => void api.CancelSync());
    this.root.querySelector('#tb-add-feed')?.addEventListener('click', () => this.openAddFeedModal());
    this.root.querySelector('#tb-add-folder')?.addEventListener('click', () => this.openAddFolderModal());
    this.root.querySelector('#tb-mark-read')?.addEventListener('click', () => void this.handleMarkCurrentRead());
    this.root.querySelector('#tb-help')?.addEventListener('click', () => this.openHelpModal());
    this.root.querySelector('#tb-settings')?.addEventListener('click', () => {
      this.page = this.page === 'settings' ? 'articles' : 'settings';
      if (this.page === 'articles' && this.articles.length === 0 && this.workspace.feeds.length === 0) {
        this.page = 'welcome';
      }
      this.render();
    });

    const searchInput = this.root.querySelector<HTMLInputElement>('#tb-search');
    searchInput?.addEventListener('input', () => {
      if (this.searchTimer) window.clearTimeout(this.searchTimer);
      this.searchTimer = window.setTimeout(async () => {
        this.query.search = searchInput.value;
        if (this.page !== 'articles') {
          this.page = 'articles';
          this.query.scope = 'all';
        }
        await this.fetchArticles(true);
        this.render();
        const el = this.root.querySelector<HTMLInputElement>('#tb-search');
        el?.focus();
        el?.setSelectionRange(el.value.length, el.value.length);
      }, 220);
    });

    this.root.querySelector<HTMLSelectElement>('#tb-sort')?.addEventListener('change', async (e) => {
      this.query.sort = (e.target as HTMLSelectElement).value as 'newest' | 'oldest';
      if (this.page === 'articles') {
        await this.fetchArticles(false);
        this.render();
      }
    });

    this.root.querySelector<HTMLSelectElement>('#tb-age')?.addEventListener('change', async (e) => {
      this.query.maxAgeDays = Number((e.target as HTMLSelectElement).value);
      if (this.page === 'articles') {
        await this.fetchArticles(true);
        this.render();
      }
    });

    this.root.querySelector<HTMLSelectElement>('#tb-read-filter')?.addEventListener('change', async e => {
      const value = (e.target as HTMLSelectElement).value;
      this.query.unreadOnly = value === 'unread'; this.query.readOnly = value === 'read';
      await this.leaveReadArticle();
      this.speech.leave();
      this.selectedArticleId = null; this.retainedArticle = null; this.selectionGeneration++;
      await this.fetchArticles(false);
      this.render();
    });

    this.root.querySelector('#tb-star-filter')?.addEventListener('click', async () => {
      this.query.starredOnly = !this.query.starredOnly;
      if (this.page === 'articles') {
        await this.fetchArticles(true);
      }
      this.render();
    });

    this.root.querySelectorAll<HTMLButtonElement>('[data-view-mode]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        if([2,4,5].includes(Number(btn.dataset.viewMode)))await this.leaveReadArticle();
        this.viewMode = Number(btn.dataset.viewMode);
        this.workspace.settings.defaultViewMode = this.viewMode;
        void api.SaveSettings(this.workspace.settings);
        if (this.page === 'articles') {
          this.render();
        }
      });
    });
  }

  private toggleFeedSelection(id:number,range=false):void {
    const selected=!this.selectedFeedIds.has(id);
    const order=[...this.root.querySelectorAll<HTMLElement>('[data-nav-feed]')].map(e=>Number(e.dataset.navFeed));
    const anchor=order.indexOf(this.lastPickedFeedId??-1),current=order.indexOf(id);
    const ids=range&&anchor>=0&&current>=0?order.slice(Math.min(anchor,current),Math.max(anchor,current)+1):[id];
    for(const feed of ids){if(selected)this.selectedFeedIds.add(feed);else this.selectedFeedIds.delete(feed);}
    this.lastPickedFeedId=id;this.organizingFeeds=true;this.render();
  }

  private wireSidebar(): void {
    this.root.querySelector('#organize-feeds')?.addEventListener('click',()=>{this.organizingFeeds=true;this.render();});
    this.root.querySelector('#organize-done')?.addEventListener('click',()=>{this.organizingFeeds=false;this.selectedFeedIds.clear();this.lastPickedFeedId=null;this.render();});
    this.root.querySelector('#select-all-feeds')?.addEventListener('click',()=>{this.selectedFeedIds=new Set(this.workspace.feeds.map(f=>f.id));this.render();});
    this.root.querySelector('#clear-feed-selection')?.addEventListener('click',()=>{this.selectedFeedIds.clear();this.lastPickedFeedId=null;this.render();});
    this.root.querySelector('#move-selected-feeds')?.addEventListener('click',()=>this.openMoveFeedsModal([...this.selectedFeedIds]));
    this.root.querySelectorAll<HTMLInputElement>('[data-select-feed]').forEach(box=>box.addEventListener('click',e=>this.toggleFeedSelection(Number(box.dataset.selectFeed),(e as MouseEvent).shiftKey)));

    this.root.querySelectorAll<HTMLButtonElement>('[data-folder-actions]').forEach(btn=>btn.addEventListener('click',e=>{e.stopPropagation();const folder=this.workspace.folders.find(f=>f.id===Number(btn.dataset.folderActions));const box=btn.getBoundingClientRect();if(folder)this.openFolderContextMenu(box.left,box.bottom,folder);}));
    this.root.querySelectorAll<HTMLButtonElement>('[data-feed-actions]').forEach((btn) => {
      btn.addEventListener('click', (e) => {
        e.stopPropagation();
        const feed = this.workspace.feeds.find((f) => f.id === Number(btn.dataset.feedActions));
        const rect = btn.getBoundingClientRect();
        if (feed) this.openFeedContextMenu(rect.left, rect.bottom, feed);
      });
    });
    this.root.querySelectorAll<HTMLButtonElement>('[data-nav-smart]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const key = btn.dataset.navSmart;
        if (key === 'all') await this.openArticlesScope('all', 0, '');
        if (key === 'starred') await this.openArticlesScope('starred', 0, '');
        if (key === 'rules') {
          this.page = 'rules';
          this.render();
        }
        if (key === 'tags') {
          this.page = 'tags';
          this.render();
        }
        if (key === 'stats') {
          this.statsCache = await api.GetDashboardStats();
          this.page = 'stats';
          this.render();
        }
      });
    });

    this.root.querySelectorAll<HTMLElement>('[data-toggle-folder]').forEach((chev) => {
      chev.addEventListener('click', async (e) => {
        e.stopPropagation();
        const id = Number(chev.dataset.toggleFolder);
        const fl = this.workspace.folders.find((f) => f.id === id);
        if (!fl) return;
        fl.expanded = !fl.expanded;
        if (fl.expanded) this.expandedFolderIds.add(id);
        else this.expandedFolderIds.delete(id);
        this.render();
        this.root.querySelector<HTMLButtonElement>(`[data-toggle-folder="${id}"]`)?.focus();
      });
    });

    this.root.querySelectorAll<HTMLButtonElement>('[data-nav-folder]').forEach((btn) => {
      const id = Number(btn.dataset.navFolder);
      btn.addEventListener('click', () => void this.openArticlesScope('folder', id, ''));
      const openMenu = (x: number, y: number) => {
        const fl = this.workspace.folders.find((f) => f.id === id);
        if (fl) this.openFolderContextMenu(x, y, fl);
      };
      btn.addEventListener('contextmenu', (e) => {
        e.preventDefault();
        openMenu(e.clientX, e.clientY);
      });
      btn.addEventListener('keydown', (e) => {
        if ((e.shiftKey && e.key === 'F10') || e.key === 'ContextMenu') {
          e.preventDefault();
          const rect = btn.getBoundingClientRect();
          openMenu(rect.left + 24, rect.bottom);
        }
      });
    });

    this.root.querySelectorAll<HTMLButtonElement>('[data-nav-feed]').forEach((btn) => {
      const id = Number(btn.dataset.navFeed);
      btn.addEventListener('click', e => {if(this.organizingFeeds||e.ctrlKey||e.metaKey||e.shiftKey)this.toggleFeedSelection(id,e.shiftKey);else void this.openArticlesScope('feed',id,'');});
      const openMenu = (x: number, y: number) => {
        const fd = this.workspace.feeds.find((f) => f.id === id);
        if (fd) this.openFeedContextMenu(x, y, fd);
      };
      btn.addEventListener('contextmenu', (e) => {
        e.preventDefault();
        openMenu(e.clientX, e.clientY);
      });
      btn.addEventListener('keydown', (e) => {
        if ((e.shiftKey && e.key === 'F10') || e.key === 'ContextMenu') {
          e.preventDefault();
          const rect = btn.getBoundingClientRect();
          openMenu(rect.left + 24, rect.bottom);
        }
      });
    });
  }

  private async triggerRefresh(): Promise<void> {
    if (this.syncing) return;
    if (this.workspace.feeds.length === 0) { this.toast('Add or import feeds first.'); return; }
    this.syncing = true; this.updateSyncBar();
    try {
      if (this.page === 'articles' && this.query.scope === 'feed') await api.SyncFeed(this.query.targetId);
      else if (this.page === 'articles' && this.query.scope === 'folder') await api.SyncFolder(this.query.targetId);
      else await api.SyncAllFeeds();
    } catch (error) { this.toast(String(error), true); }
    finally { this.syncing = false; this.updateSyncBar(); }
  }

  private async handleMarkCurrentRead(): Promise<void> {
    const scope = this.page === 'articles' ? this.query.scope : 'all';
    const policy = this.workspace.settings.confirmMarkRead;
    const needsConfirm = policy === 'always' || (policy === 'all_items' && scope === 'all');
    if (needsConfirm) {
      const ok = await this.confirmDialog('Mark as Read', `Mark all unread articles in "${scope}" as read?`);
      if (!ok) return;
    }
    const n = await api.MarkReadByScope(scope, this.query.targetId, this.query.tagName);
    this.toast(`Marked ${n} article(s) as read.`);
    await this.reloadWorkspace(true);
  }

  private async handleImportOPML(): Promise<void> {
    try {
      const sum = await api.ImportOPMLDialog();
      if (sum.feedsAdded > 0 || sum.feedsSkipped > 0 || sum.foldersAdded > 0) {
        this.scheduleCloud();
        this.toast(`OPML imported: ${sum.feedsAdded} feed(s), ${sum.foldersAdded} folder(s), ${sum.feedsSkipped} skipped.`);
        await this.reloadWorkspace(false);
        if (sum.feedsAdded > 0) {
          void api.SyncAllFeeds();
        }
      }
    } catch (err) {
      this.toast(`OPML import failed: ${String(err)}`, true);
    }
  }

  private handleGlobalKey(e: KeyboardEvent): void {
    const tag = (e.target as HTMLElement | null)?.tagName?.toLowerCase();
    const inInput = tag === 'input' || tag === 'textarea' || tag === 'select';

    if (e.key === 'Escape') {
      this.closeContextMenu();
      const splash = document.querySelector('.splash-backdrop');
      if (splash) {
        splash.remove();
        return;
      }
      const modal = document.querySelector('.modal-backdrop');
      if (modal) {this.speech.leave();modal.remove();}
      return;
    }

    if (inInput) return;

    // Alt+1..Alt+5 tag shortcuts
    if (e.altKey && e.key >= '1' && e.key <= '5' && this.selectedArticleId) {
      const idx = Number(e.key) - 1;
      const shortcutTag = this.workspace.settings.tagShortcuts[idx];
      if (shortcutTag) {
        e.preventDefault();
        void api.ToggleArticleTag(this.selectedArticleId, shortcutTag).then(async (added) => {
          this.toast(`${added ? 'Added' : 'Removed'} tag "${shortcutTag}".`);
          await this.reloadWorkspace(true);
        });
      }
      return;
    }

    if (e.ctrlKey || e.metaKey) return;

    if (e.key === '/') {
      e.preventDefault();
      this.root.querySelector<HTMLInputElement>('#tb-search')?.focus();
      return;
    }

    if (e.key === 'r' && !e.altKey) {
      e.preventDefault();
      void this.triggerRefresh();
      return;
    }

    if (e.key >= '1' && e.key <= '6' && !e.altKey) {
      if([2,4,5].includes(Number(e.key)))void this.leaveReadArticle();
      this.viewMode = Number(e.key);
      if (this.page === 'articles') this.render();
      return;
    }

    if (e.altKey || this.page !== 'articles') return;

    const curIdx = this.articles.findIndex((a) => a.id === this.selectedArticleId);
    if (e.key === 'j' || e.key === 'ArrowDown') {
      e.preventDefault();
      const next = this.articles[Math.min(this.articles.length - 1, curIdx + 1)];
      if (next) {
        this.speech.leave(next.id);
        this.selectedArticleId = next.id;
        void this.maybeAutoMarkRead(next).then(() => this.render());
      }
    } else if (e.key === 'k' || e.key === 'ArrowUp') {
      e.preventDefault();
      const prev = this.articles[Math.max(0, curIdx - 1)];
      if (prev) {
        this.speech.leave(prev.id);
        this.selectedArticleId = prev.id;
        void this.maybeAutoMarkRead(prev).then(() => this.render());
      }
    } else if (e.key === 's' && (curIdx >= 0 || this.retainedArticle)) {
      e.preventDefault();
      const art = this.articles[curIdx] || this.retainedArticle!;
      void api.SetArticleStarred(art.id, !art.isStarred).then(() => {
        art.isStarred = !art.isStarred;
        this.render();
      });
    } else if (e.key === 'm' && (curIdx >= 0 || this.retainedArticle)) {
      e.preventDefault();
      const art = this.articles[curIdx] || this.retainedArticle!;
      void api.SetArticleRead(art.id, !art.isRead).then(() => { art.isRead = !art.isRead; art.readHideAfter=0; return this.reloadWorkspace(true); });
    } else if (e.key === 'v' && (this.articles[curIdx] || this.retainedArticle)?.url) {
      e.preventDefault();
      void api.OpenExternalURL((this.articles[curIdx] || this.retainedArticle)!.url);
    }
  }

  private openAddFolderModal(): void {
    const backdrop = document.createElement('div');
    backdrop.className = 'modal-backdrop';
    backdrop.innerHTML = `
      <div class="modal-card" role="dialog" aria-modal="true">
        <div class="modal-header"><span>${th("Add a new Folder")}</span><button type="button" class="btn" data-x="1">&times;</button></div>
        <div class="modal-body">
          <div class="field-group">
            <label for="fld-name">${th("Folder Name")}</label>
            <input type="text" id="fld-name" class="form-input-boxed" placeholder="${th("e.g. EdTech, Security, News")}" />
          </div>
          <div id="fld-err" style="color:var(--danger);font-size:12px;"></div>
        </div>
        <div class="modal-footer">
          <button type="button" class="btn" data-x="1">${th("Cancel")}</button>
          <button type="button" class="btn btn-primary" id="fld-ok">${th("Create Folder")}</button>
        </div>
      </div>
    `;
    const close = mountAccessibleModal(backdrop, '#fld-name');
    backdrop.addEventListener('click', (e) => {
      if (e.target === backdrop) close();
    });
    backdrop.querySelectorAll('[data-x]').forEach((b) => b.addEventListener('click', close));
    backdrop.querySelector('#fld-ok')?.addEventListener('click', async () => {
      const name = backdrop.querySelector<HTMLInputElement>('#fld-name')?.value.trim() || '';
      try {
        await api.CreateFolder(name, 0);
        close();
        this.toast(`Created folder "${name}".`);
        await this.reloadWorkspace(false);
      } catch (err) {
        const e = backdrop.querySelector('#fld-err');
        if (e) e.textContent = String(err);
      }
    });
  }

  private openRenameFolderModal(fl: Folder): void {
    const backdrop = document.createElement('div');
    backdrop.className = 'modal-backdrop';
    backdrop.innerHTML = `
      <div class="modal-card" role="dialog" aria-modal="true" aria-labelledby="rnf-title">
        <div class="modal-header"><span id="rnf-title">${th("Rename Folder")}</span><button type="button" class="btn" data-x="1" aria-label="${th("Close")}">&times;</button></div>
        <div class="modal-body">
          <div class="field-group">
            <label for="rnf-name">${th("Folder Name")}</label>
            <input type="text" id="rnf-name" class="form-input-boxed" value="${escapeHtml(fl.name)}" />
          </div>
          <div id="rnf-err" style="color:var(--danger);font-size:13px;"></div>
        </div>
        <div class="modal-footer">
          <button type="button" class="btn" data-x="1">${th("Cancel")}</button>
          <button type="button" class="btn btn-primary" id="rnf-ok">${th("Save Name")}</button>
        </div>
      </div>
    `;
    const close = mountAccessibleModal(backdrop, '#rnf-name');
    backdrop.addEventListener('click', (e) => {
      if (e.target === backdrop) close();
    });
    backdrop.querySelectorAll('[data-x]').forEach((b) => b.addEventListener('click', close));
    backdrop.querySelector('#rnf-ok')?.addEventListener('click', async () => {
      const next = backdrop.querySelector<HTMLInputElement>('#rnf-name')?.value.trim() || '';
      try {
        await api.RenameFolder(fl.id, next);
        close();
        this.toast(`Renamed folder to "${next}".`);
        await this.reloadWorkspace(false);
      } catch (err) {
        const e = backdrop.querySelector('#rnf-err');
        if (e) e.textContent = String(err);
      }
    });
  }

  private openAddFeedModal(): void {
    const folderOpts = [
      `<option value="0">${th("(No folder)")}</option>`,
      ...this.workspace.folders.map((f) => `<option value="${f.id}">${escapeHtml(f.name)}</option>`),
    ].join('');

    const backdrop = document.createElement('div');
    backdrop.className = 'modal-backdrop';
    backdrop.innerHTML = `
      <div class="modal-card" role="dialog" aria-modal="true">
        <div class="modal-header"><span>${th("Add a new Feed")}</span><button type="button" class="btn" data-x="1">&times;</button></div>
        <div class="modal-body">
          <div class="field-group">
            <label for="fd-url">${th("Feed or Website URL (RSS / Atom / RDF / JSON Feed)")}</label>
            <input type="url" id="fd-url" class="form-input-boxed" placeholder="${th("https://example.com/feed.xml")}" />
          </div>
          <div class="field-group">
            <label for="fd-title">${th("Title (optional — auto-detected from feed)")}</label>
            <input type="text" id="fd-title" class="form-input-boxed" placeholder="${th("Leave blank to detect automatically")}" />
          </div>
          <div class="field-group">
            <label for="fd-folder">${th("Folder")}</label>
            <select id="fd-folder" class="form-input-boxed">${folderOpts}</select>
          </div>
          <div id="fd-err" style="color:var(--danger);font-size:12px;"></div>
        </div>
        <div class="modal-footer">
          <button type="button" class="btn" data-x="1">${th("Cancel")}</button>
          <button type="button" class="btn btn-primary" id="fd-ok">${th("Add & Sync Feed")}</button>
        </div>
      </div>
    `;
    const close = mountAccessibleModal(backdrop, '#fd-url');
    backdrop.addEventListener('click', (e) => {
      if (e.target === backdrop) close();
    });
    backdrop.querySelectorAll('[data-x]').forEach((b) => b.addEventListener('click', close));
    backdrop.querySelector('#fd-ok')?.addEventListener('click', async () => {
      const btn = backdrop.querySelector<HTMLButtonElement>('#fd-ok')!;
      const url = backdrop.querySelector<HTMLInputElement>('#fd-url')?.value.trim() || '';
      const title = backdrop.querySelector<HTMLInputElement>('#fd-title')?.value.trim() || '';
      const folderId = Number(backdrop.querySelector<HTMLSelectElement>('#fd-folder')?.value || '0');
      btn.disabled = true;
      btn.textContent = 'Adding…';
      try {
        const created = await api.AddFeed(url, title, folderId);
        close();
        this.toast(`Subscribed to "${created.title}". Syncing…`);
        await this.reloadWorkspace(false);
        await api.SyncFeed(created.id);
        await this.openArticlesScope('feed', created.id, '');
      } catch (err) {
        btn.disabled = false;
        btn.textContent = 'Add & Sync Feed';
        const e = backdrop.querySelector('#fd-err');
        if (e) e.textContent = String(err);
      }
    });
  }

  private openEditFeedModal(fd: Feed): void {
    const folderOpts = [
      `<option value="0" ${fd.folderId === 0 ? 'selected' : ''}>${th("(No folder)")}</option>`,
      ...this.workspace.folders.map((f) => `<option value="${f.id}" ${fd.folderId === f.id ? 'selected' : ''}>${escapeHtml(f.name)}</option>`),
    ].join('');

    const backdrop = document.createElement('div');
    backdrop.className = 'modal-backdrop';
    backdrop.innerHTML = `
      <div class="modal-card" role="dialog" aria-modal="true">
        <div class="modal-header"><span>${th("Edit Feed")}</span><button type="button" class="btn" data-x="1">&times;</button></div>
        <div class="modal-body">
          <div class="field-group"><label for="ef-title">${th("Title")}</label><input type="text" id="ef-title" class="form-input-boxed" value="${escapeHtml(fd.title)}" /></div>
          <div class="field-group"><label for="ef-url">${th("Feed URL")}</label><input type="url" id="ef-url" class="form-input-boxed" value="${escapeHtml(fd.feedUrl)}" /></div>
          <div class="field-group"><label for="ef-folder">${th("Folder")}</label><select id="ef-folder" class="form-input-boxed">${folderOpts}</select></div>
          <div class="field-group"><label for="ef-max">${th("Max entries to keep (0 = use global default)")}</label><input type="number" id="ef-max" class="form-input-boxed" min="0" max="2000" value="${fd.maxItems}" /></div>
          <div id="ef-err" style="color:var(--danger);font-size:12px;"></div>
        </div>
        <div class="modal-footer">
          <button type="button" class="btn" data-x="1">${th("Cancel")}</button>
          <button type="button" class="btn btn-primary" id="ef-ok">${th("Save")}</button>
        </div>
      </div>
    `;
    const close = mountAccessibleModal(backdrop, '#ef-title');
    backdrop.addEventListener('click', (e) => {
      if (e.target === backdrop) close();
    });
    backdrop.querySelectorAll('[data-x]').forEach((b) => b.addEventListener('click', close));
    backdrop.querySelector('#ef-ok')?.addEventListener('click', async () => {
      try {
        await api.UpdateFeed({
          ...fd,
          title: backdrop.querySelector<HTMLInputElement>('#ef-title')?.value.trim() || fd.title,
          feedUrl: backdrop.querySelector<HTMLInputElement>('#ef-url')?.value.trim() || fd.feedUrl,
          folderId: Number(backdrop.querySelector<HTMLSelectElement>('#ef-folder')?.value || '0'),
          maxItems: Number(backdrop.querySelector<HTMLInputElement>('#ef-max')?.value || '0'),
        });
        close();
        this.toast('Feed updated.');
        await this.reloadWorkspace(true);
      } catch (err) {
        const e = backdrop.querySelector('#ef-err');
        if (e) e.textContent = String(err);
      }
    });
  }

  private openMoveFeedModal(fd: Feed): void {this.openMoveFeedsModal([fd.id]);}

  private openMoveFeedsModal(ids:number[]):void {
    const feeds=this.workspace.feeds.filter(f=>ids.includes(f.id));if(!feeds.length)return;
    const backdrop=document.createElement('div');backdrop.className='modal-backdrop';
    backdrop.innerHTML=`<div class="modal-card" role="dialog" aria-modal="true" aria-labelledby="move-title"><div class="modal-header" id="move-title">${th('Move subscriptions')}</div>
    <div class="modal-body"><p>${feeds.length} ${th('subscriptions selected')}</p><ul class="move-feed-preview">${feeds.slice(0,5).map(f=>`<li>${escapeHtml(f.title)}</li>`).join('')}${feeds.length>5?`<li>+${feeds.length-5}</li>`:''}</ul>
    <div class="field-group"><label for="move-folder">${th('Folder')}</label><select id="move-folder" class="form-input-boxed"><option value="new">${th('Create new folder…')}</option><option value="0">${th('(No folder)')}</option>${this.workspace.folders.map(f=>`<option value="${f.id}">${escapeHtml(f.name)}</option>`).join('')}</select></div>
    <div class="field-group" id="new-folder-field"><label for="move-new-folder">${th('New folder name')}</label><input type="text" id="move-new-folder" class="form-input-boxed" maxlength="80" placeholder="${th('e.g. EdTech, Security, News')}"></div><p role="alert" id="move-error"></p></div>
    <div class="modal-footer"><button type="button" class="btn" data-cancel>${th('Cancel')}</button><button type="button" class="btn btn-primary" data-save>${th('Move subscriptions')}</button></div></div>`;
    const close=mountAccessibleModal(backdrop,'#move-new-folder');
    const choice=backdrop.querySelector<HTMLSelectElement>('#move-folder')!,name=backdrop.querySelector<HTMLInputElement>('#move-new-folder')!;
    choice.addEventListener('change',()=>{backdrop.querySelector<HTMLElement>('#new-folder-field')!.hidden=choice.value!=='new';if(choice.value==='new')name.focus();});
    backdrop.querySelector('[data-cancel]')?.addEventListener('click',close);
    const save=backdrop.querySelector<HTMLButtonElement>('[data-save]')!;
    save.addEventListener('click',async()=>{
      if(choice.value==='new'&&!name.value.trim()){name.focus();backdrop.querySelector('#move-error')!.textContent=t('Folder name is required.');return;}
      save.disabled=true;
      try{await api.MoveFeedsToFolder(feeds.map(f=>f.id),choice.value==='new'?0:Number(choice.value),choice.value==='new'?name.value:'');this.scheduleCloud();for(const f of feeds)this.selectedFeedIds.delete(f.id);close();await this.reloadWorkspace(true);this.toast(t('Subscriptions moved.'));}
      catch(error){save.disabled=false;backdrop.querySelector('#move-error')!.textContent=String(error);}
    });
  }

  private openFeedContextMenu(x: number, y: number, fd: Feed): void {
    this.showContextMenu(x, y, [
      { label: 'Refresh Feed', action: () => void api.SyncFeed(fd.id) },
      { label: 'Mark Feed as Read', action: async () => { await api.MarkReadByScope('feed', fd.id, ''); await this.reloadWorkspace(true); } },
      { label: 'Move to folder…', action: () => this.openMoveFeedModal(fd) },
      { label: 'Edit Feed…', action: () => this.openEditFeedModal(fd) },
      ...(fd.siteUrl ? [{ label: 'Open Website', action: () => void api.OpenExternalURL(fd.siteUrl) }] : []),
      {
        label: 'Delete Feed',
        danger: true,
        action: async () => {
          const ok = await this.confirmDialog('Delete Feed', fd.title + '\n\n' + t('Remove this subscription and all its saved articles, including starred articles, from this device? Other subscriptions, other devices and exported OPML files are kept. Sync will not add it back; you can add or import it again.'));
          if (!ok) return;
          await api.DeleteFeed(fd.id);
          if (this.query.scope === 'feed' && this.query.targetId === fd.id) {
            this.query.scope = 'all'; this.query.targetId = 0; this.selectedArticleId = null;
          }
          await this.reloadWorkspace(true);
        },
      },
    ]);
  }

  private async markFolderRead(folder: Folder, read: boolean): Promise<void> {
    await this.runSafe(read ? 'Mark Folder as Read' : 'Mark Folder as Unread', async () => {
      await api.SetReadByScope('folder', folder.id, '', read);
      this.scheduleCloud();
      await this.reloadWorkspace(true);
    });
  }

  private openFolderContextMenu(x: number, y: number, fl: Folder): void {
    this.showContextMenu(x, y, [
      { label: 'Refresh Folder', action: () => void api.SyncFolder(fl.id) },
      { label: 'Mark Folder as Read', action: () => void this.markFolderRead(fl, true) },
      { label: 'Mark Folder as Unread', action: () => void this.markFolderRead(fl, false) },
      {
        label: 'Rename Folder…',
        action: () => this.openRenameFolderModal(fl),
      },
      {
        label: 'Delete Folder (keep feeds)',
        danger: true,
        action: async () => {
          await api.DeleteFolder(fl.id, false);
          this.scheduleCloud();
          if(this.query.scope==='folder'&&this.query.targetId===fl.id){await this.openArticlesScope('all',0,'');}
          await this.reloadWorkspace(true);
        },
      },
    ]);
  }

  private showContextMenu(x: number, y: number, items: { label: string; danger?: boolean; action: () => void }[]): void {
    this.closeContextMenu();
    const menu = document.createElement('div');
    menu.className = 'context-menu';
    menu.setAttribute('role', 'menu');
    menu.style.left = `${Math.min(x, window.innerWidth - 200)}px`;
    menu.style.top = `${Math.min(y, window.innerHeight - 180)}px`;
    items.forEach((it) => {
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.textContent = t(it.label);
      btn.setAttribute('role', 'menuitem');
      if (it.danger) btn.className = 'ctx-danger';
      btn.addEventListener('click', (e) => {
        e.stopPropagation();
        this.closeContextMenu();
        it.action();
      });
      menu.appendChild(btn);
    });
    document.body.appendChild(menu);
    menu.querySelector<HTMLButtonElement>('button')?.focus({preventScroll:true});
    menu.addEventListener('keydown', (e) => {
      const buttons = Array.from(menu.querySelectorAll<HTMLButtonElement>('button'));
      const index = buttons.indexOf(document.activeElement as HTMLButtonElement);
      if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
        e.preventDefault(); e.stopPropagation();
        buttons[(index + (e.key === 'ArrowDown' ? 1 : buttons.length - 1)) % buttons.length]?.focus();
      } else if (e.key === 'Escape') {
        e.preventDefault(); e.stopPropagation(); this.closeContextMenu();
      }
    });
  }

  private closeContextMenu(): void {
    document.querySelectorAll('.context-menu').forEach((el) => el.remove());
  }

  private openHelpModal(): void {
    const info = this.workspace.info;
    const backdrop = document.createElement('div');
    backdrop.className = 'modal-backdrop';
    backdrop.innerHTML = `
      <div class="modal-card modal-wide" role="dialog" aria-modal="true">
        <div class="modal-header"><span>${th("RSSsplat Help & Keyboard Shortcuts")}</span><button type="button" class="btn" data-x="1">${th("Close")}</button></div>
        <div class="modal-body">
          <div><strong>RSSsplat v${escapeHtml(info.version)}</strong> (${escapeHtml(info.platform)}/${escapeHtml(info.arch)})</div>
          <div class="settings-note">${th("Portable data directory:")} <code>${escapeHtml(info.dataDir)}</code></div>
          <p style="margin:6px 0">${th("Copy the RSSsplat folder (containing the Linux/Windows binaries and the")} <code>data/</code> ${th("directory) onto a USB flash drive to carry your feeds, offline cached articles, images, favicons, tags, and rules between machines. Close RSSsplat cleanly before ejecting your flash drive so SQLite finishes its WAL checkpoint.")}</p>
          <table class="data-table">
            <thead><tr><th>${th("Shortcut")}</th><th>${th("Action")}</th></tr></thead>
            <tbody>
              <tr><td><code>j</code> / <code>↓</code></td><td>${th("Next article")}</td></tr>
              <tr><td><code>k</code> / <code>↑</code></td><td>${th("Previous article")}</td></tr>
              <tr><td><code>s</code></td><td>${th("Star / unstar selected article")}</td></tr>
              <tr><td><code>m</code></td><td>${th("Toggle read / unread")}</td></tr>
              <tr><td><code>v</code></td><td>${th("Open original article link in default browser")}</td></tr>
              <tr><td><code>r</code></td><td>${th("Refresh current feed / all feeds")}</td></tr>
              <tr><td><code>/</code></td><td>${th("Focus offline article search")}</td></tr>
              <tr><td><code>1</code> – <code>6</code></td><td>${th("Switch between the 6 view modes")}</td></tr>
              <tr><td><code>Alt+1</code> – <code>Alt+5</code></td><td>${th("Toggle configured tag shortcut on selected article")}</td></tr>
              <tr><td><code>Esc</code></td><td>${th("Close open dialog or menu")}</td></tr>
            </tbody>
          </table>
        </div>
      </div>
    `;
    const close = mountAccessibleModal(backdrop, '[data-x]');
    backdrop.querySelectorAll('[data-x]').forEach((b) => b.addEventListener('click', close));
    backdrop.addEventListener('click', (e) => {
      if (e.target === backdrop) close();
    });
  }

  private confirmDialog(title: string, message: string): Promise<boolean> {
    return new Promise((resolve) => {
      let settled = false;
      const backdrop = document.createElement('div');
      backdrop.className = 'modal-backdrop';
      backdrop.innerHTML = `
        <div class="modal-card" role="dialog" aria-modal="true">
          <div class="modal-header"><span>${escapeHtml(t(title))}</span></div>
          <div class="modal-body"><p style="margin:0">${escapeHtml(message)}</p></div>
          <div class="modal-footer">
            <button type="button" class="btn" id="cfm-no">${th("Cancel")}</button>
            <button type="button" class="btn btn-primary" id="cfm-yes">${th("Confirm")}</button>
          </div>
        </div>
      `;
      const finish = (val: boolean) => {
        if (settled) return;
        settled = true;
        close();
        resolve(val);
      };
      const close = mountAccessibleModal(backdrop, '#cfm-yes', () => {
        if (!settled) {
          settled = true;
          resolve(false);
        }
      });
      backdrop.querySelector('#cfm-no')?.addEventListener('click', () => finish(false));
      backdrop.querySelector('#cfm-yes')?.addEventListener('click', () => finish(true));
    });
  }

  private async runSafe(actionLabel: string, fn: () => Promise<void>): Promise<void> {
    try {
      await fn();
    } catch (err) {
      this.toast(`${actionLabel} failed (existing data was preserved): ${String(err)}`, true);
    }
  }

  private updateSyncBar(): void {
    const bar = this.root.querySelector<HTMLElement>('#sync-bar');
    const txt = this.root.querySelector<HTMLElement>('#sync-bar-text');
    const btn = this.root.querySelector<HTMLElement>('#tb-refresh');
    if (bar) bar.classList.toggle('hidden', !this.syncing);
    if (btn) btn.classList.toggle('spinning', this.syncing);
    if (txt && this.syncProgress) {
      txt.textContent = `Syncing (${this.syncProgress.completed}/${this.syncProgress.total}): ${this.syncProgress.currentFeed}`;
    }
  }

  private ensureToastContainer(): void {
    if (!document.querySelector('.toast-stack')) {
      const stack = document.createElement('div');
      stack.className = 'toast-stack';
      stack.setAttribute('aria-live', 'polite');
      document.body.appendChild(stack);
    }
  }

  private toast(msg: string, isError = false): void {
    msg = t(msg);
    const stack = document.querySelector('.toast-stack');
    if (!stack) return;
    const el = document.createElement('div');
    el.className = `toast ${isError ? 'toast-error' : ''}`;
    el.textContent = msg;
    stack.appendChild(el);
    window.setTimeout(() => el.remove(), 4200);
  }
}

const appRoot = document.getElementById('app');
if (appRoot) {
  const app = new RSSsplatApp(appRoot);
  app.init().catch((err) => {
    appRoot.innerHTML = `<div class="empty-state"><h2>${th("RSSsplat failed to start")}</h2><p>${escapeHtml(String(err))}</p></div>`;
  });
}
