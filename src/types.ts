export type HomeTheme = 'base' | 'neon' | 'classic' | 'modern';
export type ClockStyle = 'thin' | 'bold' | 'serif' | 'neon' | 'card';
export type BoxStyle = 'box' | 'line';
export type ButtonStyle = 'fill' | 'out';
export type LayoutStyle = 'bot' | 'mid' | 'card';
export type DrawerView = 'c3' | 'c4' | 'lst';
export type DockIconPack = 'classic' | 'round' | 'geo' | 'sharp' | 'soft' | 'mini';
export type DockBarStyle =
  | 'pill'
  | 'icons'
  | 'box'
  | 'rim'
  | 'glow'
  | 'split'
  | 'frost'
  | 'neon'
  | 'ribbon';
export type DockEdgeSide = 'left' | 'right';
export type AppScreen = 'home' | 'tab' | 'recents' | 'note';

export interface SavedLink {
  name: string;
  url: string;
}

export interface WebTab {
  id: string;
  name: string;
  url: string;
  locked: boolean;
  desktop: boolean;
}

export interface DownloadItem {
  id: number;
  fileName: string;
  url: string;
  progress: number;
  speedText: string;
  status: 'Downloading' | 'Paused' | 'Completed' | 'Failed' | 'Cancelled';
}

export interface SmartPrefs {
  lang: 'en' | 'bn';
  home_th: HomeTheme;
  home_tm: ClockStyle;
  home_bx: BoxStyle;
  home_bt: ButtonStyle;
  home_ly: LayoutStyle;
  home_dr: DrawerView;
  home_ts: number;
  home_rd: number;
  dock_ic: DockIconPack;
  dock_br: DockBarStyle;
  dock_sd: DockEdgeSide;
  dock_bh_int: number;
  dock_bw_int: number;
  selected_browser_pkg: string;
  selected_browser_name: string;
  search_engine: number;
  adblock_enabled: boolean;
  night_mode: boolean;
  vpn_active: boolean;
  wallpaper_data: string;
  pro_webapps: SavedLink[];
  pro_bookmarks: SavedLink[];
  saved_tabs_v1: WebTab[];
}

export interface TrackpadPrefs {
  speed: number;
  autoHideSeconds: number;
  cursorSizeStage: number; // 0 = Small, 1 = Medium, 2 = Large
  cursorDesign: number; // 0 = Arrow, 1 = Neon Ring, 2 = Crosshair, 3 = Dot
  clickAreaRadiusPx: number; // 1, 12, 24
  width: number;
  height: number;
  x: number;
  y: number;
  edgeSide: 'left' | 'right';
  edgeY: number;
  autoEnterSites: Record<string, boolean>;
}

export interface NoteItem {
  text: string;
  marked: boolean;
  time: string;
}

export interface NoteFolder {
  id: string;
  title: string;
  pinned: boolean;
  hidden: boolean;
  items: NoteItem[];
}

export const SEARCH_ENGINES = [
  { name: 'Google', badge: 'G', url: 'https://www.google.com/search?q=' },
  { name: 'DuckDuckGo', badge: 'D', url: 'https://duckduckgo.com/?q=' },
  { name: 'Bing', badge: 'B', url: 'https://www.bing.com/search?q=' },
] as const;

export const HOME_THEMES: { id: HomeTheme; label: string; bg: string; accent: string }[] = [
  {
    id: 'base',
    label: 'Obsidian Pearl',
    bg: 'linear-gradient(180deg, #1b2230 0%, #0b0e15 100%)',
    accent: '#F3EBDA',
  },
  {
    id: 'neon',
    label: 'Cyber Neon',
    bg: 'linear-gradient(180deg, #0d2538 0%, #060a12 100%)',
    accent: '#38F9D7',
  },
  {
    id: 'classic',
    label: 'Classic Gold',
    bg: 'linear-gradient(180deg, #2a231b 0%, #14110e 100%)',
    accent: '#E6C786',
  },
  {
    id: 'modern',
    label: 'Modern Aurora',
    bg: 'linear-gradient(160deg, #211c3d 0%, #0d101d 100%)',
    accent: '#A5B4FC',
  },
];

export const BROWSER_TARGETS = [
  { pkg: 'system.default', name: 'Default Browser (New Window)' },
  { pkg: 'com.android.chrome', name: 'Google Chrome' },
  { pkg: 'org.mozilla.firefox', name: 'Mozilla Firefox' },
  { pkg: 'com.brave.browser', name: 'Brave Browser' },
  { pkg: 'com.microsoft.emmx', name: 'Microsoft Edge' },
];
