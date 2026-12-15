import React, { useState } from 'react';
import { ExternalLink, Monitor, Moon, RefreshCw, ShieldCheck, Smartphone, X } from 'lucide-react';
import { DownloadItem, SmartPrefs, WebTab } from '../types';
import { resolveInputToUrl, shouldBlockAd } from '../utils/storage';

interface WebAppViewProps {
  tab: WebTab;
  prefs: SmartPrefs;
  menuOpen: boolean;
  onCloseMenu: () => void;
  onUpdateTab: (id: string, updater: (t: WebTab) => WebTab) => void;
  onCloseTab: (id: string) => void;
  onOpenExternal: (url: string) => void;
  onToggleTrackpad: () => void;
  onToggleNightMode: () => void;
  onBookmarkTab: (tab: WebTab) => void;
  onStartDownload: (url: string) => void;
  onOpenDownloads: () => void;
  iframeRef: React.RefObject<HTMLIFrameElement | null>;
}

export const WebAppView: React.FC<WebAppViewProps> = ({
  tab,
  prefs,
  menuOpen,
  onCloseMenu,
  onUpdateTab,
  onCloseTab,
  onOpenExternal,
  onToggleTrackpad,
  onToggleNightMode,
  onBookmarkTab,
  onStartDownload,
  onOpenDownloads,
  iframeRef,
}) => {
  const [reloadNonce, setReloadNonce] = useState(0);
  const [showChangeLink, setShowChangeLink] = useState(false);
  const [linkInput, setLinkInput] = useState(tab.url);
  const [frameNotice, setFrameNotice] = useState(true);

  const isAdBlocked = shouldBlockAd(tab.url, prefs.adblock_enabled);

  return (
    <div className="relative flex h-full w-full flex-col bg-[#090C13] pb-[68px]">
      {/* Subtle WebApp top bar with status & quick actions */}
      <div className="flex h-10 shrink-0 items-center justify-between gap-2 border-b border-white/10 bg-[#0e1015] px-3 text-xs">
        <div className="flex min-w-0 items-center gap-2">
          <span className="truncate font-medium text-[#F3EBDA]">{tab.name}</span>
          <span className="hidden truncate text-[11px] text-white/45 sm:inline">{tab.url}</span>
        </div>

        <div className="flex shrink-0 items-center gap-1.5">
          {prefs.adblock_enabled && (
            <span
              title="AdBlocker Active"
              className="flex items-center gap-1 rounded-full bg-white/[0.06] px-2 py-0.5 text-[10px] text-[#4ADE80]"
            >
              <ShieldCheck className="h-3 w-3" />
              AdBlock
            </span>
          )}
          <button
            type="button"
            onClick={() => setReloadNonce((n) => n + 1)}
            title="Reload"
            className="rounded-full p-1.5 text-white/75 hover:bg-white/10"
          >
            <RefreshCw className="h-3.5 w-3.5" />
          </button>
          <button
            type="button"
            onClick={() => onOpenExternal(tab.url)}
            title="Open in new browser tab"
            className="flex items-center gap-1 rounded-full border border-white/15 bg-white/[0.05] px-2.5 py-1 text-[11px] text-[#F3EBDA] hover:bg-white/10"
          >
            <ExternalLink className="h-3 w-3" />
            <span>Open</span>
          </button>
        </div>
      </div>

      {/* Viewport */}
      <div className="relative flex-1 overflow-auto bg-white">
        {isAdBlocked ? (
          <div className="flex h-full w-full flex-col items-center justify-center bg-[#090C13] p-6 text-center">
            <ShieldCheck className="mb-3 h-10 w-10 text-[#4ADE80]" />
            <h3 className="text-base font-semibold text-[#F3EBDA]">Blocked by SmartWeb AdBlock</h3>
            <p className="mt-1 max-w-sm text-xs text-white/60">
              Requests to {tab.url} match the built-in ad-domain blocklist.
            </p>
          </div>
        ) : (
          <div
            className={`h-full transition-all ${tab.desktop ? 'min-w-[1280px]' : 'w-full'}`}
            style={prefs.night_mode ? { filter: 'invert(0.9) hue-rotate(180deg)' } : undefined}
          >
            <iframe
              key={`${tab.id}-${reloadNonce}`}
              ref={iframeRef}
              src={tab.url}
              title={tab.name}
              className="h-full w-full border-0"
              sandbox="allow-scripts allow-same-origin allow-forms allow-popups allow-downloads"
            />
          </div>
        )}

        {/* Helpful non-blocking banner in case target site blocks iframe embedding */}
        {frameNotice && !isAdBlocked && (
          <div className="absolute right-3 bottom-3 left-3 mx-auto flex max-w-md items-center justify-between gap-2 rounded-2xl border border-white/15 bg-[#0e1015]/92 px-3 py-2 text-[11.5px] text-[#F3F2EE] shadow-xl backdrop-blur-md">
            <span className="truncate">
              If a site refuses to embed, use <strong>Open</strong> to launch in a full browser tab.
            </span>
            <button
              type="button"
              onClick={() => setFrameNotice(false)}
              className="shrink-0 rounded-full p-1 text-white/60 hover:text-white"
              aria-label="Dismiss notice"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          </div>
        )}
      </div>

      {/* WebApp Menu Sheet */}
      {menuOpen && (
        <div
          className="fixed inset-0 z-40 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm"
          onClick={onCloseMenu}
        >
          <div
            className="flex w-full max-w-[380px] flex-col gap-2 rounded-[22px] border border-white/16 bg-[#0e1015]/95 p-4"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="mb-1 flex items-center justify-between">
              <span className="truncate text-[15.5px] font-medium text-[#F3EBDA]">{tab.name}</span>
              <button
                type="button"
                onClick={onCloseMenu}
                className="rounded-full border border-white/20 bg-white/[0.08] px-3 py-1 text-xs text-[#F3F2EE]"
              >
                Close
              </button>
            </div>

            {[
              {
                label: 'Reload / Refresh',
                onClick: () => {
                  setReloadNonce((n) => n + 1);
                  onCloseMenu();
                },
              },
              {
                label: 'Change Link',
                onClick: () => {
                  setLinkInput(tab.url);
                  setShowChangeLink(true);
                  onCloseMenu();
                },
              },
              {
                label: tab.desktop ? 'Switch to Mobile View' : 'Switch to Desktop View',
                icon: tab.desktop ? Smartphone : Monitor,
                onClick: () => {
                  onUpdateTab(tab.id, (t) => ({ ...t, desktop: !t.desktop }));
                  onCloseMenu();
                },
              },
              {
                label: `Night Mode: ${prefs.night_mode ? 'ON' : 'OFF'}`,
                icon: Moon,
                onClick: () => {
                  onToggleNightMode();
                  onCloseMenu();
                },
              },
              {
                label: 'Toggle Trackpad Mouse',
                onClick: () => {
                  onCloseMenu();
                  onToggleTrackpad();
                },
              },
              {
                label: 'Save Link to Apps',
                onClick: () => {
                  onBookmarkTab(tab);
                  onCloseMenu();
                },
              },
              {
                label: 'Download Current URL',
                onClick: () => {
                  onStartDownload(tab.url);
                  onCloseMenu();
                  onOpenDownloads();
                },
              },
              {
                label: 'Downloads Manager',
                onClick: () => {
                  onCloseMenu();
                  onOpenDownloads();
                },
              },
              {
                label: 'Open in External Browser',
                onClick: () => {
                  onCloseMenu();
                  onOpenExternal(tab.url);
                },
              },
              {
                label: 'Close Current WebApp',
                danger: true,
                onClick: () => {
                  onCloseMenu();
                  onCloseTab(tab.id);
                },
              },
            ].map((opt) => (
              <button
                key={opt.label}
                type="button"
                onClick={opt.onClick}
                className={`flex items-center justify-between rounded-full border px-4 py-2.5 text-left text-[13px] transition ${
                  opt.danger
                    ? 'border-[#f87171]/30 bg-[#f87171]/10 text-[#F87171] hover:bg-[#f87171]/20'
                    : 'border-white/10 bg-white/[0.04] text-[#F3F2EE] hover:bg-white/[0.09]'
                }`}
              >
                <span>{opt.label}</span>
              </button>
            ))}
          </div>
        </div>
      )}

      {/* Change Link Dialog */}
      {showChangeLink && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm"
          onClick={() => setShowChangeLink(false)}
        >
          <div
            className="flex w-full max-w-[380px] flex-col gap-3 rounded-[22px] border border-white/16 bg-[#0e1015]/95 p-4"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="text-[15px] font-medium text-[#F3EBDA]">Change Link</div>
            <input
              type="url"
              value={linkInput}
              onChange={(e) => setLinkInput(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter') {
                  const next = resolveInputToUrl(linkInput, prefs.search_engine);
                  if (next) {
                    onUpdateTab(tab.id, (t) => ({ ...t, url: next }));
                    setShowChangeLink(false);
                  }
                }
              }}
              className="h-[44px] rounded-full border border-white/16 bg-white/[0.05] px-4 text-sm text-[#F3F2EE] outline-none"
            />
            <div className="flex gap-2">
              <button
                type="button"
                onClick={() => setShowChangeLink(false)}
                className="flex-1 rounded-full bg-white/[0.08] py-2 text-xs text-white/75"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  const next = resolveInputToUrl(linkInput, prefs.search_engine);
                  if (next) {
                    onUpdateTab(tab.id, (t) => ({ ...t, url: next }));
                    setShowChangeLink(false);
                  }
                }}
                className="flex-1 rounded-full bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] py-2 text-xs font-semibold text-[#141519]"
              >
                Go
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

interface DownloadManagerModalProps {
  visible: boolean;
  downloads: DownloadItem[];
  onClose: () => void;
  onClearAll: () => void;
  onTogglePause: (id: number) => void;
  onCancel: (id: number) => void;
}

export const DownloadManagerModal: React.FC<DownloadManagerModalProps> = ({
  visible,
  downloads,
  onClose,
  onClearAll,
  onTogglePause,
  onCancel,
}) => {
  if (!visible) return null;

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm"
      onClick={onClose}
    >
      <div
        className="flex max-h-[82vh] w-full max-w-[440px] flex-col gap-3 rounded-[22px] border border-white/16 bg-[#14161B] p-5"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center justify-between">
          <span className="text-[16px] font-semibold text-white">Smart Download Manager</span>
          <div className="flex items-center gap-3">
            {downloads.length > 0 && (
              <button
                type="button"
                onClick={onClearAll}
                className="text-xs font-medium text-[#F87171]"
              >
                Clear All
              </button>
            )}
            <button
              type="button"
              onClick={onClose}
              className="rounded-full border border-white/20 bg-white/10 px-3 py-1 text-xs text-white"
            >
              Close
            </button>
          </div>
        </div>

        <div className="flex flex-col gap-2.5 overflow-y-auto">
          {downloads.length === 0 ? (
            <p className="py-8 text-center text-sm text-[#94A3B8]">No downloads yet</p>
          ) : (
            downloads.map((item) => (
              <div
                key={item.id}
                className="flex flex-col gap-1.5 rounded-xl border border-white/10 bg-[#1D2028] p-3.5"
              >
                <div className="truncate text-[13.5px] font-medium text-white">{item.fileName}</div>
                <div className="text-xs text-[#60A5FA] tabular-nums">
                  {item.status} • {item.progress}% • {item.speedText}
                </div>
                <div className="h-1.5 w-full overflow-hidden rounded-full bg-white/10">
                  <div
                    className="h-full rounded-full bg-[#38BDF8] transition-all"
                    style={{ width: `${item.progress}%` }}
                  />
                </div>
                <div className="mt-1 flex items-center gap-4 text-xs">
                  {item.status === 'Completed' ? (
                    <a
                      href={item.url}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="font-medium text-[#34D399]"
                    >
                      ▶ Open Link
                    </a>
                  ) : (
                    <>
                      <button
                        type="button"
                        onClick={() => onTogglePause(item.id)}
                        className="font-medium text-[#FBBF24]"
                      >
                        {item.status === 'Paused' ? '▶ Resume' : '❚❚ Pause'}
                      </button>
                      <button
                        type="button"
                        onClick={() => onCancel(item.id)}
                        className="font-medium text-[#F87171]"
                      >
                        ✕ Cancel
                      </button>
                    </>
                  )}
                </div>
              </div>
            ))
          )}
        </div>
      </div>
    </div>
  );
};
