// Original crisp vector icons for RSSsplat (SplatWorks purple-splat visual language).

export const icons = {
  brandLogo: `<svg viewBox="0 0 128 128" width="108" height="108" aria-hidden="true">
    <defs>
      <radialGradient id="splatBody" cx="38%" cy="32%" r="68%">
        <stop offset="0%" stop-color="#b44cff"/>
        <stop offset="52%" stop-color="#7c3aed"/>
        <stop offset="100%" stop-color="#5a22b5"/>
      </radialGradient>
      <linearGradient id="splatGloss" x1="0" y1="0" x2="0" y2="1">
        <stop offset="0%" stop-color="#ffffff" stop-opacity="0.78"/>
        <stop offset="100%" stop-color="#ffffff" stop-opacity="0"/>
      </linearGradient>
      <filter id="splatShadow" x="-15%" y="-15%" width="130%" height="135%">
        <feDropShadow dx="0" dy="6" stdDeviation="5" flood-color="#4c1d95" flood-opacity="0.28"/>
      </filter>
    </defs>
    <g filter="url(#splatShadow)">
      <!-- Glossy paint splat silhouette inspired by SplatWorks -->
      <path d="M64 10c7 0 12 6 10 15-1 5 0 11 4 13 5 2 10-7 16-6 6 1 9 8 5 14-3 5-1 10 5 11 9 1 18 4 18 12 0 9-9 13-19 11-6-1-10 2-9 7 2 7 7 13 2 18-5 5-13 3-17-4-3-6-9-6-11 0-3 9-8 17-16 17-9 0-12-9-10-18 1-5-3-9-8-7-8 3-17 1-20-6-3-7 3-14 11-16 6-2 7-7 2-11-7-6-14-12-10-20 4-7 13-6 19 0 5 5 10 3 10-3 0-9 5-19 14-20z" fill="url(#splatBody)" stroke="#4c1d95" stroke-width="2.2" stroke-linejoin="round"/>
      <!-- Flying paint droplets -->
      <ellipse cx="101" cy="24" rx="7" ry="5.5" transform="rotate(-32 101 24)" fill="url(#splatBody)" stroke="#4c1d95" stroke-width="1.6"/>
      <ellipse cx="22" cy="94" rx="5.5" ry="4" transform="rotate(-24 22 94)" fill="url(#splatBody)" stroke="#4c1d95" stroke-width="1.5"/>
      <circle cx="105" cy="95" r="4.5" fill="url(#splatBody)" stroke="#4c1d95" stroke-width="1.4"/>
      <!-- Specular gloss highlights -->
      <ellipse cx="62" cy="22" rx="4.5" ry="8" transform="rotate(-12 62 22)" fill="url(#splatGloss)"/>
      <ellipse cx="102" cy="65" rx="7" ry="3.5" transform="rotate(14 102 65)" fill="url(#splatGloss)"/>
      <ellipse cx="26" cy="40" rx="5" ry="2.8" transform="rotate(-36 26 40)" fill="url(#splatGloss)"/>
      <!-- Recessed glossy RSS medallion -->
      <circle cx="62" cy="66" r="27" fill="#5a22b5" stroke="#a855f7" stroke-width="2.5"/>
      <circle cx="62" cy="66" r="24" fill="url(#splatBody)"/>
      <ellipse cx="56" cy="49" rx="12" ry="5" fill="url(#splatGloss)"/>
      <!-- Crisp white RSS waves -->
      <circle cx="51" cy="76" r="4.6" fill="#ffffff"/>
      <path d="M48 63a17 17 0 0 1 17 17" fill="none" stroke="#ffffff" stroke-width="5.2" stroke-linecap="round"/>
      <path d="M48 52a28 28 0 0 1 28 28" fill="none" stroke="#ffffff" stroke-width="5.2" stroke-linecap="round"/>
    </g>
  </svg>`,

  headerLogo: `<svg viewBox="0 0 64 64" width="28" height="28" aria-hidden="true">
    <path d="M32 5c4 0 6 3 5 8-1 3 0 5 2 6 3 1 5-3 8-3 3 1 4 4 2 7-1 2 0 5 3 5 4 1 9 2 9 6 0 5-5 7-10 6-3-1-5 1-4 4 1 3 3 6 1 9-3 2-7 1-9-2-1-3-4-3-5 0-2 4-4 8-8 8-5 0-6-4-5-9 1-2-1-4-4-3-4 1-8 0-10-3-1-4 2-7 6-8 3-1 3-3 1-5-4-3-7-6-5-10 2-4 7-3 10 0 2 2 5 1 5-2 0-4 2-9 7-10z" fill="#7c3aed"/>
    <circle cx="31" cy="33" r="13" fill="#5a22b5"/>
    <circle cx="26" cy="38" r="2.5" fill="#ffffff"/>
    <path d="M24.5 31.5a8.5 8.5 0 0 1 8.5 8.5" fill="none" stroke="#ffffff" stroke-width="2.6" stroke-linecap="round"/>
    <path d="M24.5 26.5a13.5 13.5 0 0 1 13.5 13.5" fill="none" stroke="#ffffff" stroke-width="2.6" stroke-linecap="round"/>
  </svg>`,

  menu: `<svg viewBox="0 0 20 20" width="16" height="16" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M3 5h14M3 10h14M3 15h14" stroke-linecap="round"/></svg>`,
  refresh: `<svg viewBox="0 0 20 20" width="16" height="16" fill="none" stroke="currentColor" stroke-width="1.9"><path d="M16.2 10a6.2 6.2 0 1 1-1.6-4.2" stroke-linecap="round"/><path d="M16.5 3.5v3.8h-3.8" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
  addCircle: `<svg viewBox="0 0 20 20" width="16" height="16" fill="#2e9e4f"><circle cx="10" cy="10" r="8"/><path d="M10 6v8M6 10h8" stroke="#fff" stroke-width="2" stroke-linecap="round"/></svg>`,
  addFeed: `<svg viewBox="0 0 20 20" width="16" height="16"><rect x="2" y="2" width="14" height="14" rx="2.5" fill="#f97316"/><circle cx="6" cy="12.5" r="1.4" fill="#fff"/><path d="M5 8.5a5 5 0 0 1 5 5M5 5.5a8 8 0 0 1 8 8" fill="none" stroke="#fff" stroke-width="1.6" stroke-linecap="round"/><circle cx="15.5" cy="15.5" r="4" fill="#22c55e"/><path d="M15.5 13.5v4M13.5 15.5h4" stroke="#fff" stroke-width="1.5" stroke-linecap="round"/></svg>`,
  addFolder: `<svg viewBox="0 0 20 20" width="16" height="16"><path d="M2 5.5A1.5 1.5 0 0 1 3.5 4h4l1.6 1.8H16.5A1.5 1.5 0 0 1 18 7.3v7.2a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 2 14.5z" fill="#eab308" stroke="#ca8a04" stroke-width="1"/><circle cx="15.5" cy="15.5" r="4" fill="#22c55e"/><path d="M15.5 13.5v4M13.5 15.5h4" stroke="#fff" stroke-width="1.5" stroke-linecap="round"/></svg>`,
  markRead: `<svg viewBox="0 0 20 20" width="16" height="16"><circle cx="10" cy="10" r="8" fill="#65a30d"/><path d="M6.3 10.2l2.4 2.5 5-5.2" fill="none" stroke="#fff" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
  allItems: `<svg viewBox="0 0 20 20" width="15" height="15" fill="none" stroke="currentColor" stroke-width="1.5"><rect x="2.5" y="3.5" width="15" height="13" rx="1.5"/><path d="M5.5 7.5h9M5.5 10.5h9M5.5 13.5h6"/></svg>`,
  starOutline: `<svg viewBox="0 0 20 20" width="15" height="15" fill="none" stroke="currentColor" stroke-width="1.6"><path d="M10 2.5l2.3 4.7 5.2.7-3.8 3.6.9 5.2L10 14.2 5.4 16.7l.9-5.2-3.8-3.6 5.2-.7z" stroke-linejoin="round"/></svg>`,
  starFilled: `<svg viewBox="0 0 20 20" width="15" height="15" fill="#f59e0b" stroke="#d97706" stroke-width="1.2"><path d="M10 2.5l2.3 4.7 5.2.7-3.8 3.6.9 5.2L10 14.2 5.4 16.7l.9-5.2-3.8-3.6 5.2-.7z" stroke-linejoin="round"/></svg>`,
  rules: `<svg viewBox="0 0 20 20" width="15" height="15" fill="none" stroke="currentColor" stroke-width="1.6"><path d="M13.5 3.5a3.5 3.5 0 0 0-4.6 4.6L3.5 13.5a1.5 1.5 0 0 0 2.1 2.1l5.4-5.4a3.5 3.5 0 0 0 4.6-4.6l-2 2-1.8-1.8z" stroke-linejoin="round"/></svg>`,
  tags: `<svg viewBox="0 0 20 20" width="15" height="15" fill="none" stroke="currentColor" stroke-width="1.6"><path d="M3 10.5V4a1 1 0 0 1 1-1h6.5l6.5 6.5a1.4 1.4 0 0 1 0 2l-5.5 5.5a1.4 1.4 0 0 1-2 0z" stroke-linejoin="round"/><circle cx="7" cy="7" r="1.2" fill="currentColor"/></svg>`,
  stats: `<svg viewBox="0 0 20 20" width="15" height="15" fill="none" stroke="currentColor" stroke-width="1.6"><path d="M3 16.5h14"/><rect x="4.5" y="10" width="2.5" height="6.5" rx="0.5"/><rect x="8.8" y="6" width="2.5" height="10.5" rx="0.5"/><rect x="13" y="3.5" width="2.5" height="13" rx="0.5"/></svg>`,
  folderClosed: `<svg viewBox="0 0 20 20" width="15" height="15" fill="#eab308" stroke="#a16207" stroke-width="1"><path d="M2.5 5.5A1.5 1.5 0 0 1 4 4h3.8l1.6 1.8H16A1.5 1.5 0 0 1 17.5 7.3v7.2A1.5 1.5 0 0 1 16 16H4a1.5 1.5 0 0 1-1.5-1.5z"/></svg>`,
  feedDefault: `<svg viewBox="0 0 20 20" width="14" height="14"><circle cx="10" cy="10" r="8" fill="#94a3b8"/><path d="M8 6.5l5 3.5-5 3.5z" fill="#fff"/></svg>`,
  settings: `<svg viewBox="0 0 20 20" width="16" height="16" fill="none" stroke="currentColor" stroke-width="1.6"><circle cx="10" cy="10" r="2.8"/><path d="M10 2.5v2M10 15.5v2M2.5 10h2M15.5 10h2M4.7 4.7l1.4 1.4M13.9 13.9l1.4 1.4M15.3 4.7l-1.4 1.4M6.1 13.9l-1.4 1.4" stroke-linecap="round"/></svg>`,
  help: `<svg viewBox="0 0 20 20" width="16" height="16"><circle cx="10" cy="10" r="8" fill="currentColor" opacity="0.85"/><path d="M8 7.8a2.1 2.1 0 1 1 2.9 1.9c-.7.3-.9.7-.9 1.5" fill="none" stroke="#fff" stroke-width="1.7" stroke-linecap="round"/><circle cx="10" cy="14" r="1" fill="#fff"/></svg>`,
  trash: `<svg viewBox="0 0 20 20" width="15" height="15" fill="none" stroke="currentColor" stroke-width="1.6"><path d="M4 6h12M8 6V4h4v2M6 6l.8 10.5a1 1 0 0 0 1 .9h4.4a1 1 0 0 0 1-.9L14 6" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
  circleRead: `<svg viewBox="0 0 20 20" width="14" height="14" fill="none" stroke="currentColor" stroke-width="1.7"><circle cx="10" cy="10" r="6"/></svg>`,
  circleUnread: `<svg viewBox="0 0 20 20" width="14" height="14" fill="#7c3aed" stroke="#7c3aed" stroke-width="1.7"><circle cx="10" cy="10" r="5.5"/></svg>`,
  externalLink: `<svg viewBox="0 0 20 20" width="14" height="14" fill="none" stroke="currentColor" stroke-width="1.7"><path d="M11 4h5v5M16 4l-7 7M14 11v4a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h4" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
  copyLink: `<svg viewBox="0 0 20 20" width="15" height="15" fill="none" stroke="currentColor" stroke-width="1.7"><path d="M8.5 11.5l3-3M7 13.5l-1.5 1.5a2.8 2.8 0 0 1-4-4L3 9.5M13 6.5L14.5 5a2.8 2.8 0 0 1 4 4L17 10.5" stroke-linecap="round" stroke-linejoin="round"/></svg>`,
  copyRich: `<svg viewBox="0 0 20 20" width="15" height="15" fill="none" stroke="currentColor" stroke-width="1.6"><rect x="7" y="7" width="9.5" height="10" rx="1.5"/><path d="M13 7V4.5A1.5 1.5 0 0 0 11.5 3h-7A1.5 1.5 0 0 0 3 4.5v7A1.5 1.5 0 0 0 4.5 13H7" stroke-linecap="round"/></svg>`,
  importOpml: `<svg viewBox="0 0 40 40" width="40" height="40"><rect x="4" y="4" width="32" height="32" rx="9" fill="#7c3aed"/><circle cx="20" cy="20" r="9.5" fill="none" stroke="#fff" stroke-width="3.2"/><circle cx="20" cy="20" r="3.5" fill="#FAA634"/></svg>`,
  welcomeFolder: `<svg viewBox="0 0 40 40" width="40" height="40"><path d="M4 11a3 3 0 0 1 3-3h9l3 3.5h14a3 3 0 0 1 3 3V30a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3z" fill="#FAA634" stroke="#df8c00" stroke-width="1.5"/><circle cx="31" cy="30" r="7" fill="#7c3aed"/><path d="M31 26.5v7M27.5 30h7" stroke="#fff" stroke-width="2.2" stroke-linecap="round"/></svg>`,
  welcomeFeed: `<svg viewBox="0 0 40 40" width="40" height="40"><rect x="5" y="5" width="30" height="30" rx="8" fill="#7c3aed"/><circle cx="13" cy="27" r="3" fill="#FAA634"/><path d="M11 19a10 10 0 0 1 10 10M11 12a17 17 0 0 1 17 17" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round"/></svg>`,
  welcomeSettings: `<svg viewBox="0 0 40 40" width="40" height="40"><circle cx="20" cy="20" r="14" fill="#d5c9ff"/><circle cx="20" cy="20" r="6" fill="#fff"/><path d="M20 4v5M20 31v5M4 20h5M31 20h5M8.5 8.5l3.5 3.5M28 28l3.5 3.5M31.5 8.5L28 12M12 28l-3.5 3.5" stroke="#6035d8" stroke-width="3.5" stroke-linecap="round"/></svg>`,
  welcomeHelp: `<svg viewBox="0 0 40 40" width="40" height="40"><circle cx="20" cy="20" r="16" fill="#a855f7"/><path d="M15.5 15a4.5 4.5 0 1 1 6.2 4.2c-1.4.6-1.7 1.3-1.7 2.8" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round"/><circle cx="20" cy="28" r="2" fill="#FAA634"/></svg>`,

  // 6 View Mode Toolbar Icons
  view1: `<svg viewBox="0 0 18 18" width="15" height="15" fill="none" stroke="currentColor" stroke-width="1.4"><rect x="2" y="2" width="14" height="14" rx="1"/><path d="M4.5 5.5h9M4.5 8.5h9M4.5 11.5h6"/></svg>`,
  view2: `<svg viewBox="0 0 18 18" width="15" height="15" fill="none" stroke="currentColor" stroke-width="1.4"><rect x="2" y="2" width="14" height="14" rx="1"/><path d="M4.5 5h9M4.5 7.7h9M4.5 10.3h9M4.5 13h9"/></svg>`,
  view3: `<svg viewBox="0 0 18 18" width="15" height="15" fill="none" stroke="currentColor" stroke-width="1.4"><rect x="2" y="2" width="14" height="14" rx="1"/><path d="M7.5 2v14M4 5.5h2M4 8.5h2M4 11.5h2M9.5 6h4.5M9.5 9h4.5"/></svg>`,
  view4: `<svg viewBox="0 0 18 18" width="15" height="15" fill="none" stroke="currentColor" stroke-width="1.4"><rect x="2" y="2" width="6" height="6" rx="1"/><rect x="10" y="2" width="6" height="6" rx="1"/><rect x="2" y="10" width="6" height="6" rx="1"/><rect x="10" y="10" width="6" height="6" rx="1"/></svg>`,
  view5: `<svg viewBox="0 0 18 18" width="15" height="15" fill="none" stroke="currentColor" stroke-width="1.4"><rect x="2" y="2" width="14" height="14" rx="1"/><rect x="4" y="4.5" width="4" height="4" fill="currentColor" opacity="0.25"/><path d="M10 5.5h4M10 8h4M4 11.5h10M4 13.8h7"/></svg>`,
  view6: `<svg viewBox="0 0 18 18" width="15" height="15" fill="none" stroke="currentColor" stroke-width="1.4"><rect x="2" y="2" width="14" height="14" rx="1"/><path d="M2 8.5h14M4.5 5h9M4.5 11.5h9M4.5 13.8h6"/></svg>`,
};
