import { th } from '../i18n';
import type { Feed, Folder, Rule, RuleAction, RuleCondition } from '../types';
import { escapeHtml } from '../format';
import { mountAccessibleModal } from '../modal';

export interface RulesCallbacks {
  onSaveRule: (rule: Rule) => Promise<void>;
  onDeleteRule: (id: number) => Promise<void>;
  onRunRulesNow: () => Promise<void>;
  onImportRules: () => Promise<void>;
  onExportRules: () => Promise<void>;
}

export function renderRulesView(
  container: HTMLElement,
  rules: Rule[],
  feeds: Feed[],
  folders: Folder[],
  cb: RulesCallbacks,
): void {
  const rows =
    rules.length === 0
      ? `<div class="card-panel" style="color:var(--text-muted)">${th("No rules configured yet. Create a rule to automatically tag, star, mark read, hide, or alert on matching articles.")}</div>`
      : rules
          .map(
            (r) => `
          <div class="card-panel" style="display:flex;justify-content:space-between;align-items:flex-start;gap:12px;">
            <div>
              <div style="font-weight:600;font-size:14px;display:flex;align-items:center;gap:8px;">
                <input type="checkbox" data-toggle-rule="${r.id}" ${r.enabled ? 'checked' : ''} aria-label="Enable rule ${escapeHtml(r.name)}" />
                <span>${escapeHtml(r.name)}</span>
                <span class="settings-note">(${r.matchMode === 'any' ? 'Match ANY' : 'Match ALL'})</span>
              </div>
              <div class="settings-note" style="margin-top:6px;">
                <strong>${th("If:")}</strong> ${r.conditions.map((c) => `${escapeHtml(c.field)} ${escapeHtml(c.operator)} "${escapeHtml(c.value)}"`).join(r.matchMode === 'any' ? ' OR ' : ' AND ')}
              </div>
              <div class="settings-note" style="margin-top:3px;">
                <strong>${th("Then:")}</strong> ${r.actions.map((a) => `${escapeHtml(a.type)}${a.value ? ` (${escapeHtml(a.value)})` : ''}`).join(', ')}
              </div>
            </div>
            <div style="display:flex;gap:6px;flex-shrink:0;">
              <button type="button" class="btn" data-edit-rule="${r.id}">${th("Edit")}</button>
              <button type="button" class="btn btn-danger" data-del-rule="${r.id}">${th("Delete")}</button>
            </div>
          </div>
        `,
          )
          .join('');

  container.innerHTML = `
    <div class="page-scroll">
      <div class="page-inner">
        <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:16px;flex-wrap:wrap;gap:8px;">
          <h2 class="section-heading" style="margin:0;border:none;padding:0;">${th("Rules")}</h2>
          <div style="display:flex;gap:8px;flex-wrap:wrap;">
            <button type="button" class="btn btn-primary" id="btn-new-rule">${th("+ Add Rule")}</button>
            <button type="button" class="btn" id="btn-run-rules">${th("Run Rules on Existing Articles")}</button>
            <button type="button" class="btn" id="btn-rules-import">${th("Import JSON")}</button>
            <button type="button" class="btn" id="btn-rules-export">${th("Export JSON")}</button>
          </div>
        </div>
        ${rows}
      </div>
    </div>
  `;

  container.querySelector('#btn-new-rule')?.addEventListener('click', () =>
    openRuleEditor(null, feeds, folders, cb.onSaveRule),
  );
  container.querySelector('#btn-run-rules')?.addEventListener('click', () => cb.onRunRulesNow());
  container.querySelector('#btn-rules-import')?.addEventListener('click', () => cb.onImportRules());
  container.querySelector('#btn-rules-export')?.addEventListener('click', () => cb.onExportRules());

  container.querySelectorAll<HTMLInputElement>('[data-toggle-rule]').forEach((chk) => {
    chk.addEventListener('change', () => {
      const rule = rules.find((r) => r.id === Number(chk.dataset.toggleRule));
      if (rule) void cb.onSaveRule({ ...rule, enabled: chk.checked });
    });
  });

  container.querySelectorAll<HTMLButtonElement>('[data-edit-rule]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const rule = rules.find((r) => r.id === Number(btn.dataset.editRule));
      if (rule) openRuleEditor(rule, feeds, folders, cb.onSaveRule);
    });
  });

  container.querySelectorAll<HTMLButtonElement>('[data-del-rule]').forEach((btn) => {
    btn.addEventListener('click', () => void cb.onDeleteRule(Number(btn.dataset.delRule)));
  });
}

function openRuleEditor(
  existing: Rule | null,
  feeds: Feed[],
  folders: Folder[],
  onSave: (rule: Rule) => Promise<void>,
): void {
  const draft: Rule = existing
    ? JSON.parse(JSON.stringify(existing))
    : {
        id: 0,
        name: '',
        enabled: true,
        priority: 0,
        matchMode: 'all',
        conditions: [{ field: 'title', operator: 'contains', value: '', caseSensitive: false }],
        actions: [{ type: 'add_tag', value: '' }],
        createdAt: 0,
      };

  const backdrop = document.createElement('div');
  backdrop.className = 'modal-backdrop';

  const close = mountAccessibleModal(backdrop, '#rule-name');
  backdrop.addEventListener('click', (e) => {
    if (e.target === backdrop) close();
  });

  const renderForm = () => {
    const condHtml = draft.conditions
      .map(
        (c, idx) => `
      <div style="display:flex;gap:6px;align-items:center;flex-wrap:wrap;" data-cond-row="${idx}">
        <select class="form-select" data-cfield="${idx}">
          ${(['title', 'content', 'author', 'url', 'feed_id', 'folder_id'] as RuleCondition['field'][])
            .map((f) => `<option value="${f}" ${c.field === f ? 'selected' : ''}>${f}</option>`)
            .join('')}
        </select>
        <select class="form-select" data-cop="${idx}">
          ${(['contains', 'not_contains', 'equals', 'regex'] as RuleCondition['operator'][])
            .map((op) => `<option value="${op}" ${c.operator === op ? 'selected' : ''}>${op}</option>`)
            .join('')}
        </select>
        ${
          c.field === 'feed_id'
            ? `<select class="form-select" style="flex:1" data-cval="${idx}">
                ${feeds.map((fd) => `<option value="${fd.id}" ${String(fd.id) === c.value ? 'selected' : ''}>${escapeHtml(fd.title)}</option>`).join('')}
              </select>`
            : c.field === 'folder_id'
              ? `<select class="form-select" style="flex:1" data-cval="${idx}">
                  ${folders.map((fl) => `<option value="${fl.id}" ${String(fl.id) === c.value ? 'selected' : ''}>${escapeHtml(fl.name)}</option>`).join('')}
                </select>`
              : `<input type="text" class="form-input-boxed" style="flex:1" data-cval="${idx}" value="${escapeHtml(c.value)}" placeholder="${th("Match text or regex")}" />`
        }
        ${draft.conditions.length > 1 ? `<button type="button" class="btn" data-rm-cond="${idx}">&times;</button>` : ''}
      </div>
    `,
      )
      .join('');

    const actHtml = draft.actions
      .map(
        (a, idx) => `
      <div style="display:flex;gap:6px;align-items:center;" data-act-row="${idx}">
        <select class="form-select" data-atype="${idx}">
          ${(['add_tag', 'star', 'mark_read', 'delete', 'notify', 'sound'] as RuleAction['type'][])
            .map((t) => `<option value="${t}" ${a.type === t ? 'selected' : ''}>${t}</option>`)
            .join('')}
        </select>
        ${
          a.type === 'add_tag'
            ? `<input type="text" class="form-input-boxed" style="flex:1" data-aval="${idx}" value="${escapeHtml(a.value)}" placeholder="${th("Tag name")}" />`
            : `<span class="settings-note" style="flex:1">${th("Applies automatically when matched")}</span>`
        }
        ${draft.actions.length > 1 ? `<button type="button" class="btn" data-rm-act="${idx}">&times;</button>` : ''}
      </div>
    `,
      )
      .join('');

    backdrop.innerHTML = `
      <div class="modal-card modal-wide" role="dialog" aria-modal="true">
        <div class="modal-header">
          <span>${existing ? 'Edit Rule' : 'New Rule'}</span>
          <button type="button" class="btn" id="rule-cancel-x">&times;</button>
        </div>
        <div class="modal-body">
          <div class="field-group">
            <label for="rule-name">${th("Rule Name")}</label>
            <input type="text" id="rule-name" class="form-input-boxed" value="${escapeHtml(draft.name)}" placeholder="${th("e.g. Highlight Education AI Posts")}" />
          </div>
          <div style="display:flex;gap:16px;align-items:center;">
            <label><input type="checkbox" id="rule-enabled" ${draft.enabled ? 'checked' : ''} /> ${th("Enabled")}</label>
            <label>Match mode:
              <select class="form-select" id="rule-mode">
                <option value="all" ${draft.matchMode === 'all' ? 'selected' : ''}>${th("Match ALL conditions")}</option>
                <option value="any" ${draft.matchMode === 'any' ? 'selected' : ''}>${th("Match ANY condition")}</option>
              </select>
            </label>
          </div>
          <div class="field-group">
            <label>${th("Conditions")}</label>
            ${condHtml}
            <div><button type="button" class="btn" id="btn-add-cond">${th("+ Add Condition")}</button></div>
          </div>
          <div class="field-group">
            <label>${th("Actions")}</label>
            ${actHtml}
            <div><button type="button" class="btn" id="btn-add-act">${th("+ Add Action")}</button></div>
          </div>
          <div id="rule-err" style="color:var(--danger);font-size:12px;"></div>
        </div>
        <div class="modal-footer">
          <button type="button" class="btn" id="rule-cancel">${th("Cancel")}</button>
          <button type="button" class="btn btn-primary" id="rule-save">${th("Save Rule")}</button>
        </div>
      </div>
    `;

    const syncDraftFromDom = () => {
      draft.name = backdrop.querySelector<HTMLInputElement>('#rule-name')?.value.trim() || '';
      draft.enabled = Boolean(backdrop.querySelector<HTMLInputElement>('#rule-enabled')?.checked);
      draft.matchMode = (backdrop.querySelector<HTMLSelectElement>('#rule-mode')?.value || 'all') as 'all' | 'any';
      draft.conditions.forEach((c, idx) => {
        c.field = (backdrop.querySelector<HTMLSelectElement>(`[data-cfield="${idx}"]`)?.value || 'title') as RuleCondition['field'];
        c.operator = (backdrop.querySelector<HTMLSelectElement>(`[data-cop="${idx}"]`)?.value || 'contains') as RuleCondition['operator'];
        c.value = backdrop.querySelector<HTMLInputElement | HTMLSelectElement>(`[data-cval="${idx}"]`)?.value || '';
      });
      draft.actions.forEach((a, idx) => {
        a.type = (backdrop.querySelector<HTMLSelectElement>(`[data-atype="${idx}"]`)?.value || 'star') as RuleAction['type'];
        a.value = backdrop.querySelector<HTMLInputElement>(`[data-aval="${idx}"]`)?.value.trim() || '';
      });
    };

    backdrop.querySelectorAll<HTMLSelectElement>('[data-cfield], [data-atype]').forEach((sel) => {
      sel.addEventListener('change', () => {
        syncDraftFromDom();
        renderForm();
      });
    });

    backdrop.querySelector('#btn-add-cond')?.addEventListener('click', () => {
      syncDraftFromDom();
      draft.conditions.push({ field: 'title', operator: 'contains', value: '', caseSensitive: false });
      renderForm();
    });
    backdrop.querySelector('#btn-add-act')?.addEventListener('click', () => {
      syncDraftFromDom();
      draft.actions.push({ type: 'star', value: '' });
      renderForm();
    });
    backdrop.querySelectorAll<HTMLButtonElement>('[data-rm-cond]').forEach((b) => {
      b.addEventListener('click', () => {
        syncDraftFromDom();
        draft.conditions.splice(Number(b.dataset.rmCond), 1);
        renderForm();
      });
    });
    backdrop.querySelectorAll<HTMLButtonElement>('[data-rm-act]').forEach((b) => {
      b.addEventListener('click', () => {
        syncDraftFromDom();
        draft.actions.splice(Number(b.dataset.rmAct), 1);
        renderForm();
      });
    });

    backdrop.querySelector('#rule-cancel')?.addEventListener('click', close);
    backdrop.querySelector('#rule-cancel-x')?.addEventListener('click', close);
    backdrop.querySelector('#rule-save')?.addEventListener('click', async () => {
      syncDraftFromDom();
      try {
        await onSave(draft);
        close();
      } catch (err) {
        const errEl = backdrop.querySelector('#rule-err');
        if (errEl) errEl.textContent = String(err);
      }
    });
  };

  renderForm();
  backdrop.querySelector<HTMLInputElement>('#rule-name')?.focus();
}
