import { spacePlainArticle } from '../article_paragraphs';
import { th, t } from '../i18n';
import katex from 'katex';
import type { AppInfo, Article, Settings } from '../types';
import { icons } from '../icons';
import { mountAccessibleModal } from '../modal';
import {
  copyPlainText,
  copyRichHTML,
  dayGroupLabel,
  escapeHtml,
  faviconMarkup,
  formatArticleDate,
  formatRelativeAge,
  formatArticleListDate,
} from '../format';

export interface ReaderCallbacks {
  onReadAloud: (id:number) => void;
  speechMarkup: () => string;
  mountSpeech: (root:HTMLElement) => void;
  onCloseArticle?: () => void | Promise<void>;
  onSelectArticle: (id: number) => void | Promise<void>;
  onToggleStar: (id: number, starred: boolean) => void;
  onToggleRead: (id: number, isRead: boolean) => void | Promise<void>;
  onDeleteArticle: (id: number) => void;
  onOpenExternal: (url: string) => void;
  onAddTag: (articleId: number, tag: string) => void;
  onRemoveTag: (articleId: number, tag: string) => void;
  onNotify: (msg: string) => void;
  onWelcomeAction: (action: 'add_folder' | 'add_feed' | 'import_opml' | 'settings' | 'help') => void;
}

export function renderWelcome(container: HTMLElement, info: AppInfo, cb: ReaderCallbacks): void {
  container.innerHTML = `
    <div class="welcome-pane">
      <div class="welcome-logo">${icons.brandLogo}</div>
      <h1 class="welcome-title">RSS<span class="brand-wordmark-accent">splat</span></h1>
      <p class="welcome-subtitle">Read news &amp; blogs from any RSS, Atom, or RDF source right off your flash drive — completely offline.</p>
      <div class="welcome-actions">
        <button class="welcome-tile" data-welcome="import_opml" type="button">
          ${icons.importOpml}
          <span>${th("Import Feed Subscriptions (OPML)")}</span>
        </button>
        <button class="welcome-tile" data-welcome="add_feed" type="button">
          ${icons.welcomeFeed}
          <span>${th("Add a new Feed")}</span>
        </button>
        <button class="welcome-tile" data-welcome="add_folder" type="button">
          ${icons.welcomeFolder}
          <span>${th("Add a new Folder")}</span>
        </button>
        <button class="welcome-tile" data-welcome="settings" type="button">
          ${icons.welcomeSettings}
          <span>${th("Settings")}</span>
        </button>
        <button class="welcome-tile" data-welcome="help" type="button">
          ${icons.welcomeHelp}
          <span>Help &amp; Shortcuts</span>
        </button>
      </div>
      <div class="welcome-footer">
        RSSsplat v${escapeHtml(info.version)} &middot; ${info.portableMode ? th('Portable data folder') : th('Data folder')}: <code>${escapeHtml(info.dataDir)}</code>
      </div>
    </div>
  `;
  container.querySelectorAll<HTMLButtonElement>('[data-welcome]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const action = btn.dataset.welcome as 'add_folder' | 'add_feed' | 'import_opml' | 'settings' | 'help';
      cb.onWelcomeAction(action);
    });
  });
}

export interface SplashCallbacks {
  onImportOPML: () => Promise<void>;
  onAddFeed: () => void;
  onAddFolder: () => void;
  onImportBookmarks: () => Promise<void>;
  onOpenSettings: () => void;
}

// First-run splash page shown automatically whenever there are no RSS subscriptions yet.
export function openFirstRunSplash(info: AppInfo, cb: SplashCallbacks): void {
  document.querySelectorAll('.splash-backdrop').forEach((el) => el.remove());

  const backdrop = document.createElement('div');
  backdrop.className = 'splash-backdrop';
  backdrop.innerHTML = `
    <div class="splash-card" role="dialog" aria-modal="true" aria-labelledby="splash-title">
      <button type="button" class="splash-close" id="splash-close" aria-label="${th("Close welcome splash")}">&times;</button>
      <div class="splash-top">
        <div>${icons.brandLogo}</div>
        <h1 id="splash-title">${th("Welcome to RSS")}<span class="brand-wordmark-accent">splat</span></h1>
        <p>${th("Your portable, offline RSS, Atom, and RDF reader. No subscriptions are loaded yet — import your OPML list or add a feed to get started.")}</p>
      </div>
      <div class="splash-cards">
        <button type="button" class="splash-action-card featured" id="sp-import-opml">
          ${icons.importOpml}
          <strong>${th("Import OPML Feeds")}</strong>
          <span>${th("Bring over your folders and subscriptions from your browser or any other RSS reader.")}</span>
        </button>
        <button type="button" class="splash-action-card" id="sp-add-feed">
          ${icons.welcomeFeed}
          <strong>${th("Add Your First Feed")}</strong>
          <span>Paste a feed or blog URL — RSSsplat auto-discovers it and caches articles &amp; images offline.</span>
        </button>
        <button type="button" class="splash-action-card" id="sp-add-folder">
          ${icons.welcomeFolder}
          <strong>${th("Create a Folder")}</strong>
          <span>${th("Organize your subscriptions into folders like EdTech, News, or Security.")}</span>
        </button>
      </div>
      <div class="splash-footer-row">
        <div style="display:flex;flex-wrap:wrap;gap:10px;">
          <button type="button" class="btn" id="sp-import-bookmarks">${th("Import Firefox Bookmarks (HTML)")}</button>
          <button type="button" class="btn" id="sp-settings">${th("Settings")}</button>
        </div>
        <button type="button" class="btn btn-primary" id="sp-skip">${th("Go to Workspace")}</button>
      </div>
      <div class="splash-meta">
        RSSsplat v${escapeHtml(info.version)} &middot; ${info.portableMode ? th('Portable data folder') : th('Data folder')}: <code>${escapeHtml(info.dataDir)}</code>
      </div>
    </div>
  `;

  const close = mountAccessibleModal(backdrop, '#sp-import-opml');
  backdrop.addEventListener('click', (e) => {
    if (e.target === backdrop) close();
  });
  backdrop.querySelector('#splash-close')?.addEventListener('click', close);
  backdrop.querySelector('#sp-skip')?.addEventListener('click', close);
  backdrop.querySelector('#sp-import-opml')?.addEventListener('click', async () => {
    close();
    await cb.onImportOPML();
  });
  backdrop.querySelector('#sp-add-feed')?.addEventListener('click', () => {
    close();
    cb.onAddFeed();
  });
  backdrop.querySelector('#sp-add-folder')?.addEventListener('click', () => {
    close();
    cb.onAddFolder();
  });
  backdrop.querySelector('#sp-import-bookmarks')?.addEventListener('click', async () => {
    close();
    await cb.onImportBookmarks();
  });
  backdrop.querySelector('#sp-settings')?.addEventListener('click', () => {
    close();
    cb.onOpenSettings();
  });
}

function getWidthStyle(settings: Settings, viewMode: number): string {
  const val = settings.articleWidths[String(viewMode)] || 'default';
  if (val === 'default' || val === '100%') return '';
  return `max-width: ${escapeHtml(val)};`;
}

function renderSingleArticleMarkup(
  article: Article,
  indexOneBased: number,
  settings: Settings,
): string {
  const dateStr = formatArticleDate(article.publishedAt, settings.dateFormat);
  const relAge = formatRelativeAge(article.publishedAt);
  const fromIcon = settings.useFaviconsFromLine
    ? faviconMarkup(article.feedFaviconFile, icons.feedDefault)
    : '';
  const authorSuffix = article.author ? ` by ${escapeHtml(article.author)}` : '';
  const tagsHtml = (article.tags || [])
    .map(
      (t) => `<span class="tag-chip">${escapeHtml(t)}<button type="button" data-remove-tag="${escapeHtml(t)}" data-aid="${article.id}" title="${th("Remove tag")}">&times;</button></span>`,
    )
    .join('');

  const titleMarkup = article.url
    ? `<a class="reader-title-link" href="${escapeHtml(article.url)}" data-open-url="${escapeHtml(article.url)}" data-copy-title="${escapeHtml(article.title)}">${escapeHtml(article.title)}</a>`
    : `<span class="reader-title-link">${escapeHtml(article.title)}</span>`;

  return `
    <div class="reader-header" data-article-url="${escapeHtml(article.url)}" data-article-title="${escapeHtml(article.title)}">
      <div class="reader-title-block">
        ${titleMarkup}
        <div class="reader-byline">
          ${fromIcon}
          <span>from ${escapeHtml(article.feedTitle)}${authorSuffix}</span>
        </div>
      </div>
      <div class="reader-meta-right">
        <div class="reader-actions">
          <button type="button" class="btn" data-speak="${article.id}">${th("Read aloud")}</button>
          ${
            article.url
              ? `<button type="button" class="icon-btn" data-copy-url="${escapeHtml(article.url)}" title="${th("Copy article link URL")}" aria-label="${th("Copy article link URL")}">${icons.copyLink}</button>
                 <button type="button" class="icon-btn" data-copy-rich-title="${escapeHtml(article.title)}" data-copy-rich-url="${escapeHtml(article.url)}" title="${th("Copy linked title (rich link + Markdown)")}" aria-label="${th("Copy linked title")}">${icons.copyRich}</button>`
              : ''
          }
          <button type="button" class="icon-btn" data-star="${article.id}" data-starred="${article.isStarred ? '1' : '0'}" title="${article.isStarred ? 'Unstar (s)' : 'Star (s)'}" aria-label="${article.isStarred ? 'Unstar article' : 'Star article'}">
            ${article.isStarred ? icons.starFilled : icons.starOutline}
          </button>
          <button type="button" class="icon-btn" data-read="${article.id}" data-isread="${article.isRead ? '1' : '0'}" title="${article.isRead ? 'Mark unread (m)' : 'Mark read (m)'}" aria-label="${article.isRead ? 'Mark article unread' : 'Mark article read'}">
            ${article.isRead ? icons.circleRead : icons.circleUnread}
          </button>
          <button type="button" class="icon-btn" data-delete="${article.id}" title="${th("Delete article")}" aria-label="${th("Delete article")}">
            ${icons.trash}
          </button>
          ${article.url ? `<button type="button" class="icon-btn" data-open-url="${escapeHtml(article.url)}" title="${th("Open original URL (v)")}" aria-label="${th("Open original article in browser")}">${icons.externalLink}</button>` : ''}
        </div>
        <div class="reader-timestamp">${escapeHtml(dateStr)} (${escapeHtml(relAge)}) &nbsp; # ${indexOneBased}</div>
      </div>
    </div>
    <div class="reader-tags-bar">
      ${tagsHtml}
      <input type="text" class="tag-add-input" data-tag-input="${article.id}" placeholder="${th("+ add tag…")}" aria-label="${th("Add tag to article")}" />
    </div>
    <div class="article-content ${settings.justifyText ? 'justified' : ''}" data-article-body="${article.id}" data-article-url="${escapeHtml(article.url)}" data-article-title="${escapeHtml(article.title)}">
      ${article.contentHtml || `<p>${escapeHtml(article.summary || 'No article content available.')}</p>`}
    </div>
  `;
}

function showReaderCopyMenu(
  x: number,
  y: number,
  items: { label: string; action: () => void }[],
): void {
  document.querySelectorAll('.context-menu').forEach((el) => el.remove());
  const menu = document.createElement('div');
  menu.className = 'context-menu';
  menu.style.left = `${Math.min(x, window.innerWidth - 230)}px`;
  menu.style.top = `${Math.min(y, window.innerHeight - 210)}px`;
  for (const it of items) {
    const btn = document.createElement('button');
    btn.type = 'button';
    btn.textContent = it.label;
    btn.addEventListener('click', (e) => {
      e.stopPropagation();
      menu.remove();
      it.action();
    });
    menu.appendChild(btn);
  }
  document.body.appendChild(menu);
}

function mediaWatchURL(raw: string): string {
  const url = new URL(raw);
  const youtube = /^(www\.)?youtube(-nocookie)?\.com$/.test(url.hostname) && url.pathname.match(/^\/embed\/([\w-]{11})$/);
  if (youtube) return `https://www.youtube.com/watch?v=${youtube[1]}`;
  const vimeo = url.hostname === 'player.vimeo.com' && url.pathname.match(/^\/video\/(\d+)$/);
  return vimeo ? `https://vimeo.com/${vimeo[1]}` : raw;
}

function wireArticleActions(root: HTMLElement, settings: Settings, cb: ReaderCallbacks): void {
  root.querySelectorAll<HTMLButtonElement>('[data-speak]').forEach(btn=>btn.addEventListener('click',()=>cb.onReadAloud(Number(btn.dataset.speak))));
  // Add controls for ordinary podcast links, and a visible escape route for codecs/providers
  // that the host webview cannot play. All elements use safe DOM APIs, never remote script.
  root.querySelectorAll<HTMLElement>('.article-content').forEach(body => {
    spacePlainArticle(body);
    const sources = new Set(Array.from(body.querySelectorAll('audio[src], video[src], source[src]')).map(e => e.getAttribute('src')));
    body.querySelectorAll<HTMLAnchorElement>('a[href]').forEach(link => {
      try {
        const url = new URL(link.href);
        if (!['http:', 'https:'].includes(url.protocol) || sources.has(url.href)) return;
        const video = /\.(mp4|m4v|webm|ogv)$/i.test(url.pathname);
        if (!video && !/\.(mp3|m4a|ogg|oga|opus|wav|aac)$/i.test(url.pathname)) return;
        const player = document.createElement(video ? 'video' : 'audio');
        player.controls = true; player.preload = 'none'; player.src = url.href;
        player.setAttribute('aria-label', link.textContent || 'Media');
        link.insertAdjacentElement('afterend', player); sources.add(url.href);
      } catch { /* malformed publisher URL */ }
    });
    body.querySelectorAll<HTMLMediaElement | HTMLIFrameElement>('audio, video, iframe, embed').forEach(player => {
      const raw = player.getAttribute('src') || player.querySelector('source')?.getAttribute('src');
      if (!raw) return;
      try {
        const url = new URL(raw);
        if (!['http:', 'https:'].includes(url.protocol)) return;
        if (player instanceof HTMLMediaElement) { player.controls = true; player.preload = 'none'; }
        else { player.referrerPolicy = 'strict-origin-when-cross-origin'; player.allowFullscreen = true; }
        const fallback = document.createElement('p');
        const link = document.createElement('a'); link.href = mediaWatchURL(url.href);
        link.textContent = player instanceof HTMLIFrameElement ? t('Watch embedded video in browser') : t('Open media in browser');
        fallback.appendChild(link); player.insertAdjacentElement('afterend', fallback);
      } catch { /* malformed publisher URL */ }
    });
  });
  root.querySelectorAll<HTMLElement>('[data-open-url]').forEach((el) => {
    el.addEventListener('click', (e) => {
      // Allow dragging to select title text without triggering external navigation
      const selected = window.getSelection()?.toString() || '';
      if (el.tagName.toLowerCase() === 'a' && selected.length > 0) {
        e.preventDefault();
        return;
      }
      e.preventDefault();
      e.stopPropagation();
      const u = el.dataset.openUrl;
      if (u) cb.onOpenExternal(u);
    });
  });

  root.querySelectorAll<HTMLButtonElement>('[data-copy-url]').forEach((btn) => {
    btn.addEventListener('click', async (e) => {
      e.stopPropagation();
      const u = btn.dataset.copyUrl || '';
      if (u && (await copyPlainText(u))) {
        cb.onNotify('Copied article link URL.');
      }
    });
  });

  root.querySelectorAll<HTMLButtonElement>('[data-copy-rich-url]').forEach((btn) => {
    btn.addEventListener('click', async (e) => {
      e.stopPropagation();
      const title = btn.dataset.copyRichTitle || '';
      const u = btn.dataset.copyRichUrl || '';
      if (u) {
        const html = `<a href="${escapeHtml(u)}">${escapeHtml(title || u)}</a>`;
        const md = `[${title || u}](${u})`;
        if (await copyRichHTML(html, md)) {
          cb.onNotify('Copied linked title (rich link + Markdown).');
        }
      }
    });
  });

  // Intercept anchor clicks inside sanitized article content so plain clicks open externally
  // while text selection & right-click copy work seamlessly.
  root.querySelectorAll<HTMLAnchorElement>('.article-content a[href]').forEach((a) => {
    a.addEventListener('click', (e) => {
      e.preventDefault();
      e.stopPropagation();
      if ((window.getSelection()?.toString() || '').length > 0) return;
      const href = a.getAttribute('href') || '';
      if (href.startsWith('http://') || href.startsWith('https://')) {
        cb.onOpenExternal(href);
      }
    });
  });

  // Smart right-click copy menu for title links, inline body links, and selected text
  root.addEventListener('contextmenu', (e) => {
    const target = e.target as HTMLElement | null;
    if (!target) return;
    if (target.closest('input, textarea')) return;

    const anchor = target.closest<HTMLAnchorElement>('a[href]');
    const sel = window.getSelection();
    const selText = sel?.toString().trim() || '';
    const artHost = target.closest<HTMLElement>('[data-article-url]') || root.querySelector<HTMLElement>('[data-article-url]');
    const artUrl = artHost?.dataset.articleUrl || '';
    const artTitle = artHost?.dataset.articleTitle || '';

    const menuItems: { label: string; action: () => void }[] = [];

    if (selText) {
      menuItems.push({
        label: 'Copy Selected Text',
        action: () => {
          void copyPlainText(selText).then((ok) => ok && cb.onNotify('Copied selected text.'));
        },
      });
      menuItems.push({
        label: 'Copy Selection with Links',
        action: () => {
          let htmlFrag = escapeHtml(selText);
          if (sel && sel.rangeCount > 0) {
            const wrap = document.createElement('div');
            wrap.appendChild(sel.getRangeAt(0).cloneContents());
            htmlFrag = wrap.innerHTML;
          }
          void copyRichHTML(htmlFrag, selText).then((ok) => ok && cb.onNotify('Copied selection with links.'));
        },
      });
    }

    if (anchor) {
      const href = anchor.getAttribute('href') || '';
      const linkText = (anchor.textContent || '').trim() || href;
      if (href.startsWith('http://') || href.startsWith('https://')) {
        menuItems.push({
          label: 'Copy Link URL',
          action: () => {
            void copyPlainText(href).then((ok) => ok && cb.onNotify('Copied link URL.'));
          },
        });
        menuItems.push({
          label: 'Copy Linked Text (HTML + Markdown)',
          action: () => {
            const html = `<a href="${escapeHtml(href)}">${escapeHtml(linkText)}</a>`;
            const md = `[${linkText}](${href})`;
            void copyRichHTML(html, md).then((ok) => ok && cb.onNotify('Copied linked text.'));
          },
        });
        menuItems.push({
          label: 'Copy Link Text Only',
          action: () => {
            void copyPlainText(linkText).then((ok) => ok && cb.onNotify('Copied link text.'));
          },
        });
        menuItems.push({
          label: 'Open Link in Browser',
          action: () => cb.onOpenExternal(href),
        });
      }
    }

    if (artUrl && (!anchor || anchor.getAttribute('href') !== artUrl)) {
      menuItems.push({
        label: 'Copy Article Link',
        action: () => {
          void copyPlainText(artUrl).then((ok) => ok && cb.onNotify('Copied article link.'));
        },
      });
      menuItems.push({
        label: 'Copy Article Title & Link',
        action: () => {
          const html = `<a href="${escapeHtml(artUrl)}">${escapeHtml(artTitle || artUrl)}</a>`;
          const md = `[${artTitle || artUrl}](${artUrl})`;
          void copyRichHTML(html, md).then((ok) => ok && cb.onNotify('Copied article title & link.'));
        },
      });
    }

    if (menuItems.length > 0) {
      e.preventDefault();
      showReaderCopyMenu(e.clientX, e.clientY, menuItems);
    }
  });

  root.querySelectorAll<HTMLButtonElement>('[data-star]').forEach((btn) => {
    btn.addEventListener('click', (e) => {
      e.stopPropagation();
      cb.onToggleStar(Number(btn.dataset.star), btn.dataset.starred !== '1');
    });
  });

  root.querySelectorAll<HTMLButtonElement>('[data-read]').forEach((btn) => {
    btn.addEventListener('click', (e) => {
      e.stopPropagation();
      const next = btn.dataset.isread !== '1';
      void Promise.resolve(cb.onToggleRead(Number(btn.dataset.read), next)).then(() => {
        btn.dataset.isread = next ? '1' : '0';
        btn.innerHTML = next ? icons.circleRead : icons.circleUnread;
        btn.title = next ? 'Mark unread (m)' : 'Mark read (m)';
        btn.setAttribute('aria-label', next ? 'Mark article unread' : 'Mark article read');
      });
    });
  });

  root.querySelectorAll<HTMLButtonElement>('[data-delete]').forEach((btn) => {
    btn.addEventListener('click', (e) => {
      e.stopPropagation();
      cb.onDeleteArticle(Number(btn.dataset.delete));
    });
  });

  root.querySelectorAll<HTMLButtonElement>('[data-remove-tag]').forEach((btn) => {
    btn.addEventListener('click', (e) => {
      e.stopPropagation();
      const aid = Number(btn.dataset.aid);
      const tag = btn.dataset.removeTag || '';
      if (aid && tag) cb.onRemoveTag(aid, tag);
    });
  });

  root.querySelectorAll<HTMLInputElement>('[data-tag-input]').forEach((inp) => {
    inp.addEventListener('keydown', (e) => {
      if (e.key === 'Enter') {
        e.preventDefault();
        const tag = inp.value.trim();
        if (tag) {
          cb.onAddTag(Number(inp.dataset.tagInput), tag);
          inp.value = '';
        }
      }
    });
  });

  if (settings.mathEnabled) {
    renderOfflineMath(root);
  }
}

// Offline math rendering using bundled KaTeX for $$...$$ and $...$ expressions.
function renderOfflineMath(root: HTMLElement): void {
  root.querySelectorAll<HTMLElement>('.article-content').forEach((body) => {
    const walker = document.createTreeWalker(body, NodeFilter.SHOW_TEXT);
    const nodes: Text[] = [];
    let cur: Node | null;
    while ((cur = walker.nextNode())) {
      const parentTag = cur.parentElement?.tagName.toLowerCase();
      if (parentTag === 'code' || parentTag === 'pre') continue;
      if (cur.textContent && cur.textContent.includes('$')) {
        nodes.push(cur as Text);
      }
    }
    for (const node of nodes) {
      const text = node.textContent || '';
      const regex = /\$\$([\s\S]+?)\$\$|\$([^\n$]+?)\$/g;
      if (!regex.test(text)) continue;
      regex.lastIndex = 0;
      const frag = document.createDocumentFragment();
      let last = 0;
      let m: RegExpExecArray | null;
      while ((m = regex.exec(text))) {
        if (m.index > last) {
          frag.appendChild(document.createTextNode(text.slice(last, m.index)));
        }
        const expr = m[1] ?? m[2];
        const displayMode = m[1] !== undefined;
        const span = document.createElement('span');
        try {
          span.innerHTML = katex.renderToString(expr, { displayMode, throwOnError: false });
        } catch {
          span.textContent = m[0];
        }
        frag.appendChild(span);
        last = regex.lastIndex;
      }
      if (last < text.length) {
        frag.appendChild(document.createTextNode(text.slice(last)));
      }
      node.replaceWith(frag);
    }
  });
}

function articleListDateMarkup(article: Article, settings: Settings): string {
  const date = new Date(article.publishedAt * 1000);
  if (article.publishedAt <= 0 || !Number.isFinite(date.getTime())) {
    return `<span class="article-row-time">${th("Date unavailable")}</span>`;
  }
  return `<time class="article-row-time" datetime="${date.toISOString()}" title="${escapeHtml(formatArticleDate(article.publishedAt, settings.dateFormat))}">${escapeHtml(formatArticleListDate(article.publishedAt, settings.dateFormat))}</time>`;
}

function buildDateGroupedListHtml(
  articles: Article[],
  selectedId: number | null,
  settings: Settings,
): string {
  let html = '';
  let lastGroup = '';
  for (const art of articles) {
    const grp = dayGroupLabel(art.publishedAt);
    if (grp !== lastGroup) {
      lastGroup = grp;
      html += `<div class="date-group-header">${escapeHtml(grp)}</div>`;
    }
    const selCls = art.id === selectedId ? 'selected' : '';
    const readCls = art.isRead ? 'read' : '';
    const iconHtml = settings.useFavicons3Panel
      ? faviconMarkup(art.feedFaviconFile, icons.feedDefault)
      : '';
    html += `
      <div class="article-row ${selCls} ${readCls}" data-article-id="${art.id}" tabindex="0" role="option" aria-selected="${art.id === selectedId}">
        <div class="article-row-title">${escapeHtml(art.title)}</div>
        <div class="article-row-meta">
          <span class="unread-dot" aria-hidden="true"></span>
          ${iconHtml}
          <span class="article-row-feed">${escapeHtml(art.feedTitle)}</span>
          ${art.isStarred ? `<span aria-label="${th("Starred")}">${icons.starFilled}</span>` : ''}
          ${articleListDateMarkup(art, settings)}
        </div>
      </div>
    `;
  }
  return html;
}

export function renderArticlesWorkspace(
  container: HTMLElement,
  viewMode: number,
  articles: Article[],
  selectedId: number | null,
  expandedTitleIds: Set<number>,
  settings: Settings,
  cb: ReaderCallbacks,
  retainedArticle: Article | null = null,
): void {
  if (articles.length === 0 && (!retainedArticle || viewMode === 4 || viewMode === 5)) {
    container.innerHTML = `
      <div class="empty-state">
        <div style="font-size:15px;font-weight:500;color:var(--text-primary)">${th("No articles match this view")}</div>
        <div>${th("Try refreshing feeds, expanding the max-age filter, or selecting another feed.")}</div>
      </div>
    `;
    return;
  }

  const widthStyle = getWidthStyle(settings, viewMode);

  // View 3 (Vertical 3-pane split — default) or View 6 (Horizontal split)
  if (viewMode === 3 || viewMode === 6) {
    const selectedIdx = articles.findIndex((a) => a.id === selectedId);
    const activeArticle = selectedIdx >= 0 ? articles[selectedIdx] : retainedArticle;
    const splitClass = viewMode === 6 ? 'view-split-horizontal' : 'view-split-vertical';

    container.innerHTML = `
      <div class="${splitClass}">
        <div class="article-list-pane" role="listbox" aria-label="${th("Article titles")}">
          ${buildDateGroupedListHtml(articles, selectedId, settings)}
        </div>
        <div class="reader-pane">
          ${
            activeArticle
              ? `<div class="reader-article-wrap" style="${widthStyle}">${renderSingleArticleMarkup(activeArticle, Math.max(1, selectedIdx + 1), settings)}</div>`
              : `<div class="empty-state">${th("Select an article to read.")}</div>`
          }
        </div>
      </div>
    `;

    container.querySelectorAll<HTMLElement>('[data-article-id]').forEach((row) => {
      const id = Number(row.dataset.articleId);
      row.addEventListener('click', () => cb.onSelectArticle(id));
      row.addEventListener('keydown', (e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          cb.onSelectArticle(id);
        }
      });
    });

    const readerPane = container.querySelector<HTMLElement>('.reader-pane');
    if (readerPane && activeArticle) {
      wireArticleActions(readerPane, settings, cb);
    }
    return;
  }

  if ((viewMode === 1 || viewMode === 2) && retainedArticle && !articles.some(a => a.id === retainedArticle.id)) {
    const current = document.createElement("div");
    renderArticlesWorkspace(current, viewMode, articles, null, expandedTitleIds, settings, cb);
    container.innerHTML = `<div class="view-stream"><article class="stream-card" style="${widthStyle}">${renderSingleArticleMarkup(retainedArticle, 1, settings)}</article></div>`;
    container.querySelector(".view-stream")!.appendChild(current);
    wireArticleActions(container.querySelector(".stream-card")!, settings, cb);
    return;
  }

  // View 1: Full Articles Stream
  if (viewMode === 1) {
    const cards = articles
      .map(
        (art, i) => `
          <article class="stream-card ${art.id === selectedId ? 'selected' : ''}" data-stream-id="${art.id}" style="${widthStyle}">
            ${renderSingleArticleMarkup(art, i + 1, settings)}
          </article>
        `,
      )
      .join('');
    container.innerHTML = `<div class="view-stream">${cards}</div>`;
    container.querySelectorAll<HTMLElement>('[data-stream-id]').forEach((el) => {
      el.addEventListener('click', () => {
        const id = Number(el.dataset.streamId);
        if (id !== selectedId) cb.onSelectArticle(id);
      });
    });
    wireArticleActions(container, settings, cb);
    return;
  }

  // View 2: Compact Titles List (click row to expand inline)
  if (viewMode === 2) {
    const rows = articles
      .map((art, i) => {
        const expanded = expandedTitleIds.has(art.id);
        return `
          <div class="title-line-item">
            <div class="title-line-row ${art.id === selectedId ? 'selected' : ''} ${art.isRead ? 'read' : ''}" data-title-id="${art.id}" tabindex="0">
              <span class="unread-dot"></span>
              <span class="title-line-feed">
                ${faviconMarkup(art.feedFaviconFile, icons.feedDefault)}
                <span>${escapeHtml(art.feedTitle)}</span>
              </span>
              <span class="title-line-text ${settings.truncateLongTitles ? 'truncated' : ''}">${escapeHtml(art.title)}</span>
              ${art.isStarred ? icons.starFilled : ''}
              ${articleListDateMarkup(art, settings)}
            </div>
            ${expanded ? `<div class="title-line-expanded">${renderSingleArticleMarkup(art, i + 1, settings)}</div>` : ''}
          </div>
        `;
      })
      .join('');
    container.innerHTML = `<div class="view-titles"><div class="title-line-wrap" style="${widthStyle}">${rows}</div></div>`;
    container.querySelectorAll<HTMLElement>('[data-title-id]').forEach((row) => {
      const id = Number(row.dataset.titleId);
      row.addEventListener('click', () => {
        if (expandedTitleIds.has(id)) {
          expandedTitleIds.delete(id);
          void cb.onCloseArticle?.();
          return;
        } else {
          expandedTitleIds.add(id);
        }
        cb.onSelectArticle(id);
      });
    });
    wireArticleActions(container, settings, cb);
    return;
  }

  // View 4: Card Grid
  if (viewMode === 4) {
    const cards = articles
      .map(
        (art) => `
          <div class="article-card ${art.isRead ? 'read' : ''}" data-card-id="${art.id}" tabindex="0">
            ${art.thumbnailFile ? `<img class="article-card-thumb" src="/local-media/${escapeHtml(art.thumbnailFile)}" alt="" loading="lazy" />` : ''}
            <div class="article-card-body">
              <div class="article-row-meta">
                ${faviconMarkup(art.feedFaviconFile, icons.feedDefault)}
                <span class="article-row-feed">${escapeHtml(art.feedTitle)}</span>
                ${articleListDateMarkup(art, settings)}
              </div>
              <div class="article-card-title">${escapeHtml(art.title)}</div>
              <div class="article-card-summary">${escapeHtml(art.summary)}</div>
            </div>
          </div>
        `,
      )
      .join('');
    container.innerHTML = `<div class="view-cards"><div class="cards-grid" style="${widthStyle}">${cards}</div></div>`;
    container.querySelectorAll<HTMLElement>('[data-card-id]').forEach((card) => {
      card.addEventListener('click', () => openArticleModal(articles, Number(card.dataset.cardId), settings, cb));
    });
    return;
  }

  // View 5: Magazine / Newspaper
  const magRows = articles
    .map(
      (art) => `
        <div class="magazine-row ${art.isRead ? 'read' : ''}" data-mag-id="${art.id}" tabindex="0">
          ${art.thumbnailFile ? `<img class="magazine-thumb" src="/local-media/${escapeHtml(art.thumbnailFile)}" alt="" loading="lazy" />` : ''}
          <div style="flex:1;min-width:0;display:flex;flex-direction:column;gap:6px;">
            <div class="article-card-title">${escapeHtml(art.title)}</div>
            <div class="article-row-meta">
              ${faviconMarkup(art.feedFaviconFile, icons.feedDefault)}
              <span>${escapeHtml(art.feedTitle)}${art.author ? ` &middot; ${escapeHtml(art.author)}` : ''}</span>
              <span>&middot; ${escapeHtml(formatArticleDate(art.publishedAt, settings.dateFormat))}</span>
            </div>
            <div class="article-card-summary">${escapeHtml(art.summary)}</div>
          </div>
        </div>
      `,
    )
    .join('');
  container.innerHTML = `<div class="view-magazine"><div class="magazine-wrap" style="${widthStyle}">${magRows}</div></div>`;
  container.querySelectorAll<HTMLElement>('[data-mag-id]').forEach((row) => {
    row.addEventListener('click', () => openArticleModal(articles, Number(row.dataset.magId), settings, cb));
  });
}

async function openArticleModal(articles: Article[], id: number, settings: Settings, cb: ReaderCallbacks): Promise<void> {
  const idx = articles.findIndex((a) => a.id === id);
  if (idx < 0) return;
  await cb.onSelectArticle(id);

  const backdrop = document.createElement('div');
  backdrop.className = 'modal-backdrop';
  backdrop.innerHTML = `
    <div class="modal-card modal-wide" role="dialog" aria-modal="true">
      <div class="modal-header">
        <span>${escapeHtml(articles[idx].feedTitle)}</span>
        <button type="button" class="btn" data-close-modal="1">${th("Close")}</button>
      </div>
      ${cb.speechMarkup()}
      <div class="modal-body">
        ${renderSingleArticleMarkup(articles[idx], idx + 1, settings)}
      </div>
    </div>
  `;
  cb.mountSpeech(backdrop);
  const close = mountAccessibleModal(backdrop, '[data-close-modal]', () => {void cb.onCloseArticle?.();});
  backdrop.addEventListener('click', (e) => {
    if (e.target === backdrop) close();
  });
  backdrop.querySelector('[data-close-modal]')?.addEventListener('click', close);
  wireArticleActions(backdrop, settings, {
    ...cb,
    onDeleteArticle: (aid) => {
      close();
      cb.onDeleteArticle(aid);
    },
  });
}
