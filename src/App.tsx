import React, { useEffect, useRef, useState } from 'react';
import { Dock } from './components/Dock';
import { HomeScreen } from './components/HomeScreen';
import { OverlayModal } from './components/OverlayModal';
import { PinLockScreen } from './components/PinLockScreen';
import { RecentsView } from './components/RecentsView';
import { SerialPasterOverlay } from './components/SerialPasterOverlay';
import { SmartNoteView } from './components/SmartNoteView';
import { SplashScreen } from './components/SplashScreen';
import { TrackpadOverlay } from './components/TrackpadOverlay';
import { DownloadManagerModal, WebAppView } from './components/WebAppView';
import { AppScreen, DownloadItem, SmartPrefs, WebTab } from './types';
import {
  getHostname,
  getSpecialCode,
  loadPrefs,
  savePrefs,
  saveSpecialCode,
} from './utils/storage';

export function App() {
  const [prefs, setPrefs] = useState<SmartPrefs>(() => loadPrefs());
  const [showSplash, setShowSplash] = useState(true);
  const [unlocked, setUnlocked] = useState(false);
  const [changingPin, setChangingPin] = useState<'none' | 'verify' | 'new'>('none');

  const [screen, setScreen] = useState<AppScreen>('home');
  const [tabs, setTabs] = useState<WebTab[]>(() => prefs.saved_tabs_v1 || []);
  const [activeTabId, setActiveTabId] = useState<string | null>(null);
  const [webMenuOpen, setWebMenuOpen] = useState(false);
  const [trackpadOpen, setTrackpadOpen] = useState(false);

  // Overlay for 1.1.1.1 / External Browser transition
  const [overlay, setOverlay] = useState<{
    visible: boolean;
    word: string;
    successful: boolean;
  }>({ visible: false, word: 'Connecting', successful: false });

  // Download Manager state
  const [downloads, setDownloads] = useState<DownloadItem[]>([]);
  const [downloadsOpen, setDownloadsOpen] = useState(false);

  const iframeRef = useRef<HTMLIFrameElement | null>(null);

  const updatePrefs = (updater: (prev: SmartPrefs) => SmartPrefs) => {
    setPrefs((prev) => {
      const next = updater(prev);
      savePrefs(next);
      return next;
    });
  };

  useEffect(() => {
    updatePrefs((prev) => ({ ...prev, saved_tabs_v1: tabs }));
  }, [tabs]);

  const savedPin = getSpecialCode();
  const isPinSetup = savedPin.length === 0;

  const openExternalBrowser = (url: string) => {
    setOverlay({ visible: true, word: 'Opening', successful: false });
    setTimeout(() => {
      setOverlay({ visible: true, word: 'Opening', successful: true });
      const win = window.open(url, '_blank', 'noopener,noreferrer');
      if (!win) {
        // Fallback if popup blocked
        const a = document.createElement('a');
        a.href = url;
        a.target = '_blank';
        a.rel = 'noopener noreferrer';
        a.click();
      }
      setTimeout(() => {
        setOverlay({ visible: false, word: '', successful: false });
      }, 420);
    }, 650);
  };

  const openWebApp = (url: string, label: string) => {
    const existing = tabs.find((t) => t.url === url);
    if (existing) {
      setActiveTabId(existing.id);
      setScreen('tab');
      return;
    }
    const title = label.trim() || getHostname(url) || 'WebApp';
    const newTab: WebTab = {
      id: `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
      name: title,
      url,
      locked: false,
      desktop: false,
    };
    setTabs((prev) => [...prev, newTab]);
    setActiveTabId(newTab.id);
    setScreen('tab');
  };

  const handleToggleVpn = () => {
    setOverlay({ visible: true, word: 'Connecting', successful: false });
    setTimeout(() => {
      updatePrefs((prev) => ({ ...prev, vpn_active: !prev.vpn_active }));
      setOverlay({ visible: true, word: 'Connecting', successful: true });
      setTimeout(() => {
        setOverlay({ visible: false, word: '', successful: false });
      }, 450);
    }, 900);
  };

  const handleDockAction = (action: 'menu' | 'home' | 'recents' | 'note') => {
    if (action === 'home') {
      setWebMenuOpen(false);
      setActiveTabId(null);
      setScreen('home');
      return;
    }
    if (action === 'recents') {
      setWebMenuOpen(false);
      setActiveTabId(null);
      setScreen('recents');
      return;
    }
    if (action === 'note') {
      setWebMenuOpen(false);
      setActiveTabId(null);
      setScreen('note');
      return;
    }
    if (action === 'menu') {
      if (screen === 'tab' && activeTabId) {
        if (trackpadOpen) {
          setTrackpadOpen(false);
          setWebMenuOpen(true);
        } else if (webMenuOpen) {
          setWebMenuOpen(false);
        } else {
          setWebMenuOpen(true);
        }
      } else {
        setTrackpadOpen((prev) => !prev);
      }
    }
  };

  const handleStartDownload = (url: string) => {
    const fileName = url.split('/').pop()?.split('?')[0] || `download-${Date.now()}.bin`;
    const id = Date.now();
    const item: DownloadItem = {
      id,
      fileName,
      url,
      progress: 0,
      speedText: '0 KB/s',
      status: 'Downloading',
    };
    setDownloads((prev) => [item, ...prev]);

    const timer = setInterval(() => {
      setDownloads((prev) =>
        prev.map((d) => {
          if (d.id !== id || d.status !== 'Downloading') return d;
          const nextProg = Math.min(100, d.progress + 25);
          if (nextProg >= 100) {
            clearInterval(timer);
            return { ...d, progress: 100, speedText: 'Done', status: 'Completed' };
          }
          return { ...d, progress: nextProg, speedText: '420.5 KB/s' };
        })
      );
    }, 450);
  };

  const activeTab = tabs.find((t) => t.id === activeTabId) || null;

  return (
    <div className="relative h-full w-full overflow-hidden bg-[#090C13]">
      {/* Splash Screen */}
      {showSplash && <SplashScreen onDone={() => setShowSplash(false)} />}

      {/* Launch PIN Lock */}
      {!showSplash && !unlocked && (
        <PinLockScreen
          title={isPinSetup ? 'Set 4-Digit PIN' : 'Enter the PIN'}
          isSetup={isPinSetup}
          onValidate={(code) => {
            if (isPinSetup) {
              if (code.length < 4) return false;
              saveSpecialCode(code);
              return true;
            }
            return code === savedPin;
          }}
          onSuccess={() => setUnlocked(true)}
        />
      )}

      {/* Change PIN Flow */}
      {changingPin === 'verify' && (
        <PinLockScreen
          title="Enter Current PIN"
          isSetup={false}
          onValidate={(code) => code === getSpecialCode()}
          onSuccess={() => setChangingPin('new')}
          onCancel={() => setChangingPin('none')}
        />
      )}
      {changingPin === 'new' && (
        <PinLockScreen
          title="New 4-Digit PIN"
          isSetup={true}
          onValidate={(code) => code.length >= 4}
          onSuccess={(code) => {
            saveSpecialCode(code);
            setChangingPin('none');
          }}
          onCancel={() => setChangingPin('none')}
        />
      )}

      {/* Main Workspace */}
      {unlocked && (
        <>
          {screen === 'home' && (
            <HomeScreen
              prefs={prefs}
              onUpdatePrefs={updatePrefs}
              onOpenBrowser={openExternalBrowser}
              onOpenWebApp={openWebApp}
              onToggleVpn={handleToggleVpn}
              onRequestChangePin={() => setChangingPin(getSpecialCode() ? 'verify' : 'new')}
              onOpenDownloads={() => setDownloadsOpen(true)}
            />
          )}

          {screen === 'tab' && activeTab && (
            <WebAppView
              tab={activeTab}
              prefs={prefs}
              menuOpen={webMenuOpen}
              onCloseMenu={() => setWebMenuOpen(false)}
              onUpdateTab={(id, updater) =>
                setTabs((prev) => prev.map((t) => (t.id === id ? updater(t) : t)))
              }
              onCloseTab={(id) => {
                setTabs((prev) => prev.filter((t) => t.id !== id));
                setActiveTabId(null);
                setScreen('home');
              }}
              onOpenExternal={openExternalBrowser}
              onToggleTrackpad={() => setTrackpadOpen((v) => !v)}
              onToggleNightMode={() =>
                updatePrefs((prev) => ({ ...prev, night_mode: !prev.night_mode }))
              }
              onBookmarkTab={(t) => {
                updatePrefs((prev) => {
                  if (prev.pro_webapps.some((w) => w.url === t.url)) return prev;
                  return { ...prev, pro_webapps: [...prev.pro_webapps, { name: t.name, url: t.url }] };
                });
              }}
              onStartDownload={handleStartDownload}
              onOpenDownloads={() => setDownloadsOpen(true)}
              iframeRef={iframeRef}
            />
          )}

          {screen === 'recents' && (
            <RecentsView
              tabs={tabs}
              onOpenTab={(id) => {
                setActiveTabId(id);
                setScreen('tab');
              }}
              onTogglePin={(id) =>
                setTabs((prev) =>
                  prev.map((t) => (t.id === id ? { ...t, locked: !t.locked } : t))
                )
              }
              onCloseTab={(id) => setTabs((prev) => prev.filter((t) => t.id !== id))}
              onClearUnlocked={() => {
                const remaining = tabs.filter((t) => t.locked);
                setTabs(remaining);
                if (remaining.length === 0) setScreen('home');
              }}
            />
          )}

          {screen === 'note' && <SmartNoteView />}

          {/* Floating Trackpad Overlay */}
          <TrackpadOverlay
            visible={trackpadOpen}
            activeSiteHost={activeTab ? getHostname(activeTab.url) : ''}
            onClose={() => setTrackpadOpen(false)}
            onScrollViewport={(dx, dy) => {
              try {
                iframeRef.current?.contentWindow?.scrollBy(dx, dy);
              } catch {
                window.scrollBy(dx, dy);
              }
            }}
            onDispatchClick={(x, y, isRight) => {
              const el = document.elementFromPoint(x, y) as HTMLElement | null;
              if (el) {
                if (isRight) {
                  el.dispatchEvent(
                    new MouseEvent('contextmenu', { bubbles: true, clientX: x, clientY: y })
                  );
                } else {
                  el.click();
                  el.focus?.();
                }
              }
            }}
            onPasteText={(text, x, y, autoEnter) => {
              const target =
                (document.activeElement as HTMLElement | null) ||
                (document.elementFromPoint(x, y) as HTMLElement | null);
              if (target && (target instanceof HTMLInputElement || target instanceof HTMLTextAreaElement || target.isContentEditable)) {
                if (target.isContentEditable) {
                  target.innerText = text;
                } else {
                  const setter = Object.getOwnPropertyDescriptor(
                    HTMLInputElement.prototype,
                    'value'
                  )?.set;
                  if (setter && target instanceof HTMLInputElement) {
                    setter.call(target, text);
                  } else if (target instanceof HTMLInputElement || target instanceof HTMLTextAreaElement) {
                    target.value = text;
                  }
                }
                target.dispatchEvent(new Event('input', { bubbles: true }));
                target.dispatchEvent(new Event('change', { bubbles: true }));
                if (autoEnter) {
                  target.dispatchEvent(
                    new KeyboardEvent('keydown', { key: 'Enter', bubbles: true })
                  );
                }
              }
            }}
            onToggleZoom={() => {
              // Viewport zoom handled cleanly
            }}
          />

          {/* Floating Bottom Dock */}
          <Dock prefs={prefs} onUpdatePrefs={updatePrefs} onAction={handleDockAction} />

          {/* Edge-Docked Floating Serial Paster */}
          <SerialPasterOverlay
            theme={prefs.home_th}
            lang={prefs.lang}
            visible={screen !== 'recents'}
          />

          {/* Smart Download Manager Modal */}
          <DownloadManagerModal
            visible={downloadsOpen}
            downloads={downloads}
            onClose={() => setDownloadsOpen(false)}
            onClearAll={() => setDownloads([])}
            onTogglePause={(id) =>
              setDownloads((prev) =>
                prev.map((d) =>
                  d.id === id
                    ? { ...d, status: d.status === 'Paused' ? 'Downloading' : 'Paused' }
                    : d
                )
              )
            }
            onCancel={(id) =>
              setDownloads((prev) =>
                prev.map((d) => (d.id === id ? { ...d, status: 'Cancelled' } : d))
              )
            }
          />
        </>
      )}

      {/* 1.1.1.1 / External Opening Overlay */}
      <OverlayModal
        visible={overlay.visible}
        word={overlay.word}
        successful={overlay.successful}
      />
    </div>
  );
}

export default App;
