import React, { useEffect, useRef, useState } from 'react';
import { SlidersHorizontal } from 'lucide-react';
import {
  BROWSER_TARGETS,
  BoxStyle,
  ButtonStyle,
  ClockStyle,
  DrawerView,
  HOME_THEMES,
  HomeTheme,
  LayoutStyle,
  SEARCH_ENGINES,
  SmartPrefs,
} from '../types';
import {
  getFaviconUrl,
  getHostname,
  resolveInputToUrl,
  restoreCloudBackup,
  uploadCloudBackup,
} from '../utils/storage';

interface HomeScreenProps {
  prefs: SmartPrefs;
  onUpdatePrefs: (updater: (prev: SmartPrefs) => SmartPrefs) => void;
  onOpenBrowser: (url: string) => void;
  onOpenWebApp: (url: string, label: string) => void;
  onToggleVpn: () => void;
  onRequestChangePin: () => void;
  onOpenDownloads: () => void;
}

export const HomeScreen: React.FC<HomeScreenProps> = ({
  prefs,
  onUpdatePrefs,
  onOpenBrowser,
  onOpenWebApp,
  onToggleVpn,
  onRequestChangePin,
  onOpenDownloads,
}) => {
  const [browserInput, setBrowserInput] = useState('');
  const [webAppInput, setWebAppInput] = useState('');
  const [now, setNow] = useState(() => new Date());

  // Modals
  const [showSaveLink, setShowSaveLink] = useState(false);
  const [linkName, setLinkName] = useState('');
  const [linkUrl, setLinkUrl] = useState('');
  const [saveMsg, setSaveMsg] = useState('');

  const [showApps, setShowApps] = useState(false);
  const [appsSearch, setAppsSearch] = useState('');

  const [showBrowserPicker, setShowBrowserPicker] = useState(false);

  const [showCustomize, setShowCustomize] = useState(false);
  const [custSection, setCustSection] = useState<'theme' | 'time' | 'box' | 'drawer'>('theme');

  const [showGlobalSettings, setShowGlobalSettings] = useState(false);
  const [settingsOpenGroup, setSettingsOpenGroup] = useState<number | null>(0);

  const [showCloudModal, setShowCloudModal] = useState(false);
  const [cloudPassphrase, setCloudPassphrase] = useState('');
  const [cloudStatus, setCloudStatus] = useState('');
  const [cloudBusy, setCloudBusy] = useState(false);

  const fileWallRef = useRef<HTMLInputElement>(null);
  const holdTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const lastBrowserTapRef = useRef(0);

  useEffect(() => {
    const id = setInterval(() => setNow(new Date()), 2000);
    return () => clearInterval(id);
  }, []);

  const isBn = prefs.lang === 'bn';
  const currentTheme = HOME_THEMES.find((t) => t.id === prefs.home_th) || HOME_THEMES[0];

  const timeString = `${String(now.getHours() % 12 || 12).padStart(2, '0')}:${String(
    now.getMinutes()
  ).padStart(2, '0')}`;
  const dateString = now.toLocaleDateString('en-US', {
    weekday: 'short',
    month: 'short',
    day: '2-digit',
  });

  const handleLaunchBrowser = () => {
    const u = resolveInputToUrl(browserInput, prefs.search_engine);
    if (!u) return;
    onOpenBrowser(u);
  };

  const handleLaunchWebApp = () => {
    const u = resolveInputToUrl(webAppInput, prefs.search_engine);
    if (!u) return;
    setWebAppInput('');
    onOpenWebApp(u, '');
  };

  const handleSaveLink = () => {
    const raw = linkUrl.trim();
    if (!raw || /^javascript:/i.test(raw)) return;
    const u = resolveInputToUrl(raw, prefs.search_engine);
    if (!u) return;
    const dup = prefs.pro_webapps.some((item) => item.url.toLowerCase() === u.toLowerCase());
    if (dup) {
      setSaveMsg(isBn ? 'এই লিংকটি আগেই সেভ করা আছে' : 'Link is already saved');
      return;
    }
    const nm = linkName.trim() || getHostname(u) || u;
    onUpdatePrefs((prev) => ({
      ...prev,
      pro_webapps: [...prev.pro_webapps, { name: nm, url: u }],
    }));
    setLinkName('');
    setLinkUrl('');
    setSaveMsg('');
  };

  const handlePickWallpaper = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === 'string') {
        onUpdatePrefs((prev) => ({ ...prev, wallpaper_data: reader.result as string }));
      }
    };
    reader.readAsDataURL(file);
  };

  const startStageHold = (e: React.PointerEvent) => {
    if ((e.target as HTMLElement).closest('input,button,a')) return;
    holdTimerRef.current = setTimeout(() => {
      setShowCustomize(true);
    }, 450);
  };

  const clearStageHold = () => {
    if (holdTimerRef.current) {
      clearTimeout(holdTimerRef.current);
      holdTimerRef.current = null;
    }
  };

  const clockFontClass = (() => {
    switch (prefs.home_tm) {
      case 'bold':
        return 'font-bold tracking-normal';
      case 'serif':
        return 'font-serif font-normal';
      case 'neon':
        return 'font-semibold text-[#38F9D7] drop-shadow-[0_0_14px_rgba(56,249,215,0.5)]';
      default:
        return 'font-light tracking-[2px]';
    }
  })();

  const radiusStyle = { borderRadius: `${prefs.home_rd}px` };

  const inputBarClass =
    prefs.home_bx === 'line'
      ? 'flex h-[48px] w-full items-center gap-2 border-b border-white/25 bg-transparent px-1'
      : 'flex h-[48px] w-full items-center gap-2 border border-white/14 bg-white/[0.04] pl-4 pr-1.5 backdrop-blur-sm';

  const actionBtnClass =
    prefs.home_bt === 'out'
      ? 'flex-1 h-[42px] border border-[#F3EBDA] bg-transparent text-[#F3EBDA] text-[13px] font-medium transition hover:bg-white/5'
      : 'flex-1 h-[42px] border border-white/22 bg-[#0e1015]/75 text-[#F3F2EE] text-[13px] font-medium transition hover:bg-[#1a1e28]/85';

  const filteredApps = prefs.pro_webapps.filter(
    (item) => !appsSearch.trim() || item.name.toLowerCase().includes(appsSearch.trim().toLowerCase())
  );

  return (
    <div
      onPointerDown={startStageHold}
      onPointerUp={clearStageHold}
      onPointerCancel={clearStageHold}
      className={`relative flex h-full w-full flex-col px-4 pt-12 pb-[84px] ${
        prefs.home_ly === 'mid' ? 'justify-center gap-7' : 'justify-between'
      }`}
      style={{
        background: prefs.wallpaper_data
          ? `url(${prefs.wallpaper_data}) center / cover no-repeat`
          : currentTheme.bg,
      }}
    >
      {/* Wallpaper readability scrim */}
      {prefs.wallpaper_data && <div className="pointer-events-none absolute inset-0 bg-black/35" />}

      {/* Subtle Customize & Tools trigger on top right for desktop/mouse convenience */}
      <div className="relative z-10 flex items-center justify-between">
        <span className="text-[11px] tracking-wide text-[#F3F2EE]/45">
          {SEARCH_ENGINES[prefs.search_engine]?.name || 'Google'} · {prefs.selected_browser_name.split(' ')[0]}
        </span>
        <button
          type="button"
          onClick={() => setShowCustomize(true)}
          title="Home Customize (or long-press background)"
          className="flex items-center gap-1.5 rounded-full border border-white/15 bg-black/30 px-3 py-1.5 text-xs text-[#F3EBDA] hover:bg-black/50"
        >
          <SlidersHorizontal className="h-3.5 w-3.5" />
          <span>{isBn ? 'কাস্টমাইজ' : 'Customize'}</span>
        </button>
      </div>

      {/* Clock Widget */}
      <div
        className={`relative z-10 self-center text-center transition-all ${
          prefs.home_tm === 'card'
            ? 'rounded-[20px] border border-white/22 bg-[#0e1015]/72 px-6 py-3 backdrop-blur-md'
            : 'p-2'
        }`}
      >
        <div
          className={`tabular-nums leading-none ${clockFontClass}`}
          style={{ fontSize: `${prefs.home_ts}px` }}
        >
          {timeString}
        </div>
        <div className="mt-1.5 text-[13px] opacity-80">{dateString}</div>
      </div>

      {/* Main Controls Container */}
      <div
        className={`relative z-10 mx-auto flex w-full max-w-[540px] flex-col gap-2.5 ${
          prefs.home_ly === 'card'
            ? 'rounded-[22px] border border-white/16 bg-[#0e1015]/82 p-3.5 backdrop-blur-md'
            : ''
        }`}
      >
        {/* Browser Input Bar */}
        <div
          className={inputBarClass}
          style={prefs.home_bx === 'line' ? undefined : radiusStyle}
        >
          <input
            type="text"
            value={browserInput}
            onChange={(e) => setBrowserInput(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter') handleLaunchBrowser();
            }}
            onDoubleClick={() => setShowBrowserPicker(true)}
            onTouchEnd={() => {
              const t = Date.now();
              if (t - lastBrowserTapRef.current < 290) setShowBrowserPicker(true);
              lastBrowserTapRef.current = t;
            }}
            placeholder={isBn ? 'ব্রাউজার (ডাবল ট্যাপ: সেটিংস)' : 'Browser (double-tap to pick)'}
            className="min-w-0 flex-1 bg-transparent text-[14px] text-[#F3F2EE] outline-none placeholder:text-[#F3F2EE]/45"
          />
          <button
            type="button"
            onClick={handleLaunchBrowser}
            className="inline-flex h-[36px] shrink-0 items-center gap-[7px] rounded-full border border-white/18 bg-gradient-to-b from-[#252830] to-[#15171c] pl-3.5 pr-1.5 text-[13px] font-medium text-[#F6F4EF] active:scale-95"
          >
            <span>Go</span>
            <span className="grid h-6 w-6 place-items-center rounded-full bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] text-[#141519]">
              <svg
                width="13"
                height="13"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth="2.2"
                strokeLinecap="round"
                strokeLinejoin="round"
              >
                <path d="M7 17 17 7" />
                <path d="M9 7h8v8" />
              </svg>
            </span>
          </button>
        </div>

        {/* WebApp Input Bar */}
        <div
          className={inputBarClass}
          style={prefs.home_bx === 'line' ? undefined : radiusStyle}
        >
          <input
            type="text"
            value={webAppInput}
            onChange={(e) => setWebAppInput(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter') handleLaunchWebApp();
            }}
            placeholder={isBn ? 'ওয়েবঅ্যাপ' : 'WebApp'}
            className="min-w-0 flex-1 bg-transparent text-[14px] text-[#F3F2EE] outline-none placeholder:text-[#F3F2EE]/45"
          />
          <button
            type="button"
            onClick={handleLaunchWebApp}
            className="inline-flex h-[36px] shrink-0 items-center gap-[7px] rounded-full border border-white/18 bg-gradient-to-b from-[#252830] to-[#15171c] pl-3.5 pr-1.5 text-[13px] font-medium text-[#F6F4EF] active:scale-95"
          >
            <span>Go</span>
            <span className="grid h-6 w-6 place-items-center rounded-full bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] text-[#141519]">
              <svg
                width="13"
                height="13"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth="2.2"
                strokeLinecap="round"
                strokeLinejoin="round"
              >
                <path d="M7 17 17 7" />
                <path d="M9 7h8v8" />
              </svg>
            </span>
          </button>
        </div>

        {/* 3 Action Buttons */}
        <div className="flex gap-2">
          <button
            type="button"
            onClick={onToggleVpn}
            style={radiusStyle}
            className={`${actionBtnClass} ${
              prefs.vpn_active ? 'border-[#22C55E]/70 text-[#4ADE80]' : ''
            }`}
          >
            {prefs.vpn_active ? '1.1.1.1 ON' : '1.1.1.1 OFF'}
          </button>
          <button
            type="button"
            onClick={() => {
              setAppsSearch('');
              setShowApps(true);
            }}
            style={radiusStyle}
            className={actionBtnClass}
          >
            {isBn ? 'অ্যাপস' : 'Apps'}
          </button>
          <button
            type="button"
            onClick={() => {
              setSaveMsg('');
              setShowSaveLink(true);
            }}
            style={radiusStyle}
            className={actionBtnClass}
          >
            {isBn ? 'লিংক সেভ' : 'Save Link'}
          </button>
        </div>
      </div>

      {/* Hidden wallpaper file input */}
      <input
        ref={fileWallRef}
        type="file"
        accept="image/*"
        className="hidden"
        onChange={handlePickWallpaper}
      />

      {/* Save Link Dialog */}
      {showSaveLink && (
        <div
          className="fixed inset-0 z-40 flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm"
          onClick={() => setShowSaveLink(false)}
        >
          <div
            className="flex w-full max-w-[440px] flex-col gap-3 rounded-[22px] border border-white/16 bg-[#0e1015]/95 p-4"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between text-[15px] font-medium text-[#F3EBDA]">
              <span>{isBn ? 'লিংক সেভ' : 'Save Link'}</span>
              <button
                type="button"
                onClick={() => setShowSaveLink(false)}
                className="rounded-full border border-white/20 bg-white/[0.07] px-3 py-1 text-xs text-[#F3F2EE]"
              >
                Close
              </button>
            </div>

            <input
              type="text"
              value={linkName}
              onChange={(e) => setLinkName(e.target.value)}
              placeholder="Link name..."
              className="h-[44px] rounded-full border border-white/14 bg-white/[0.04] px-4 text-sm text-[#F3F2EE] outline-none placeholder:text-white/40"
            />
            <div className="flex h-[44px] items-center gap-2 rounded-full border border-white/14 bg-white/[0.04] pl-4 pr-1.5">
              <input
                type="url"
                value={linkUrl}
                onChange={(e) => setLinkUrl(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter') handleSaveLink();
                }}
                placeholder="Paste link..."
                className="min-w-0 flex-1 bg-transparent text-sm text-[#F3F2EE] outline-none placeholder:text-white/40"
              />
              <button
                type="button"
                onClick={handleSaveLink}
                className="rounded-full bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] px-4 py-1.5 text-xs font-semibold text-[#141519]"
              >
                Save
              </button>
            </div>
            {saveMsg && <p className="px-2 text-xs text-[#FBBF24]">{saveMsg}</p>}

            <div className="flex max-h-[45vh] flex-col gap-2 overflow-y-auto pt-1">
              {prefs.pro_webapps.length === 0 ? (
                <p className="py-6 text-center text-xs text-white/50">No saved links yet</p>
              ) : (
                prefs.pro_webapps.map((item) => (
                  <div
                    key={item.url}
                    className="flex items-center gap-2 rounded-full border border-white/12 bg-white/[0.04] py-2 pl-3.5 pr-2.5"
                  >
                    <span className="min-w-0 flex-1 truncate text-[13px] text-[#F3F2EE]">
                      {item.name}
                    </span>
                    <button
                      type="button"
                      onClick={() => {
                        setShowSaveLink(false);
                        onOpenWebApp(item.url, item.name);
                      }}
                      className="h-7 rounded-full border border-white/18 bg-[#1b2230] px-2.5 text-[11.5px] text-[#F3EBDA]"
                    >
                      WebApp
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setShowSaveLink(false);
                        onOpenBrowser(item.url);
                      }}
                      className="h-7 rounded-full border border-white/18 bg-[#1b2230] px-2.5 text-[11.5px] text-[#F3F2EE]"
                    >
                      Browser
                    </button>
                    <button
                      type="button"
                      onClick={() =>
                        onUpdatePrefs((prev) => ({
                          ...prev,
                          pro_webapps: prev.pro_webapps.filter((x) => x.url !== item.url),
                        }))
                      }
                      className="px-1.5 text-sm font-bold text-[#F87171]"
                      aria-label="Delete"
                    >
                      ×
                    </button>
                  </div>
                ))
              )}
            </div>
          </div>
        </div>
      )}

      {/* Apps Drawer Modal */}
      {showApps && (
        <div className="fixed inset-0 z-40 flex flex-col gap-4 overflow-y-auto bg-[#090B10] px-4 pt-9 pb-20">
          <div className="mx-auto flex h-[48px] w-full max-w-[680px] items-center gap-2 rounded-full border border-white/14 bg-white/[0.04] pl-4 pr-2">
            <input
              type="text"
              value={appsSearch}
              onChange={(e) => setAppsSearch(e.target.value)}
              placeholder="Search WebApps..."
              className="min-w-0 flex-1 bg-transparent text-sm text-[#F3F2EE] outline-none placeholder:text-white/40"
            />
            <button
              type="button"
              onClick={() => setShowApps(false)}
              className="rounded-full border border-white/20 bg-white/[0.08] px-3.5 py-1.5 text-xs text-[#F3EBDA]"
            >
              Close
            </button>
          </div>

          <div
            className={`mx-auto w-full max-w-[680px] gap-3 ${
              prefs.home_dr === 'lst'
                ? 'flex flex-col'
                : prefs.home_dr === 'c3'
                  ? 'grid grid-cols-3'
                  : 'grid grid-cols-4'
            }`}
          >
            {filteredApps.map((item) => {
              const fav = getFaviconUrl(item.url);
              const isList = prefs.home_dr === 'lst';
              return (
                <button
                  key={item.url}
                  type="button"
                  onClick={() => {
                    setShowApps(false);
                    onOpenWebApp(item.url, item.name);
                  }}
                  className={
                    isList
                      ? 'flex w-full items-center gap-3 rounded-[14px] border border-white/14 bg-white/[0.03] px-3 py-2 text-left text-[13px] text-[#F3F2EE] hover:bg-white/[0.06]'
                      : 'flex flex-col items-center gap-1.5 rounded-xl p-2 text-[11px] text-[#F3F2EE] hover:bg-white/[0.05]'
                  }
                >
                  <span className="relative grid h-[48px] w-[48px] shrink-0 place-items-center overflow-hidden rounded-[14px] border border-white/18 bg-white/[0.08] text-[17px] text-[#F3EBDA]">
                    {fav ? (
                      <img
                        src={fav}
                        alt={item.name}
                        referrerPolicy="no-referrer"
                        className="h-full w-full object-cover"
                        onError={(e) => {
                          (e.currentTarget as HTMLImageElement).style.display = 'none';
                        }}
                      />
                    ) : null}
                    <span className="pointer-events-none">{item.name.slice(0, 1).toUpperCase()}</span>
                  </span>
                  <span className="w-full truncate text-center data-[list=true]:text-left" data-list={isList}>
                    {item.name}
                  </span>
                </button>
              );
            })}
          </div>
        </div>
      )}

      {/* Browser & Search Engine Picker Modal */}
      {showBrowserPicker && (
        <div
          className="fixed inset-0 z-40 flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm"
          onClick={() => setShowBrowserPicker(false)}
        >
          <div
            className="flex w-full max-w-[420px] flex-col gap-3 rounded-[22px] border border-white/16 bg-[#0e1015]/95 p-4"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between text-[15px] font-medium text-[#F3EBDA]">
              <span>Select Browser &amp; Search Engine</span>
              <button
                type="button"
                onClick={() => setShowBrowserPicker(false)}
                className="rounded-full border border-white/20 bg-white/[0.07] px-3 py-1 text-xs text-[#F3F2EE]"
              >
                Close
              </button>
            </div>

            <div className="text-xs text-white/60">Search Engine</div>
            <div className="flex gap-2">
              {SEARCH_ENGINES.map((eng, idx) => {
                const active = prefs.search_engine === idx;
                return (
                  <button
                    key={eng.name}
                    type="button"
                    onClick={() => onUpdatePrefs((prev) => ({ ...prev, search_engine: idx }))}
                    className={`flex-1 rounded-full py-2 text-xs font-semibold transition ${
                      active
                        ? 'bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] text-[#141519]'
                        : 'border border-white/14 bg-white/[0.05] text-[#F3F2EE]'
                    }`}
                  >
                    {eng.name}
                  </button>
                );
              })}
            </div>

            <div className="mt-1 text-xs text-white/60">External Browser Label</div>
            <div className="flex flex-col gap-2">
              {BROWSER_TARGETS.map((b) => {
                const sel = prefs.selected_browser_pkg === b.pkg;
                return (
                  <button
                    key={b.pkg}
                    type="button"
                    onClick={() => {
                      onUpdatePrefs((prev) => ({
                        ...prev,
                        selected_browser_pkg: b.pkg,
                        selected_browser_name: b.name,
                      }));
                      setShowBrowserPicker(false);
                    }}
                    className={`rounded-full px-4 py-2.5 text-left text-[13px] transition ${
                      sel
                        ? 'bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] font-semibold text-[#141519]'
                        : 'border border-white/12 bg-white/[0.04] text-[#F3F2EE] hover:bg-white/[0.08]'
                    }`}
                  >
                    {b.name}
                  </button>
                );
              })}
            </div>
          </div>
        </div>
      )}

      {/* Home Customize Modal */}
      {showCustomize && (
        <div
          className="fixed inset-0 z-40 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm"
          onClick={() => setShowCustomize(false)}
        >
          <div
            className="flex max-h-[86vh] w-full max-w-[440px] flex-col gap-3 overflow-y-auto rounded-[22px] border border-white/16 bg-[#0e1015]/95 p-4"
            onClick={(e) => e.stopPropagation()}
          >
            {/* Live Preview */}
            <div
              className="flex min-h-[120px] flex-col justify-center gap-2 rounded-[18px] border border-[#F3EBDA]/30 p-3.5"
              style={{
                background: prefs.wallpaper_data
                  ? `url(${prefs.wallpaper_data}) center / cover no-repeat`
                  : currentTheme.bg,
              }}
            >
              <span className="text-[11px] uppercase tracking-wider text-[#F3EBDA]/75">
                Live Preview • {currentTheme.label} • {prefs.home_ts}px • R:{prefs.home_rd}
              </span>
              {custSection === 'time' ? (
                <div className={`text-center ${clockFontClass}`} style={{ fontSize: `${prefs.home_ts}px` }}>
                  {timeString}
                </div>
              ) : (
                <div className="flex items-center gap-2">
                  <div
                    className="flex h-9 flex-1 items-center border border-white/20 bg-white/5 px-3 text-xs text-white/75"
                    style={{ borderRadius: `${prefs.home_rd}px` }}
                  >
                    Browser
                  </div>
                  <div
                    className="flex h-9 items-center border border-white/20 bg-[#0e1015]/80 px-3 text-xs text-[#F3F2EE]"
                    style={{ borderRadius: `${prefs.home_rd}px` }}
                  >
                    Save Link
                  </div>
                </div>
              )}
            </div>

            <div className="flex items-center justify-between text-[15px] font-medium text-[#F3EBDA]">
              <span>Home Customize</span>
              <button
                type="button"
                onClick={() => setShowCustomize(false)}
                className="rounded-full border border-white/20 bg-white/[0.07] px-3 py-1 text-xs text-[#F3F2EE]"
              >
                Done
              </button>
            </div>

            {/* Accordion: Theme */}
            <div className="flex flex-col gap-1">
              <button
                type="button"
                onClick={() => setCustSection('theme')}
                className={`flex items-center justify-between rounded-xl px-3 py-2.5 text-left text-[13.5px] ${
                  custSection === 'theme' ? 'bg-white/[0.08] text-[#F3EBDA]' : 'text-[#F3F2EE]'
                }`}
              >
                <span>Theme</span>
                <span>›</span>
              </button>
              {custSection === 'theme' && (
                <div className="ml-3 flex flex-col gap-1 border-l border-[#ece2cd]/25 pl-2.5">
                  {HOME_THEMES.map((th) => (
                    <button
                      key={th.id}
                      type="button"
                      onClick={() =>
                        onUpdatePrefs((prev) => ({ ...prev, home_th: th.id as HomeTheme }))
                      }
                      className={`rounded-xl px-3 py-2 text-left text-[13px] ${
                        prefs.home_th === th.id
                          ? 'bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] font-semibold text-[#141519]'
                          : 'text-[#F3F2EE] hover:bg-white/5'
                      }`}
                    >
                      {th.label}
                    </button>
                  ))}
                </div>
              )}

              {/* Accordion: Time */}
              <button
                type="button"
                onClick={() => setCustSection('time')}
                className={`flex items-center justify-between rounded-xl px-3 py-2.5 text-left text-[13.5px] ${
                  custSection === 'time' ? 'bg-white/[0.08] text-[#F3EBDA]' : 'text-[#F3F2EE]'
                }`}
              >
                <span>Time</span>
                <span>›</span>
              </button>
              {custSection === 'time' && (
                <div className="ml-3 flex flex-col gap-1.5 border-l border-[#ece2cd]/25 pl-2.5">
                  <label className="px-1 text-xs text-[#DCDAD3]">
                    Size: {prefs.home_ts}px
                    <input
                      type="range"
                      min={26}
                      max={76}
                      value={prefs.home_ts}
                      onChange={(e) =>
                        onUpdatePrefs((prev) => ({ ...prev, home_ts: Number(e.target.value) }))
                      }
                      className="mt-1 w-full accent-[#F3EBDA]"
                    />
                  </label>
                  {(
                    [
                      ['thin', 'Thin'],
                      ['bold', 'Bold'],
                      ['serif', 'Classic Serif'],
                      ['neon', 'Neon Glow'],
                      ['card', 'Glass Card'],
                    ] as [ClockStyle, string][]
                  ).map(([id, label]) => (
                    <button
                      key={id}
                      type="button"
                      onClick={() => onUpdatePrefs((prev) => ({ ...prev, home_tm: id }))}
                      className={`rounded-xl px-3 py-2 text-left text-[13px] ${
                        prefs.home_tm === id
                          ? 'bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] font-semibold text-[#141519]'
                          : 'text-[#F3F2EE] hover:bg-white/5'
                      }`}
                    >
                      {label}
                    </button>
                  ))}
                </div>
              )}

              {/* Accordion: Boxes & Buttons */}
              <button
                type="button"
                onClick={() => setCustSection('box')}
                className={`flex items-center justify-between rounded-xl px-3 py-2.5 text-left text-[13.5px] ${
                  custSection === 'box' ? 'bg-white/[0.08] text-[#F3EBDA]' : 'text-[#F3F2EE]'
                }`}
              >
                <span>Boxes &amp; Buttons</span>
                <span>›</span>
              </button>
              {custSection === 'box' && (
                <div className="ml-3 flex flex-col gap-1.5 border-l border-[#ece2cd]/25 pl-2.5">
                  <label className="px-1 text-xs text-[#DCDAD3]">
                    Corner: {prefs.home_rd}px
                    <input
                      type="range"
                      min={0}
                      max={26}
                      value={prefs.home_rd}
                      onChange={(e) =>
                        onUpdatePrefs((prev) => ({ ...prev, home_rd: Number(e.target.value) }))
                      }
                      className="mt-1 w-full accent-[#F3EBDA]"
                    />
                  </label>
                  {(
                    [
                      ['box', 'Full Border'],
                      ['line', 'Bottom Line'],
                    ] as [BoxStyle, string][]
                  ).map(([id, label]) => (
                    <button
                      key={id}
                      type="button"
                      onClick={() => onUpdatePrefs((prev) => ({ ...prev, home_bx: id }))}
                      className={`rounded-xl px-3 py-2 text-left text-[13px] ${
                        prefs.home_bx === id
                          ? 'bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] font-semibold text-[#141519]'
                          : 'text-[#F3F2EE] hover:bg-white/5'
                      }`}
                    >
                      {label}
                    </button>
                  ))}
                  {(
                    [
                      ['fill', 'Solid Button'],
                      ['out', 'Outline Button'],
                    ] as [ButtonStyle, string][]
                  ).map(([id, label]) => (
                    <button
                      key={id}
                      type="button"
                      onClick={() => onUpdatePrefs((prev) => ({ ...prev, home_bt: id }))}
                      className={`rounded-xl px-3 py-2 text-left text-[13px] ${
                        prefs.home_bt === id
                          ? 'bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] font-semibold text-[#141519]'
                          : 'text-[#F3F2EE] hover:bg-white/5'
                      }`}
                    >
                      {label}
                    </button>
                  ))}
                  {(
                    [
                      ['bot', 'Bottom Layout'],
                      ['mid', 'Center Layout'],
                      ['card', 'Wrapped Card'],
                    ] as [LayoutStyle, string][]
                  ).map(([id, label]) => (
                    <button
                      key={id}
                      type="button"
                      onClick={() => onUpdatePrefs((prev) => ({ ...prev, home_ly: id }))}
                      className={`rounded-xl px-3 py-2 text-left text-[13px] ${
                        prefs.home_ly === id
                          ? 'bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] font-semibold text-[#141519]'
                          : 'text-[#F3F2EE] hover:bg-white/5'
                      }`}
                    >
                      {label}
                    </button>
                  ))}
                </div>
              )}

              {/* Accordion: App Drawer & Photo */}
              <button
                type="button"
                onClick={() => setCustSection('drawer')}
                className={`flex items-center justify-between rounded-xl px-3 py-2.5 text-left text-[13.5px] ${
                  custSection === 'drawer' ? 'bg-white/[0.08] text-[#F3EBDA]' : 'text-[#F3F2EE]'
                }`}
              >
                <span>App Drawer &amp; Photo</span>
                <span>›</span>
              </button>
              {custSection === 'drawer' && (
                <div className="ml-3 flex flex-col gap-1 border-l border-[#ece2cd]/25 pl-2.5">
                  {(
                    [
                      ['c3', '3-Column Grid'],
                      ['c4', '4-Column Grid'],
                      ['lst', 'List View'],
                    ] as [DrawerView, string][]
                  ).map(([id, label]) => (
                    <button
                      key={id}
                      type="button"
                      onClick={() => onUpdatePrefs((prev) => ({ ...prev, home_dr: id }))}
                      className={`rounded-xl px-3 py-2 text-left text-[13px] ${
                        prefs.home_dr === id
                          ? 'bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] font-semibold text-[#141519]'
                          : 'text-[#F3F2EE] hover:bg-white/5'
                      }`}
                    >
                      {label}
                    </button>
                  ))}
                  <button
                    type="button"
                    onClick={() => fileWallRef.current?.click()}
                    className="rounded-xl px-3 py-2 text-left text-[13px] text-[#38BDF8] hover:bg-white/5"
                  >
                    Pick Gallery Photo
                  </button>
                  {prefs.wallpaper_data && (
                    <button
                      type="button"
                      onClick={() => onUpdatePrefs((prev) => ({ ...prev, wallpaper_data: '' }))}
                      className="rounded-xl px-3 py-2 text-left text-[13px] text-[#F87171] hover:bg-white/5"
                    >
                      Remove Wallpaper Photo
                    </button>
                  )}
                </div>
              )}
            </div>

            <button
              type="button"
              onClick={() => {
                setShowCustomize(false);
                setShowGlobalSettings(true);
              }}
              className="mt-1 rounded-full bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] py-2.5 text-center text-[13px] font-semibold text-[#141519]"
            >
              App Settings (PIN, Cloud, Language)
            </button>
          </div>
        </div>
      )}

      {/* Global App Settings Accordion Modal */}
      {showGlobalSettings && (
        <div
          className="fixed inset-0 z-40 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm"
          onClick={() => setShowGlobalSettings(false)}
        >
          <div
            className="flex max-h-[85vh] w-full max-w-[420px] flex-col gap-2 overflow-y-auto rounded-[22px] border border-white/16 bg-[#0e1015]/95 p-4"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="mb-1 flex items-center justify-between">
              <span className="text-[15.5px] font-medium text-[#F3EBDA]">App Settings</span>
              <button
                type="button"
                onClick={() => setShowGlobalSettings(false)}
                className="rounded-full border border-white/20 bg-white/[0.08] px-3 py-1 text-xs text-[#F3F2EE]"
              >
                Done
              </button>
            </div>

            {/* Group 0: Security & Cloud */}
            <div>
              <button
                type="button"
                onClick={() => setSettingsOpenGroup(settingsOpenGroup === 0 ? null : 0)}
                className="flex w-full items-center justify-between rounded-[14px] border border-white/10 bg-white/[0.04] px-3 py-2.5 text-left text-[14px] text-[#F3F2EE]"
              >
                <span>Security &amp; Cloud</span>
                <span className="text-white/60">›</span>
              </button>
              {settingsOpenGroup === 0 && (
                <div className="mt-1 ml-4 flex flex-col gap-1">
                  <button
                    type="button"
                    onClick={() => {
                      setShowGlobalSettings(false);
                      onRequestChangePin();
                    }}
                    className="rounded-xl px-3 py-2 text-left text-[13px] text-[#F3F2EE]/90 hover:bg-white/5"
                  >
                    Change 4-Digit PIN
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      setShowGlobalSettings(false);
                      setCloudStatus('');
                      setShowCloudModal(true);
                    }}
                    className="rounded-xl px-3 py-2 text-left text-[13px] text-[#F3F2EE]/90 hover:bg-white/5"
                  >
                    Cloud Backup &amp; Restore
                  </button>
                </div>
              )}
            </div>

            {/* Group 1: Display & Theme */}
            <div>
              <button
                type="button"
                onClick={() => setSettingsOpenGroup(settingsOpenGroup === 1 ? null : 1)}
                className="flex w-full items-center justify-between rounded-[14px] border border-white/10 bg-white/[0.04] px-3 py-2.5 text-left text-[14px] text-[#F3F2EE]"
              >
                <span>Display &amp; Theme</span>
                <span className="text-white/60">›</span>
              </button>
              {settingsOpenGroup === 1 && (
                <div className="mt-1 ml-4 flex flex-col gap-1">
                  {HOME_THEMES.map((th) => (
                    <button
                      key={th.id}
                      type="button"
                      onClick={() => onUpdatePrefs((prev) => ({ ...prev, home_th: th.id }))}
                      className={`rounded-xl px-3 py-2 text-left text-[13px] ${
                        prefs.home_th === th.id
                          ? 'bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] font-semibold text-[#141519]'
                          : 'text-[#F3F2EE]/90 hover:bg-white/5'
                      }`}
                    >
                      {th.label}
                    </button>
                  ))}
                </div>
              )}
            </div>

            {/* Group 2: Wallpaper & Language */}
            <div>
              <button
                type="button"
                onClick={() => setSettingsOpenGroup(settingsOpenGroup === 2 ? null : 2)}
                className="flex w-full items-center justify-between rounded-[14px] border border-white/10 bg-white/[0.04] px-3 py-2.5 text-left text-[14px] text-[#F3F2EE]"
              >
                <span>Wallpaper &amp; Language</span>
                <span className="text-white/60">›</span>
              </button>
              {settingsOpenGroup === 2 && (
                <div className="mt-1 ml-4 flex flex-col gap-1">
                  <button
                    type="button"
                    onClick={() => fileWallRef.current?.click()}
                    className="rounded-xl px-3 py-2 text-left text-[13px] text-[#F3F2EE]/90 hover:bg-white/5"
                  >
                    Pick Gallery Photo
                  </button>
                  <button
                    type="button"
                    onClick={() => onUpdatePrefs((prev) => ({ ...prev, lang: 'en' }))}
                    className={`rounded-xl px-3 py-2 text-left text-[13px] ${
                      prefs.lang === 'en'
                        ? 'bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] font-semibold text-[#141519]'
                        : 'text-[#F3F2EE]/90 hover:bg-white/5'
                    }`}
                  >
                    English
                  </button>
                  <button
                    type="button"
                    onClick={() => onUpdatePrefs((prev) => ({ ...prev, lang: 'bn' }))}
                    className={`rounded-xl px-3 py-2 text-left text-[13px] ${
                      prefs.lang === 'bn'
                        ? 'bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] font-semibold text-[#141519]'
                        : 'text-[#F3F2EE]/90 hover:bg-white/5'
                    }`}
                  >
                    Bangla
                  </button>
                </div>
              )}
            </div>

            {/* Group 3: Browser Tools (AdBlock, Night Mode, Downloads) */}
            <div>
              <button
                type="button"
                onClick={() => setSettingsOpenGroup(settingsOpenGroup === 3 ? null : 3)}
                className="flex w-full items-center justify-between rounded-[14px] border border-white/10 bg-white/[0.04] px-3 py-2.5 text-left text-[14px] text-[#F3F2EE]"
              >
                <span>Browser Tools &amp; Privacy</span>
                <span className="text-white/60">›</span>
              </button>
              {settingsOpenGroup === 3 && (
                <div className="mt-1 ml-4 flex flex-col gap-1">
                  <button
                    type="button"
                    onClick={() =>
                      onUpdatePrefs((prev) => ({ ...prev, adblock_enabled: !prev.adblock_enabled }))
                    }
                    className="flex items-center justify-between rounded-xl px-3 py-2 text-left text-[13px] text-[#F3F2EE]/90 hover:bg-white/5"
                  >
                    <span>AdBlocker</span>
                    <span className={prefs.adblock_enabled ? 'text-[#4ADE80]' : 'text-white/50'}>
                      {prefs.adblock_enabled ? 'ON' : 'OFF'}
                    </span>
                  </button>
                  <button
                    type="button"
                    onClick={() =>
                      onUpdatePrefs((prev) => ({ ...prev, night_mode: !prev.night_mode }))
                    }
                    className="flex items-center justify-between rounded-xl px-3 py-2 text-left text-[13px] text-[#F3F2EE]/90 hover:bg-white/5"
                  >
                    <span>Web Night Mode</span>
                    <span className={prefs.night_mode ? 'text-[#38BDF8]' : 'text-white/50'}>
                      {prefs.night_mode ? 'ON' : 'OFF'}
                    </span>
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      setShowGlobalSettings(false);
                      onOpenDownloads();
                    }}
                    className="rounded-xl px-3 py-2 text-left text-[13px] text-[#F3EBDA] hover:bg-white/5"
                  >
                    Smart Download Manager
                  </button>
                </div>
              )}
            </div>
          </div>
        </div>
      )}

      {/* Cloud Backup Modal */}
      {showCloudModal && (
        <div
          className="fixed inset-0 z-40 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm"
          onClick={() => setShowCloudModal(false)}
        >
          <div
            className="flex w-full max-w-[380px] flex-col gap-3 rounded-[22px] border border-white/16 bg-[#0e1015]/95 p-4"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between text-[15px] font-medium text-[#F3EBDA]">
              <span>Cloud Backup</span>
              <button
                type="button"
                onClick={() => setShowCloudModal(false)}
                className="rounded-full border border-white/20 bg-white/[0.08] px-3 py-1 text-xs text-[#F3F2EE]"
              >
                Close
              </button>
            </div>
            <input
              type="password"
              value={cloudPassphrase}
              onChange={(e) => setCloudPassphrase(e.target.value)}
              placeholder={isBn ? 'ব্যাকআপ পাসওয়ার্ড লিখুন' : 'Enter backup passphrase'}
              className="h-[44px] rounded-full border border-white/16 bg-white/[0.05] px-4 text-sm text-[#F3F2EE] outline-none"
            />
            {cloudStatus && <p className="text-xs text-[#4ADE80]">{cloudStatus}</p>}
            <div className="flex gap-2">
              <button
                type="button"
                disabled={cloudBusy}
                onClick={async () => {
                  setCloudBusy(true);
                  const ok = await uploadCloudBackup(cloudPassphrase, prefs);
                  setCloudBusy(false);
                  setCloudStatus(ok ? 'Cloud backup saved' : 'Cloud backup failed');
                }}
                className="flex-1 rounded-full bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] py-2.5 text-xs font-semibold text-[#141519] disabled:opacity-50"
              >
                Backup
              </button>
              <button
                type="button"
                disabled={cloudBusy}
                onClick={async () => {
                  setCloudBusy(true);
                  const restored = await restoreCloudBackup(cloudPassphrase, prefs);
                  setCloudBusy(false);
                  if (restored) {
                    onUpdatePrefs(() => restored);
                    setCloudStatus('Cloud backup restored');
                  } else {
                    setCloudStatus('No backup found');
                  }
                }}
                className="flex-1 rounded-full border border-white/20 bg-white/[0.08] py-2.5 text-xs font-semibold text-[#F3F2EE] disabled:opacity-50"
              >
                Restore
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
