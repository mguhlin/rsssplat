import { th } from '../i18n';
import type { DashboardStats, Settings, Tag } from '../types';
import { escapeHtml, faviconMarkup, formatArticleDate, formatBytes } from '../format';
import { icons } from '../icons';

export interface TagsStatsCallbacks {
  onSelectTag: (tagName: string) => void;
  onDeleteTag: (tagId: number) => Promise<void>;
  onSelectFeed: (feedId: number) => void;
  onPruneCache: (clearUnpinned: boolean) => Promise<void>;
  onCreateBackup: () => Promise<void>;
}

export function renderTagsView(
  container: HTMLElement,
  tags: Tag[],
  settings: Settings,
  cb: TagsStatsCallbacks,
): void {
  const shortcuts = settings.tagShortcuts || ['', '', '', '', ''];
  const rows =
    tags.length === 0
      ? `<div class="card-panel" style="color:var(--text-muted)">${th("No tags yet. Add tags inside any article header, configure Alt+1..Alt+5 shortcuts in Settings, or apply tags automatically using Rules.")}</div>`
      : `<table class="data-table">
          <thead><tr><th>${th("Tag")}</th><th>${th("Articles")}</th><th>${th("Shortcut")}</th><th></th></tr></thead>
          <tbody>
            ${tags
              .map((t) => {
                const sIdx = shortcuts.findIndex((s) => s.toLowerCase() === t.name.toLowerCase());
                return `
                  <tr>
                    <td><button type="button" class="reader-title-link" style="font-size:13px" data-open-tag="${escapeHtml(t.name)}">${escapeHtml(t.name)}</button></td>
                    <td>${t.count}</td>
                    <td>${sIdx >= 0 ? `Alt+${sIdx + 1}` : '—'}</td>
                    <td style="text-align:right"><button type="button" class="btn btn-danger" data-del-tag="${t.id}">${th("Delete")}</button></td>
                  </tr>
                `;
              })
              .join('')}
          </tbody>
        </table>`;

  container.innerHTML = `
    <div class="page-scroll">
      <div class="page-inner">
        <h2 class="section-heading">${th("Tags")}</h2>
        ${rows}
      </div>
    </div>
  `;

  container.querySelectorAll<HTMLButtonElement>('[data-open-tag]').forEach((btn) => {
    btn.addEventListener('click', () => cb.onSelectTag(btn.dataset.openTag || ''));
  });
  container.querySelectorAll<HTMLButtonElement>('[data-del-tag]').forEach((btn) => {
    btn.addEventListener('click', () => void cb.onDeleteTag(Number(btn.dataset.delTag)));
  });
}

export function renderStatsView(
  container: HTMLElement,
  stats: DashboardStats,
  settings: Settings,
  cb: TagsStatsCallbacks,
): void {
  const maxDay = Math.max(1, ...stats.dailyVolume.map((d) => d.count));
  const bars =
    stats.dailyVolume.length === 0
      ? `<div class="settings-note">${th("No article activity in the last 14 days.")}</div>`
      : `<div class="bar-chart">
          ${stats.dailyVolume
            .map((b) => {
              const pct = Math.max(4, Math.round((b.count / maxDay) * 100));
              return `
                <div class="bar-col" title="${escapeHtml(b.day)}: ${b.count} articles">
                  <div class="bar-lbl">${b.count}</div>
                  <div class="bar-fill" style="height:${pct}%"></div>
                  <div class="bar-lbl">${escapeHtml(b.day.slice(5))}</div>
                </div>
              `;
            })
            .join('')}
        </div>`;

  const feedTable = (list: DashboardStats['topFeeds'], showError = false) =>
    list.length === 0
      ? `<div class="settings-note">${th("None.")}</div>`
      : `<table class="data-table">
          <thead>
            <tr>
              <th>${th("Feed")}</th>
              <th>${th("Articles")}</th>
              <th>${th("Unread")}</th>
              <th>${th("Starred")}</th>
              <th>${showError ? 'Last Error' : 'Latest Article'}</th>
            </tr>
          </thead>
          <tbody>
            ${list
              .map(
                (f) => `
              <tr>
                <td>
                  <button type="button" class="reader-title-link" style="font-size:13px;display:inline-flex;align-items:center;gap:6px" data-stat-feed="${f.feedId}">
                    ${faviconMarkup(f.faviconFile, icons.feedDefault)}
                    <span>${escapeHtml(f.title)}</span>
                  </button>
                </td>
                <td>${f.totalArticles}</td>
                <td>${f.unreadCount}</td>
                <td>${f.starredCount}</td>
                <td>${
                  showError
                    ? `<span style="color:var(--danger)">${escapeHtml(f.lastError)}</span>`
                    : f.lastItemAt
                      ? escapeHtml(formatArticleDate(f.lastItemAt, settings.dateFormat))
                      : 'Never'
                }</td>
              </tr>
            `,
              )
              .join('')}
          </tbody>
        </table>`;

  container.innerHTML = `
    <div class="page-scroll">
      <div class="page-inner">
        <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:16px;flex-wrap:wrap;gap:8px;">
          <h2 class="section-heading" style="margin:0;border:none;padding:0;">Statistics &amp; Portable Storage</h2>
          <div style="display:flex;gap:8px;">
            <button type="button" class="btn" id="stats-prune-btn">${th("Prune Unpinned Media Cache")}</button>
            <button type="button" class="btn" id="stats-backup-btn">${th("Create Backup Snapshot")}</button>
          </div>
        </div>

        <div class="stats-grid">
          <div class="stat-tile"><div class="stat-value">${stats.totalFeeds}</div><div class="stat-label">${th("Subscribed Feeds")}</div></div>
          <div class="stat-tile"><div class="stat-value">${stats.totalArticles}</div><div class="stat-label">${th("Saved Articles")}</div></div>
          <div class="stat-tile"><div class="stat-value">${stats.unreadArticles}</div><div class="stat-label">${th("Unread")}</div></div>
          <div class="stat-tile"><div class="stat-value">${stats.starredArticles}</div><div class="stat-label">${th("Starred")}</div></div>
          <div class="stat-tile"><div class="stat-value">${formatBytes(stats.databaseBytes)}</div><div class="stat-label">${th("SQLite DB Size")}</div></div>
          <div class="stat-tile"><div class="stat-value">${formatBytes(stats.mediaCacheBytes)}</div><div class="stat-label">Offline Media (${stats.mediaFileCount} files)</div></div>
        </div>

        <div class="card-panel">
          <div style="font-weight:600;margin-bottom:6px;">${th("Articles Published (Last 14 Days)")}</div>
          ${bars}
        </div>

        <div class="card-panel">
          <div style="font-weight:600;margin-bottom:8px;">${th("Most Active Feeds")}</div>
          ${feedTable(stats.topFeeds)}
        </div>

        ${
          stats.errorFeeds.length > 0
            ? `<div class="card-panel">
                <div style="font-weight:600;margin-bottom:8px;color:var(--danger);">Feeds With Fetch Errors (${stats.errorFeeds.length})</div>
                ${feedTable(stats.errorFeeds, true)}
              </div>`
            : ''
        }

        <div class="card-panel">
          <div style="font-weight:600;margin-bottom:8px;">Inactive Feeds (&gt; ${settings.inactiveFeedDays} days)</div>
          ${feedTable(stats.inactiveList)}
        </div>
      </div>
    </div>
  `;

  container.querySelector('#stats-prune-btn')?.addEventListener('click', () => cb.onPruneCache(true));
  container.querySelector('#stats-backup-btn')?.addEventListener('click', () => cb.onCreateBackup());
  container.querySelectorAll<HTMLButtonElement>('[data-stat-feed]').forEach((btn) => {
    btn.addEventListener('click', () => cb.onSelectFeed(Number(btn.dataset.statFeed)));
  });
}
