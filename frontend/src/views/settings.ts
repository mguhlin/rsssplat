import { api } from '../bridge';
import { th,t } from '../i18n';
import type { Settings, CloudSyncInfo } from '../types';
import { escapeHtml } from '../format';

export interface SettingsCallbacks {
 onChooseCloudSync:(create:boolean)=>Promise<void>;
 onCloudSync:()=>Promise<void>;
 onDisconnectCloudSync:()=>Promise<void>;
 onContinueReading:()=>Promise<void>;
  onSaveSettings: (cfg: Settings) => Promise<void>;
  onImportOPML: () => Promise<void>;
  onExportOPML: () => Promise<void>;
  onDeleteAllFeeds: () => Promise<void>;
  onImportRules: () => Promise<void>;
  onExportRules: () => Promise<void>;
  onDeleteAllRules: () => Promise<void>;
  onImportFirefoxBookmarks: () => Promise<void>;
  onImportLocale: () => Promise<void>;
  onExportLocaleTemplate: () => Promise<void>;
  onCreateBackup: () => Promise<void>;
  onPruneCache: (clearAll: boolean) => Promise<void>;
  onEraseAllLocalData: () => Promise<void>;
}

const FONT_FAMILIES = [
  `-apple-system, BlinkMacSystemFont, "Segoe UI", "Roboto", "Oxygen", "Ubuntu", "Cantarell", "Helvetica Neue", sans-serif`,
  `Georgia, "Times New Roman", Times, serif`,
  `"Segoe UI", Tahoma, Geneva, Verdana, sans-serif`,
  `ui-monospace, SFMono-Regular, Menlo, Consolas, monospace`,
];

const WIDTH_OPTIONS = ['default', '700px', '800px', '900px', '950px', '1100px', '1280px', '100%'];

export function renderSettingsView(container: HTMLElement, cfg: Settings, cb: SettingsCallbacks, languages: {code: string; name: string}[] = [], cloud?:CloudSyncInfo): void {
  const numOpts = (vals: number[], current: number) =>
    vals.map((v) => `<option value="${v}" ${v === current ? 'selected' : ''}>${v}</option>`).join('');

  const pctOpts = (vals: number[], current: number) =>
    vals.map((v) => `<option value="${v}" ${v === current ? 'selected' : ''}>${v}%</option>`).join('');

  const widthSelect = (viewKey: string) => {
    const cur = cfg.articleWidths[viewKey] || 'default';
    return `<label>View ${viewKey}: <select class="form-select" data-width-view="${viewKey}">
      ${WIDTH_OPTIONS.map((w) => `<option value="${w}" ${w === cur ? 'selected' : ''}>${w}</option>`).join('')}
    </select></label>`;
  };

  container.innerHTML = `
    <div class="page-scroll">
      <div class="page-inner">
        <section class="settings-group">
          <h2 class="section-heading">${th("Shared file sync (optional)")}</h2>
          <p class="settings-note">${th("Off by default. Choose the same writable JSON file in a Google Drive or Dropbox synced folder, or an Android document provider. Sync shares subscriptions, article headers, read state, stars and reading position. Article text and media stay local. Provider delivery may take time.")}</p>
          <p class="settings-note">${th("Update every device to v0.3.14 or newer before syncing. Offline read/unread conflicts keep the story unread. After receiving that state, reading it clears the reminder. Old apps cannot use the upgraded sync file.")}</p>
          <p role="status">${escapeHtml(tCloud(cloud))}</p>
          <div class="settings-controls">
            <button class="btn" type="button" id="choose-cloud-file">${th("Choose sync file")}</button>
            <button class="btn" type="button" id="create-cloud-file">${th("Create sync file")}</button>
            ${cloud?.enabled ? `<button class="btn" type="button" id="cloud-sync-now">${th("Sync now")}</button><button class="btn" type="button" id="cloud-disconnect">${th("Disconnect sync")}</button>` : ''}
            ${cloud?.enabled && cloud.lastTitle ? `<button class="btn" type="button" id="cloud-continue">${th("Continue reading")}: ${escapeHtml(cloud.lastTitle)}</button>` : ''}
          </div>
          <p class="settings-note">${th("Sync is not required. Disconnecting keeps local data. Feed removals, tags, rules and app-specific settings stay local. Keep the shared file private; it contains feed and article addresses and reading state.")}</p>
        </section>
        <section class="settings-group">
          <h2 class="section-heading">${th("Subscriptions, Rules & Local Storage")}</h2>
          <div class="settings-row">
            <div class="settings-label">${th("Subscriptions")}</div>
            <div class="settings-controls">
              <button type="button" class="btn btn-wide" id="btn-import-opml">${th("Import OPML Subscriptions")}</button>
              <button type="button" class="btn btn-wide" id="btn-export-opml">${th("Export OPML Subscriptions")}</button>
              <button type="button" class="btn btn-wide" id="btn-delete-feeds">${th("Clear All Feeds & Folders")}</button>
            </div>
          </div>
          <div class="settings-row">
            <div class="settings-label">${th("Automation Rules")}</div>
            <div class="settings-controls">
              <button type="button" class="btn btn-wide" id="btn-import-rules">${th("Import Rules (JSON)")}</button>
              <button type="button" class="btn btn-wide" id="btn-export-rules">${th("Export Rules (JSON)")}</button>
              <button type="button" class="btn btn-wide" id="btn-delete-rules">${th("Clear All Rules")}</button>
            </div>
          </div>
          <div class="settings-row">
            <div class="settings-label">${th("Bookmarks & Local Reset")}</div>
            <div class="settings-controls">
              <button type="button" class="btn btn-wide" id="btn-import-firefox">${th("Import Browser Bookmarks (HTML)")}</button>
              <button type="button" class="btn" id="btn-backup-now">${th("Save Database Snapshot")}</button>
              <button type="button" class="btn btn-danger" id="btn-erase-all">${th("Erase All Local Data")}</button>
            </div>
          </div>
          <div class="settings-row">
            <div></div>
            <div class="settings-note">
              ${th("Erase clears the database, cached images, backups and logs. Exported copies remain outside this app; deletion does not guarantee forensic erasure.")}
            </div>
          </div>
        </section>

        <section class="settings-group">
          <h2 class="section-heading">${th("Reader Preferences")}</h2>

          <div class="settings-row">
            <label class="settings-label" for="set-theme">${th("Color theme")}</label>
            <div class="settings-controls">
              <select class="form-select" id="set-theme">
                <option value="light" ${cfg.theme === 'light' ? 'selected' : ''}>${th("Light")}</option>
                <option value="dark" ${cfg.theme === 'dark' ? 'selected' : ''}>${th("Dark")}</option>
              </select>
            </div>
          </div>

          <div class="settings-row"><span class="settings-label">RSSSplat</span><div class="settings-controls"><button type="button" class="btn" id="about-developer">${th("About the Developer")}</button><button type="button" class="btn" id="buy-coffee">${th("Buy Me a Coffee")}</button></div></div>
          <div class="settings-row">
            <label class="settings-label" for="set-locale">${th("Interface language")}</label>
            <div class="settings-controls">
              <select class="form-select" id="set-locale">
                ${languages.map(l => `<option value="${escapeHtml(l.code)}" ${cfg.locale === l.code ? 'selected' : ''}>${escapeHtml(l.name)}</option>`).join('')}
                <option value="custom" ${cfg.locale === 'custom' ? 'selected' : ''}>${th("Custom Imported Locale")}</option>
              </select>
              <button type="button" class="btn" id="btn-import-locale">${th("Load Locale File")}</button>
              <button type="button" class="btn" id="btn-locale-template">${th("Download Locale Template")}</button>
            </div>
          </div>

          <div class="settings-row">
            <label class="settings-label" for="set-timeout">${th("Request timeout per feed")}</label>
            <div class="settings-controls">
              <select class="form-select" id="set-timeout">${numOpts([10, 15, 20, 25, 30, 45, 60], cfg.feedTimeoutSeconds)}</select>
              <span>${th("seconds")}</span>
            </div>
          </div>

          <div class="settings-row">
            <label class="settings-label" for="set-interval">${th("Background refresh interval")}</label>
            <div class="settings-controls">
              <select class="form-select" id="set-interval">${numOpts([5, 10, 15, 30, 60, 120, 240], cfg.scanIntervalMinutes)}</select>
              <span>${th("minutes")}</span>
            </div>
          </div>

          <div class="settings-row">
            <label class="settings-label" for="set-threads">${th("Concurrent sync workers")}</label>
            <div class="settings-controls">
              <select class="form-select" id="set-threads">${numOpts([1, 2, 4, 6, 8, 12], cfg.feedUpdateThreads)}</select>
            </div>
          </div>

          <div class="settings-row">
            <label class="settings-label" for="set-maxentries">${th("Saved articles per feed")}</label>
            <div class="settings-controls">
              <select class="form-select" id="set-maxentries">${numOpts([20, 50, 100, 250, 500, 1000], cfg.maxEntriesPerFeed)}</select>
              <span class="settings-note">${th("Starred articles are always preserved.")}</span>
            </div>
          </div>

          <div class="settings-row">
            <label class="settings-label" for="set-inactive">${th("Flag feeds as inactive after")}</label>
            <div class="settings-controls">
              <select class="form-select" id="set-inactive">${numOpts([30, 60, 90, 180, 365], cfg.inactiveFeedDays)}</select>
              <span>${th("days")}</span>
            </div>
          </div>

          <div class="settings-row">
            <label class="settings-label" for="set-datefmt">${th("Timestamp format")}</label>
            <div class="settings-controls">
              <select class="form-select" id="set-datefmt">
                <option value="full" ${cfg.dateFormat === 'full' ? 'selected' : ''}>${th("Fri Nov 27 2026 12:12:56")}</option>
                <option value="iso" ${cfg.dateFormat === 'iso' ? 'selected' : ''}>${th("2026-11-27 12:12:56 (ISO)")}</option>
                <option value="us" ${cfg.dateFormat === 'us' ? 'selected' : ''}>${th("11/27/2026 12:12:56 (US)")}</option>
                <option value="eu" ${cfg.dateFormat === 'eu' ? 'selected' : ''}>${th("27.11.2026 12:12:56 (EU)")}</option>
              </select>
            </div>
          </div>

          <div class="settings-row">
            <label class="settings-label" for="set-title-size">${th("Headline scale")}</label>
            <div class="settings-controls">
              <select class="form-select" id="set-title-size">${pctOpts([85, 90, 100, 110, 120, 135, 150], cfg.articleTitleFontSize)}</select>
            </div>
          </div>

          <div class="settings-row">
            <label class="settings-label" for="set-body-size">${th("Reading text scale")}</label>
            <div class="settings-controls">
              <select class="form-select" id="set-body-size">${pctOpts([85, 95, 100, 110, 120, 135, 150], cfg.articleBodyFontSize)}</select>
            </div>
          </div>

          <div class="settings-row">
            <label class="settings-label" for="set-line-height">${th("Reading line spacing")}</label>
            <div class="settings-controls">
              <select class="form-select" id="set-line-height">
                ${[1.25, 1.35, 1.45, 1.6, 1.75, 1.9]
                  .map(
                    (lh) =>
                      `<option value="${lh}" ${Math.abs(lh - cfg.articleBodyLineHeight) < 0.02 ? 'selected' : ''}>${lh}${lh === 1.45 ? ' (recommended)' : ''}</option>`,
                  )
                  .join('')}
              </select>
            </div>
          </div>

          <div class="settings-row">
            <label class="settings-label" for="set-font-family">${th("Reading typeface")}</label>
            <div class="settings-controls">
              <select class="form-select" id="set-font-family" style="max-width:520px">
                ${FONT_FAMILIES.map((ff) => `<option value="${escapeHtml(ff)}" ${ff === cfg.articleFontFamily ? 'selected' : ''}>${escapeHtml(ff)}</option>`).join('')}
              </select>
            </div>
          </div>

          <div class="settings-row">
            <div class="settings-label">${th("Reading column width")}</div>
            <div class="settings-controls">
              ${['1', '2', '3', '4', '5', '6'].map(widthSelect).join('')}
            </div>
          </div>

          <div class="settings-row">
            <label class="settings-label" for="set-card-height">${th("Grid card height")}</label>
            <div class="settings-controls">
              <select class="form-select" id="set-card-height">
                ${[320, 380, 450, 520, 600].map((h) => `<option value="${h}" ${h === cfg.articleCardHeight ? 'selected' : ''}>${h} px</option>`).join('')}
              </select>
            </div>
          </div>

          <div class="settings-row">
            <label class="settings-label" for="set-mark-read">${th("Auto-mark read behavior")}</label>
            <div class="settings-controls">
              <select class="form-select" id="set-mark-read">
                <option value="auto_view" ${cfg.markReadMode === 'auto_view' ? 'selected' : ''}>${th("When an article is opened")}</option>
                <option value="auto_title" ${cfg.markReadMode === 'auto_title' ? 'selected' : ''}>${th("When listed or opened")}</option>
                <option value="manual" ${cfg.markReadMode === 'manual' ? 'selected' : ''}>${th("Manual toggle only")}</option>
              </select>
            </div>
          </div>

          <div class="settings-row">
            <label class="settings-label" for="set-confirm-read">${th("Prompt before marking all read")}</label>
            <div class="settings-controls">
              <select class="form-select" id="set-confirm-read">
                <option value="all_items" ${cfg.confirmMarkRead === 'all_items' ? 'selected' : ''}>${th("Only in All Items view")}</option>
                <option value="always" ${cfg.confirmMarkRead === 'always' ? 'selected' : ''}>${th("Always ask")}</option>
                <option value="never" ${cfg.confirmMarkRead === 'never' ? 'selected' : ''}>${th("Never ask")}</option>
              </select>
            </div>
          </div>

          <div class="settings-row">
            <label class="settings-label" for="set-favicon-provider">${th("Site icon source")}</label>
            <div class="settings-controls">
              <select class="form-select" id="set-favicon-provider">
                <option value="direct" ${cfg.faviconProvider === 'direct' ? 'selected' : ''}>${th("Direct from feed / site (most private)")}</option>
                <option value="duckduckgo" ${cfg.faviconProvider === 'duckduckgo' ? 'selected' : ''}>${th("DuckDuckGo (sends subscribed domains to DuckDuckGo)")}</option>
                <option value="google" ${cfg.faviconProvider === 'google' ? 'selected' : ''}>${th("Google (sends subscribed domains to Google)")}</option>
                <option value="none" ${cfg.faviconProvider === 'none' ? 'selected' : ''}>${th("Disabled")}</option>
              </select>
              <span class="settings-note">${th("Direct fetches only from sites you subscribe to. Third-party providers receive subscribed hostnames.")}</span>
            </div>
          </div>

          <div class="settings-row">
            <div class="settings-label">${th("Quick-tag hotkeys")}</div>
            <div class="settings-controls">
              ${[0, 1, 2, 3, 4]
                .map(
                  (i) =>
                    `<label>Alt+${i + 1} = <input type="text" class="form-input" style="width:92px" data-tag-shortcut="${i}" value="${escapeHtml(cfg.tagShortcuts[i] || '')}" /></label>`,
                )
                .join('')}
            </div>
          </div>

          <div class="settings-row">
            <div class="settings-label">${th("Strip HTML elements")}</div>
            <div class="settings-controls">
              <label><input type="checkbox" checked disabled /> script</label>
              <label><input type="checkbox" checked disabled /> object</label>
              <label><input type="checkbox" checked disabled /> applet</label>
              <label><input type="checkbox" id="chk-rm-iframe" ${cfg.removeTags['iframe'] ? 'checked' : ''} /> iframe</label>
              <label><input type="checkbox" id="chk-rm-embed" ${cfg.removeTags['embed'] ? 'checked' : ''} /> embed</label>
            </div>
          </div>

          <div class="settings-row">
            <label class="settings-label" for="chk-cache-images">${th("Cache article images locally for offline reading")}</label>
            <div class="settings-controls">
              <input type="checkbox" id="chk-cache-images" ${cfg.cacheImagesOffline ? 'checked' : ''} />
              <label>${th("Cache budget:")} <select class="form-select" id="set-cache-mb">${numOpts([100, 250, 500, 1000, 2000, 4096], cfg.mediaCacheMaxMb)}</select> MB</label>
              <button type="button" class="btn" id="btn-prune-cache">${th("Prune Unpinned Cache")}</button>
            </div>
          </div>

          ${checkboxRow('chk-hide-read', 'Hide read articles by default', cfg.hideReadArticles)}
          ${checkboxRow('chk-disable-scan', 'Pause automatic background sync', cfg.disableAutoScan)}
          ${checkboxRow('chk-refresh-wifi', 'Automatic refresh on Wi-Fi only (unmetered)', cfg.autoRefreshWifiOnly, 'Runs while RSSSplat is open, including when minimized. Unknown or metered connections wait. Manual refresh uses your current connection.')}
          ${checkboxRow('chk-no-first', 'Wait for click before opening first article in split views', cfg.doNotOpenFirstArticle)}
          ${checkboxRow('chk-refresh-open', 'Reload article list when switching to reader', cfg.refreshListOnOpen)}
          ${checkboxRow('chk-open-all', 'Start directly in All Items view', cfg.openAllItemsAtStart)}
          ${checkboxRow('chk-sound', 'Enable rule audio chimes', cfg.soundEnabled, 'Configure sound triggers inside Rules.')}
          ${checkboxRow('chk-notify', 'Enable rule alert toasts', cfg.notificationsEnabled, 'Configure alert triggers inside Rules.')}
          ${checkboxRow('chk-fav-nav', 'Show site icons in feed sidebar', cfg.useFaviconsNavigator)}
          ${checkboxRow('chk-fav-3panel', 'Show site icons in split-view article list', cfg.useFavicons3Panel)}
          ${checkboxRow('chk-fav-from', 'Show site icon beside article byline', cfg.useFaviconsFromLine)}
          ${checkboxRow('chk-math', 'Render math equations offline (KaTeX)', cfg.mathEnabled)}
          ${checkboxRow('chk-justify', 'Justify article body paragraphs', cfg.justifyText)}
          ${checkboxRow('chk-skip-opml', 'Skip duplicate URLs during OPML import', cfg.skipExistingOpml)}
          ${checkboxRow('chk-truncate', 'Keep headlines to a single line in compact list view', cfg.truncateLongTitles)}
        </section>
      </div>
    </div>
  `;

  // Wire import/export/destructive buttons
  container.querySelector('#about-developer')?.addEventListener('click', () => { void api.OpenExternalURL('https://splatworks.org/wiki/about-developer'); });
  container.querySelector('#buy-coffee')?.addEventListener('click', () => { void api.OpenExternalURL('https://buymeacoffee.com/drawsplat'); });
  container.querySelector('#choose-cloud-file')?.addEventListener('click',()=>cb.onChooseCloudSync(false));
  container.querySelector('#create-cloud-file')?.addEventListener('click',()=>cb.onChooseCloudSync(true));
  container.querySelector('#cloud-sync-now')?.addEventListener('click',()=>cb.onCloudSync());
  container.querySelector('#cloud-disconnect')?.addEventListener('click',()=>cb.onDisconnectCloudSync());
  container.querySelector('#cloud-continue')?.addEventListener('click',()=>cb.onContinueReading());
  container.querySelector('#btn-import-opml')?.addEventListener('click', () => cb.onImportOPML());
  container.querySelector('#btn-export-opml')?.addEventListener('click', () => cb.onExportOPML());
  container.querySelector('#btn-delete-feeds')?.addEventListener('click', () => cb.onDeleteAllFeeds());
  container.querySelector('#btn-import-rules')?.addEventListener('click', () => cb.onImportRules());
  container.querySelector('#btn-export-rules')?.addEventListener('click', () => cb.onExportRules());
  container.querySelector('#btn-delete-rules')?.addEventListener('click', () => cb.onDeleteAllRules());
  container.querySelector('#btn-import-firefox')?.addEventListener('click', () => cb.onImportFirefoxBookmarks());
  container.querySelector('#btn-import-locale')?.addEventListener('click', () => cb.onImportLocale());
  container.querySelector('#btn-locale-template')?.addEventListener('click', () => cb.onExportLocaleTemplate());
  container.querySelector('#btn-backup-now')?.addEventListener('click', () => cb.onCreateBackup());
  container.querySelector('#btn-prune-cache')?.addEventListener('click', () => cb.onPruneCache(true));
  container.querySelector('#btn-erase-all')?.addEventListener('click', () => cb.onEraseAllLocalData());

  const collectAndSave = () => {
    const val = (id: string) => (container.querySelector<HTMLInputElement | HTMLSelectElement>(`#${id}`)?.value ?? '');
    const chk = (id: string) => Boolean(container.querySelector<HTMLInputElement>(`#${id}`)?.checked);

    const widths: Record<string, string> = { ...cfg.articleWidths };
    container.querySelectorAll<HTMLSelectElement>('[data-width-view]').forEach((sel) => {
      widths[sel.dataset.widthView || '1'] = sel.value;
    });

    const shortcuts: [string, string, string, string, string] = ['', '', '', '', ''];
    container.querySelectorAll<HTMLInputElement>('[data-tag-shortcut]').forEach((inp) => {
      const idx = Number(inp.dataset.tagShortcut);
      if (idx >= 0 && idx < 5) shortcuts[idx] = inp.value.trim();
    });

    const next: Settings = {
      ...cfg,
      theme: val('set-theme') as Settings['theme'],
      locale: val('set-locale'),
      feedTimeoutSeconds: Number(val('set-timeout')),
      scanIntervalMinutes: Number(val('set-interval')),
      autoRefreshWifiOnly: chk('chk-refresh-wifi'),
      feedUpdateThreads: Number(val('set-threads')),
      maxEntriesPerFeed: Number(val('set-maxentries')),
      inactiveFeedDays: Number(val('set-inactive')),
      dateFormat: val('set-datefmt') as Settings['dateFormat'],
      articleTitleFontSize: Number(val('set-title-size')),
      articleBodyFontSize: Number(val('set-body-size')),
      articleBodyLineHeight: Number(val('set-line-height')),
      articleFontFamily: val('set-font-family'),
      articleWidths: widths,
      articleCardHeight: Number(val('set-card-height')),
      markReadMode: val('set-mark-read') as Settings['markReadMode'],
      confirmMarkRead: val('set-confirm-read') as Settings['confirmMarkRead'],
      faviconProvider: val('set-favicon-provider') as Settings['faviconProvider'],
      tagShortcuts: shortcuts,
      removeTags: {
        script: true,
        object: true,
        applet: true,
        iframe: chk('chk-rm-iframe'),
        embed: chk('chk-rm-embed'),
      },
      cacheImagesOffline: chk('chk-cache-images'),
      hideReadArticles: chk('chk-hide-read'),
      mediaCacheMaxMb: Number(val('set-cache-mb')),
      disableAutoScan: chk('chk-disable-scan'),
      doNotOpenFirstArticle: chk('chk-no-first'),
      refreshListOnOpen: chk('chk-refresh-open'),
      openAllItemsAtStart: chk('chk-open-all'),
      soundEnabled: chk('chk-sound'),
      notificationsEnabled: chk('chk-notify'),
      useFaviconsNavigator: chk('chk-fav-nav'),
      useFavicons3Panel: chk('chk-fav-3panel'),
      useFaviconsFromLine: chk('chk-fav-from'),
      mathEnabled: chk('chk-math'),
      justifyText: chk('chk-justify'),
      skipExistingOpml: chk('chk-skip-opml'),
      truncateLongTitles: chk('chk-truncate'),
    };
    void cb.onSaveSettings(next);
  };

  container.querySelectorAll('select, input[type="checkbox"]').forEach((el) => {
    el.addEventListener('change', collectAndSave);
  });
  container.querySelectorAll<HTMLInputElement>('[data-tag-shortcut]').forEach((el) => {
    el.addEventListener('change', collectAndSave);
  });
}

function checkboxRow(id: string, label: string, checked: boolean, note?: string): string {
  return `
    <div class="settings-row">
      <label class="settings-label" for="${id}">${th(label)}</label>
      <div class="settings-controls">
        <input type="checkbox" id="${id}" ${checked ? 'checked' : ''} />
        ${note ? `<span class="settings-note">${th(note)}</span>` : ''}
      </div>
    </div>
  `;
}

function tCloud(cloud?:CloudSyncInfo):string { return cloud?.enabled ? `${cloud.fileName} · ${t(cloud.status)}` : t('Off'); }
