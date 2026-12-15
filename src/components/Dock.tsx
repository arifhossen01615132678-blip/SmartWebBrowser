import React, { useRef, useState } from 'react';
import { DockBarStyle, DockEdgeSide, DockIconPack, SmartPrefs } from '../types';

interface DockProps {
  prefs: SmartPrefs;
  onUpdatePrefs: (updater: (prev: SmartPrefs) => SmartPrefs) => void;
  onAction: (action: 'menu' | 'home' | 'recents' | 'note') => void;
}

const ICON_PACKS: Record<DockIconPack, { label: string; paths: string[] }> = {
  classic: {
    label: 'Classic',
    paths: [
      'M4 7h16M4 12h16M4 17h16',
      'm3 10 9-7 9 7M5 10v10h14V10',
      'M6 6h12v12H6z',
      'M12 20h9M16.5 3.5a2 2 0 0 1 3 3L7 19l-4 1 1-4Z',
      'm6 9 6 6 6-6',
    ],
  },
  round: {
    label: 'Rounded',
    paths: [
      'M5 8h8M5 12h14M11 16h8',
      'M12 3a7 7 0 0 1 7 7v8a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-8a7 7 0 0 1 7-7Z',
      'M12 5a7 7 0 1 0 0 14 7 7 0 0 0 0-14Z',
      'M6 4h12v16l-6-4-6 4Z',
      'M12 6v12m-5-5 5 5 5-5',
    ],
  },
  geo: {
    label: 'Minimal Geo',
    paths: [
      'M5 7h4v4H5zM15 7h4v4h-4zM5 15h4v4H5zM15 15h4v4h-4z',
      'M12 4 4 12l8 8 8-8Z',
      'M4 7h11v11H4zM9 4h11v11',
      'M4 5h16M4 11h16M4 17h10',
      'M6 8h12l-6 9Z',
    ],
  },
  sharp: {
    label: 'Tech Sharp',
    paths: [
      'M3 6h18l-3 6H6l-3 6h18',
      'M12 3 3 11h3v9h12v-9h3L12 3Z',
      'M5 5h6v6H5zM13 13h6v6h-6zM13 5h6M5 19h6',
      'M4 4h12l4 4v12H4V4Zm4 10h8',
      'M5 8h14l-7 8-7-8Z',
    ],
  },
  soft: {
    label: 'Soft Loop',
    paths: [
      'M6 8a2 2 0 1 0 0 .1M12 8a2 2 0 1 0 0 .1M6 16h12',
      'M5 11c0-4 3-7 7-7s7 3 7 7v6a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3v-6Z',
      'M7 8a4 4 0 0 1 4-4h2a4 4 0 0 1 4 4v8a4 4 0 0 1-4 4h-2a4 4 0 0 1-4-4Z',
      'M7 6h10a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H9l-4 2V8a2 2 0 0 1 2-2Z',
      'M7 10c2 3 8 3 10 0',
    ],
  },
  mini: {
    label: 'Compact Line',
    paths: [
      'M6 9h12M6 15h8',
      'M5 12 12 6l7 6M8 10v8h8v-8',
      'M8 8h8v8H8z',
      'M7 17 17 7M12 17h5',
      'M8 10l4 4 4-4',
    ],
  },
};

const BAR_STYLES: { id: DockBarStyle; label: string }[] = [
  { id: 'pill', label: 'Glass Pill' },
  { id: 'icons', label: 'Icons Only' },
  { id: 'box', label: 'Sleek Box' },
  { id: 'rim', label: 'Double Rim' },
  { id: 'glow', label: 'Champagne Glow' },
  { id: 'split', label: 'Split Capsule' },
  { id: 'frost', label: 'Frosted Bar' },
  { id: 'neon', label: 'Neon Edge' },
  { id: 'ribbon', label: 'Glass Ribbon' },
];

export const Dock: React.FC<DockProps> = ({ prefs, onUpdatePrefs, onAction }) => {
  const [hidden, setHidden] = useState(false);
  const [showSettings, setShowSettings] = useState(false);
  const [openSec, setOpenSec] = useState<'size' | 'icon' | 'bar' | 'nav'>('size');
  const [edgeTop, setEdgeTop] = useState<number>(() => Math.round(window.innerHeight * 0.72));

  const holdTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const heldRef = useRef(false);

  // Edge drag state
  const dragRef = useRef({ active: false, moved: false, sx: 0, sy: 0, startTop: 0 });

  const actions: ('menu' | 'home' | 'recents' | 'note' | 'hide')[] = [
    'menu',
    'home',
    'recents',
    'note',
    'hide',
  ];
  const paths = ICON_PACKS[prefs.dock_ic]?.paths || ICON_PACKS.classic.paths;

  const dockStyleClasses = (() => {
    switch (prefs.dock_br) {
      case 'icons':
        return 'bg-transparent border-transparent shadow-none';
      case 'box':
        return 'rounded-[14px] bg-[#101218]/65 border border-white/42 shadow-[0_0_0_1px_rgba(0,0,0,0.3)]';
      case 'rim':
        return 'rounded-full bg-[#101218]/60 border border-[#F3EBDA]/60 shadow-[inset_0_0_0_3px_rgba(16,18,24,0.7),0_0_0_1px_rgba(0,0,0,0.35)]';
      case 'glow':
        return 'rounded-full bg-[#181614]/65 border border-[#F3EBDA]/68 shadow-[0_6px_22px_rgba(243,235,218,0.24),0_0_0_1px_rgba(0,0,0,0.35)]';
      case 'split':
        return 'bg-transparent border-transparent shadow-none gap-1.5';
      case 'frost':
        return 'rounded-full border border-white/58 bg-gradient-to-br from-white/22 to-[#181c26]/55 backdrop-blur-md';
      case 'neon':
        return 'rounded-full bg-[#0c1018]/75 border border-[#5eead4]/75 shadow-[0_0_16px_rgba(94,234,212,0.3)]';
      case 'ribbon':
        return 'rounded-tl-[22px] rounded-tr-[8px] rounded-br-[22px] rounded-bl-[8px] border border-[#F3EBDA]/50 bg-gradient-to-r from-[#1e1a18]/75 to-[#121620]/65';
      default:
        return 'rounded-full bg-[#101218]/58 border border-white/42 shadow-[0_0_0_1px_rgba(0,0,0,0.3)] backdrop-blur-md';
    }
  })();

  const handleBtnDown = (act: string) => {
    heldRef.current = false;
    if (act === 'hide') return;
    holdTimerRef.current = setTimeout(() => {
      heldRef.current = true;
      setShowSettings(true);
    }, 450);
  };

  const handleBtnUp = (act: 'menu' | 'home' | 'recents' | 'note' | 'hide') => {
    if (holdTimerRef.current) {
      clearTimeout(holdTimerRef.current);
      holdTimerRef.current = null;
    }
    if (heldRef.current) return;
    if (act === 'hide') {
      setShowSettings(false);
      setHidden(true);
    } else {
      onAction(act);
    }
  };

  const handleBtnCancel = () => {
    if (holdTimerRef.current) {
      clearTimeout(holdTimerRef.current);
      holdTimerRef.current = null;
    }
  };

  return (
    <>
      {/* Bar Settings Panel */}
      {showSettings && (
        <div
          className="fixed inset-0 z-30"
          onClick={() => setShowSettings(false)}
        >
          <div
            className="fixed bottom-[86px] left-1/2 z-40 max-h-[64vh] w-[90%] max-w-[380px] -translate-x-1/2 overflow-y-auto rounded-[22px] border border-white/16 bg-[#0e1015]/95 p-3.5 shadow-2xl backdrop-blur-md"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="mb-2.5 flex items-center justify-between text-[15px] font-medium text-[#F3EBDA]">
              <span>Bar Settings</span>
              <button
                type="button"
                onClick={() => setShowSettings(false)}
                className="rounded-full border border-white/22 bg-white/[0.08] px-3 py-1 text-xs text-[#F3F2EE]"
              >
                Done
              </button>
            </div>

            <div className="flex flex-col gap-1">
              {/* Bar Size */}
              <button
                type="button"
                onClick={() => setOpenSec('size')}
                className={`flex w-full items-center justify-between rounded-xl px-3 py-2.5 text-left text-[13.5px] ${
                  openSec === 'size'
                    ? 'border border-[#F3EBDA]/32 bg-white/[0.08] text-[#F3EBDA]'
                    : 'text-[#F3F2EE]'
                }`}
              >
                <span>Bar Size</span>
                <span>›</span>
              </button>
              {openSec === 'size' && (
                <div className="ml-3 flex flex-col gap-2 border-l border-[#ece2cd]/24 pl-2.5 py-1.5">
                  <label className="text-xs text-[#DCDAD3]">
                    <div className="mb-1 flex justify-between">
                      <span>Height</span>
                      <span>{prefs.dock_bh_int}px</span>
                    </div>
                    <input
                      type="range"
                      min={2}
                      max={22}
                      value={prefs.dock_bh_int}
                      onChange={(e) =>
                        onUpdatePrefs((prev) => ({ ...prev, dock_bh_int: Number(e.target.value) }))
                      }
                      className="w-full accent-[#F3EBDA]"
                    />
                  </label>
                  <label className="text-xs text-[#DCDAD3]">
                    <div className="mb-1 flex justify-between">
                      <span>Width</span>
                      <span>{prefs.dock_bw_int}%</span>
                    </div>
                    <input
                      type="range"
                      min={58}
                      max={98}
                      value={prefs.dock_bw_int}
                      onChange={(e) =>
                        onUpdatePrefs((prev) => ({ ...prev, dock_bw_int: Number(e.target.value) }))
                      }
                      className="w-full accent-[#F3EBDA]"
                    />
                  </label>
                </div>
              )}

              {/* Icon Style */}
              <button
                type="button"
                onClick={() => setOpenSec('icon')}
                className={`flex w-full items-center justify-between rounded-xl px-3 py-2.5 text-left text-[13.5px] ${
                  openSec === 'icon'
                    ? 'border border-[#F3EBDA]/32 bg-white/[0.08] text-[#F3EBDA]'
                    : 'text-[#F3F2EE]'
                }`}
              >
                <span>Icon Style</span>
                <span>›</span>
              </button>
              {openSec === 'icon' && (
                <div className="ml-3 flex flex-col gap-1 border-l border-[#ece2cd]/24 pl-2.5 py-1">
                  {(Object.keys(ICON_PACKS) as DockIconPack[]).map((id) => (
                    <button
                      key={id}
                      type="button"
                      onClick={() => onUpdatePrefs((prev) => ({ ...prev, dock_ic: id }))}
                      className={`rounded-xl px-3 py-2 text-left text-[13px] ${
                        prefs.dock_ic === id
                          ? 'bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] font-semibold text-[#141519]'
                          : 'text-[#DCDAD3] hover:bg-white/5'
                      }`}
                    >
                      {ICON_PACKS[id].label}
                    </button>
                  ))}
                </div>
              )}

              {/* Bar Style */}
              <button
                type="button"
                onClick={() => setOpenSec('bar')}
                className={`flex w-full items-center justify-between rounded-xl px-3 py-2.5 text-left text-[13.5px] ${
                  openSec === 'bar'
                    ? 'border border-[#F3EBDA]/32 bg-white/[0.08] text-[#F3EBDA]'
                    : 'text-[#F3F2EE]'
                }`}
              >
                <span>Bar Style</span>
                <span>›</span>
              </button>
              {openSec === 'bar' && (
                <div className="ml-3 flex flex-col gap-1 border-l border-[#ece2cd]/24 pl-2.5 py-1">
                  {BAR_STYLES.map((st) => (
                    <button
                      key={st.id}
                      type="button"
                      onClick={() => onUpdatePrefs((prev) => ({ ...prev, dock_br: st.id }))}
                      className={`rounded-xl px-3 py-2 text-left text-[13px] ${
                        prefs.dock_br === st.id
                          ? 'bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] font-semibold text-[#141519]'
                          : 'text-[#DCDAD3] hover:bg-white/5'
                      }`}
                    >
                      {st.label}
                    </button>
                  ))}
                </div>
              )}

              {/* Navigation Edge */}
              <button
                type="button"
                onClick={() => setOpenSec('nav')}
                className={`flex w-full items-center justify-between rounded-xl px-3 py-2.5 text-left text-[13.5px] ${
                  openSec === 'nav'
                    ? 'border border-[#F3EBDA]/32 bg-white/[0.08] text-[#F3EBDA]'
                    : 'text-[#F3F2EE]'
                }`}
              >
                <span>Navigation</span>
                <span>›</span>
              </button>
              {openSec === 'nav' && (
                <div className="ml-3 flex flex-col gap-1 border-l border-[#ece2cd]/24 pl-2.5 py-1">
                  {(
                    [
                      ['left', 'Left Edge Line'],
                      ['right', 'Right Edge Line'],
                    ] as [DockEdgeSide, string][]
                  ).map(([side, label]) => (
                    <button
                      key={side}
                      type="button"
                      onClick={() => onUpdatePrefs((prev) => ({ ...prev, dock_sd: side }))}
                      className={`rounded-xl px-3 py-2 text-left text-[13px] ${
                        prefs.dock_sd === side
                          ? 'bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] font-semibold text-[#141519]'
                          : 'text-[#DCDAD3] hover:bg-white/5'
                      }`}
                    >
                      {label}
                    </button>
                  ))}
                </div>
              )}
            </div>
          </div>
        </div>
      )}

      {/* Floating Dock */}
      <div
        className={`fixed bottom-2 left-1/2 z-30 min-w-[245px] max-w-[440px] -translate-x-1/2 transition-all duration-200 ${
          hidden ? 'pointer-events-none translate-y-9 opacity-0' : 'translate-y-0 opacity-100'
        }`}
        style={{ width: `${prefs.dock_bw_int}%` }}
      >
        <div
          className={`flex items-center justify-between px-2.5 ${dockStyleClasses}`}
          style={{ paddingTop: `${prefs.dock_bh_int}px`, paddingBottom: `${prefs.dock_bh_int}px` }}
        >
          {actions.map((act, idx) => (
            <button
              key={act}
              type="button"
              title={
                act === 'menu'
                  ? 'Menu / Trackpad (Hold for Bar Settings)'
                  : act === 'hide'
                    ? 'Hide Dock'
                    : `${act.charAt(0).toUpperCase() + act.slice(1)} (Hold for Bar Settings)`
              }
              onPointerDown={() => handleBtnDown(act)}
              onPointerUp={() => handleBtnUp(act)}
              onPointerCancel={handleBtnCancel}
              onContextMenu={(e) => {
                e.preventDefault();
                if (act !== 'hide') setShowSettings(true);
              }}
              className={`flex h-10 w-10 shrink-0 select-none items-center justify-center border border-white/42 text-white transition active:scale-90 active:bg-white/25 ${
                prefs.dock_br === 'split'
                  ? 'rounded-[13px] bg-[#101218]/65'
                  : 'rounded-full bg-[#101218]/45'
              }`}
            >
              <svg
                width="19"
                height="19"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth="2"
                strokeLinecap="round"
                strokeLinejoin="round"
              >
                <path d={paths[idx]} />
              </svg>
            </button>
          ))}
        </div>
      </div>

      {/* Edge Line Handle when Dock is hidden */}
      {hidden && (
        <button
          type="button"
          aria-label="Show dock bar"
          onPointerDown={(e) => {
            dragRef.current = {
              active: true,
              moved: false,
              sx: e.clientX,
              sy: e.clientY,
              startTop: edgeTop,
            };
            (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
          }}
          onPointerMove={(e) => {
            if (!dragRef.current.active) return;
            if (
              Math.abs(e.clientX - dragRef.current.sx) > 8 ||
              Math.abs(e.clientY - dragRef.current.sy) > 8
            ) {
              dragRef.current.moved = true;
            }
            if (!dragRef.current.moved) return;
            const maxTop = window.innerHeight - 84;
            setEdgeTop(
              Math.max(16, Math.min(maxTop, dragRef.current.startTop + (e.clientY - dragRef.current.sy)))
            );
            const newSide: DockEdgeSide = e.clientX < window.innerWidth / 2 ? 'left' : 'right';
            if (newSide !== prefs.dock_sd) {
              onUpdatePrefs((prev) => ({ ...prev, dock_sd: newSide }));
            }
          }}
          onPointerUp={() => {
            const wasMoved = dragRef.current.moved;
            dragRef.current.active = false;
            if (!wasMoved) setHidden(false);
          }}
          style={{ top: `${edgeTop}px` }}
          className={`fixed z-30 h-[68px] w-[8px] touch-none border border-white/52 bg-[#F3EBDA]/90 shadow-[0_0_0_1px_rgba(0,0,0,0.35),0_4px_14px_rgba(0,0,0,0.4)] ${
            prefs.dock_sd === 'left'
              ? 'left-0 rounded-r-full border-l-0'
              : 'right-0 rounded-l-full border-r-0'
          }`}
        />
      )}
    </>
  );
};
