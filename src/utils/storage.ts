import { SEARCH_ENGINES, SmartPrefs, TrackpadPrefs } from '../types';

const PREFS_KEY = 'smartweb_pro_prefs_v1';
const PIN_KEY = 'smartweb_special_code';
const TRACKPAD_KEY = 'smartweb_trackpad_prefs_v1';
const FB_BASE = 'https://smart-note-e5e60-default-rtdb.asia-southeast1.firebasedatabase.app';

export const DEFAULT_PREFS: SmartPrefs = {
  lang: 'en',
  home_th: 'base',
  home_tm: 'thin',
  home_bx: 'box',
  home_bt: 'fill',
  home_ly: 'bot',
  home_dr: 'c4',
  home_ts: 44,
  home_rd: 22,
  dock_ic: 'classic',
  dock_br: 'pill',
  dock_sd: 'right',
  dock_bh_int: 7,
  dock_bw_int: 92,
  selected_browser_pkg: 'system.default',
  selected_browser_name: 'Default Browser (New Window)',
  search_engine: 0,
  adblock_enabled: true,
  night_mode: false,
  vpn_active: false,
  wallpaper_data: '',
  pro_webapps: [
    { name: 'Wikipedia', url: 'https://en.wikipedia.org' },
    { name: 'Internet Archive', url: 'https://archive.org' },
    { name: 'OpenStreetMap', url: 'https://www.openstreetmap.org' },
    { name: 'DuckDuckGo', url: 'https://duckduckgo.com' },
  ],
  pro_bookmarks: [],
  saved_tabs_v1: [],
};

export const DEFAULT_TRACKPAD_PREFS: TrackpadPrefs = {
  speed: 1.6,
  autoHideSeconds: 0,
  cursorSizeStage: 1,
  cursorDesign: 0,
  clickAreaRadiusPx: 12,
  width: 220,
  height: 225,
  x: -1,
  y: -1,
  edgeSide: 'right',
  edgeY: 260,
  autoEnterSites: {},
};

export function loadPrefs(): SmartPrefs {
  try {
    const raw = localStorage.getItem(PREFS_KEY);
    if (!raw) return DEFAULT_PREFS;
    const parsed = JSON.parse(raw) as Partial<SmartPrefs>;
    return {
      ...DEFAULT_PREFS,
      ...parsed,
      pro_webapps: Array.isArray(parsed.pro_webapps) ? parsed.pro_webapps : DEFAULT_PREFS.pro_webapps,
      pro_bookmarks: Array.isArray(parsed.pro_bookmarks) ? parsed.pro_bookmarks : [],
      saved_tabs_v1: Array.isArray(parsed.saved_tabs_v1) ? parsed.saved_tabs_v1 : [],
    };
  } catch {
    return DEFAULT_PREFS;
  }
}

export function savePrefs(prefs: SmartPrefs): void {
  try {
    localStorage.setItem(PREFS_KEY, JSON.stringify(prefs));
  } catch {
    // Ignore storage quota errors
  }
}

export function loadTrackpadPrefs(): TrackpadPrefs {
  try {
    const raw = localStorage.getItem(TRACKPAD_KEY);
    if (!raw) return DEFAULT_TRACKPAD_PREFS;
    return { ...DEFAULT_TRACKPAD_PREFS, ...JSON.parse(raw) };
  } catch {
    return DEFAULT_TRACKPAD_PREFS;
  }
}

export function saveTrackpadPrefs(tp: TrackpadPrefs): void {
  try {
    localStorage.setItem(TRACKPAD_KEY, JSON.stringify(tp));
  } catch {
    // Ignore storage quota errors
  }
}

export function getSpecialCode(): string {
  return localStorage.getItem(PIN_KEY) || '';
}

export function saveSpecialCode(code: string): void {
  localStorage.setItem(PIN_KEY, code.trim());
}

export function resolveInputToUrl(raw: string, searchEngineIndex = 0): string {
  const s = (raw || '').trim();
  if (!s) return '';
  if (/^https?:\/\//i.test(s)) return s;
  if (!s.includes(' ') && s.includes('.')) return `https://${s}`;
  const eng = SEARCH_ENGINES[searchEngineIndex] || SEARCH_ENGINES[0];
  return eng.url + encodeURIComponent(s);
}

export function getHostname(url: string): string {
  try {
    return new URL(url).hostname;
  } catch {
    return '';
  }
}

export function getFaviconUrl(url: string): string {
  const host = getHostname(url);
  if (!host) return '';
  return `https://www.google.com/s2/favicons?sz=128&domain=${encodeURIComponent(host)}`;
}

const AD_DOMAINS = [
  'doubleclick.net',
  'googlesyndication.com',
  'googleadservices.com',
  'adnxs.com',
  'taboola.com',
  'outbrain.com',
  'popads.net',
  'adsterra.com',
];

export function shouldBlockAd(url: string, enabled: boolean): boolean {
  if (!enabled) return false;
  const host = getHostname(url).toLowerCase();
  if (!host) return false;
  return AD_DOMAINS.some((d) => host === d || host.endsWith(`.${d}`));
}

export async function sha256Hex(str: string): Promise<string> {
  const buf = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(str));
  return Array.from(new Uint8Array(buf))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
}

export async function uploadCloudBackup(passphrase: string, prefs: SmartPrefs): Promise<boolean> {
  const clean = passphrase.trim();
  if (!clean) return false;
  try {
    const hash = (await sha256Hex(`smartweb_v2:${clean}`)).slice(0, 28);
    const payload = {
      pro_webapps: JSON.stringify(prefs.pro_webapps),
      pro_bookmarks: JSON.stringify(prefs.pro_bookmarks),
      selected_browser_pkg: prefs.selected_browser_pkg,
      selected_browser_name: prefs.selected_browser_name,
      lang: prefs.lang,
      home_th: prefs.home_th,
      home_tm: prefs.home_tm,
      home_bx: prefs.home_bx,
      home_bt: prefs.home_bt,
      home_ly: prefs.home_ly,
      home_dr: prefs.home_dr,
      dock_ic: prefs.dock_ic,
      dock_br: prefs.dock_br,
      dock_sd: prefs.dock_sd,
      home_ts: prefs.home_ts,
      home_rd: prefs.home_rd,
      dock_bh_int: prefs.dock_bh_int,
      dock_bw_int: prefs.dock_bw_int,
      search_engine: prefs.search_engine,
      adblock_enabled: prefs.adblock_enabled ? 1 : 0,
      night_mode: prefs.night_mode ? 1 : 0,
    };
    const res = await fetch(`${FB_BASE}/browser_backup/users/${hash}.json`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload),
    });
    return res.ok;
  } catch {
    return false;
  }
}

export async function restoreCloudBackup(
  passphrase: string,
  current: SmartPrefs
): Promise<SmartPrefs | null> {
  const clean = passphrase.trim();
  if (!clean) return null;
  try {
    const hash = (await sha256Hex(`smartweb_v2:${clean}`)).slice(0, 28);
    const res = await fetch(`${FB_BASE}/browser_backup/users/${hash}.json`);
    if (!res.ok) return null;
    const obj = await res.json();
    if (!obj || typeof obj !== 'object') return null;

    const next: SmartPrefs = { ...current };
    if (typeof obj.pro_webapps === 'string') {
      try {
        next.pro_webapps = JSON.parse(obj.pro_webapps);
      } catch {}
    }
    if (typeof obj.pro_bookmarks === 'string') {
      try {
        next.pro_bookmarks = JSON.parse(obj.pro_bookmarks);
      } catch {}
    }
    if (typeof obj.selected_browser_pkg === 'string') next.selected_browser_pkg = obj.selected_browser_pkg;
    if (typeof obj.selected_browser_name === 'string') next.selected_browser_name = obj.selected_browser_name;
    if (obj.lang === 'en' || obj.lang === 'bn') next.lang = obj.lang;
    if (obj.home_th) next.home_th = obj.home_th;
    if (obj.home_tm) next.home_tm = obj.home_tm;
    if (obj.home_bx) next.home_bx = obj.home_bx;
    if (obj.home_bt) next.home_bt = obj.home_bt;
    if (obj.home_ly) next.home_ly = obj.home_ly;
    if (obj.home_dr) next.home_dr = obj.home_dr;
    if (obj.dock_ic) next.dock_ic = obj.dock_ic;
    if (obj.dock_br) next.dock_br = obj.dock_br;
    if (obj.dock_sd) next.dock_sd = obj.dock_sd;
    if (typeof obj.home_ts === 'number') next.home_ts = obj.home_ts;
    if (typeof obj.home_rd === 'number') next.home_rd = obj.home_rd;
    if (typeof obj.dock_bh_int === 'number') next.dock_bh_int = obj.dock_bh_int;
    if (typeof obj.dock_bw_int === 'number') next.dock_bw_int = obj.dock_bw_int;
    if (typeof obj.search_engine === 'number') next.search_engine = obj.search_engine;
    if (typeof obj.adblock_enabled === 'number') next.adblock_enabled = obj.adblock_enabled === 1;
    if (typeof obj.night_mode === 'number') next.night_mode = obj.night_mode === 1;

    savePrefs(next);
    return next;
  } catch {
    return null;
  }
}
