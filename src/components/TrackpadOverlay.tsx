import React, { useEffect, useRef, useState } from 'react';
import { TrackpadPrefs } from '../types';
import { loadTrackpadPrefs, saveTrackpadPrefs } from '../utils/storage';

interface TrackpadOverlayProps {
  visible: boolean;
  activeSiteHost: string;
  onClose: () => void;
  onScrollViewport: (dx: number, dy: number) => void;
  onDispatchClick: (x: number, y: number, isRightClick: boolean) => void;
  onPasteText: (text: string, cursorX: number, cursorY: number, autoEnter: boolean) => void;
  onToggleZoom: (zoomed: boolean) => void;
}

export const TrackpadOverlay: React.FC<TrackpadOverlayProps> = ({
  visible,
  activeSiteHost,
  onClose,
  onScrollViewport,
  onDispatchClick,
  onPasteText,
  onToggleZoom,
}) => {
  const [tp, setTp] = useState<TrackpadPrefs>(() => loadTrackpadPrefs());
  const [minimized, setMinimized] = useState(false);
  const [pointerPos, setPointerPos] = useState<{ x: number; y: number }>(() => ({
    x: Math.round(window.innerWidth * 0.5),
    y: Math.round(window.innerHeight * 0.42),
  }));
  const [autoPasteQueue, setAutoPasteQueue] = useState<string[]>([]);
  const [autoPasteIdx, setAutoPasteIdx] = useState(0);
  const [showQueueModal, setShowQueueModal] = useState(false);
  const [queueInput, setQueueInput] = useState('');
  const [showSettings, setShowSettings] = useState(false);
  const [openGroup, setOpenGroup] = useState<number | null>(0);
  const [zoomed, setZoomed] = useState(false);

  const hideTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const padDragRef = useRef({ active: false, lastX: 0, lastY: 0, moved: false });
  const resizeDragRef = useRef({ active: false, sx: 0, sy: 0, sw: 220, sh: 225 });
  const moveDragRef = useRef({ active: false, dx: 0, dy: 0 });
  const wheelDragRef = useRef({ active: false, ly: 0 });
  const panDragRef = useRef({ active: false, lx: 0, ly: 0 });
  const edgeDragRef = useRef({ active: false, moved: false, sx: 0, sy: 0, dx: 0, dy: 0 });
  const lastPlusTapRef = useRef(0);
  const lastAreaTapRef = useRef(0);
  const lastZoomTapRef = useRef(0);

  const updateTp = (updater: (prev: TrackpadPrefs) => TrackpadPrefs) => {
    setTp((prev) => {
      const next = updater(prev);
      saveTrackpadPrefs(next);
      return next;
    });
  };

  const resetAutoHide = (seconds = tp.autoHideSeconds) => {
    if (hideTimerRef.current) clearTimeout(hideTimerRef.current);
    if (seconds > 0 && visible && !minimized) {
      hideTimerRef.current = setTimeout(() => {
        setMinimized(true);
      }, seconds * 1000);
    }
  };

  useEffect(() => {
    if (visible && !minimized) {
      resetAutoHide();
    }
    return () => {
      if (hideTimerRef.current) clearTimeout(hideTimerRef.current);
    };
  }, [visible, minimized, tp.autoHideSeconds]);

  if (!visible) return null;

  const defaultX = tp.x >= 0 ? tp.x : Math.max(12, window.innerWidth - tp.width - 16);
  const defaultY = tp.y >= 0 ? tp.y : Math.max(16, window.innerHeight - tp.height - 84);
  const cursorPx = tp.cursorSizeStage === 0 ? 18 : tp.cursorSizeStage === 2 ? 32 : 24;
  const autoEnterForSite = !!(activeSiteHost && tp.autoEnterSites[activeSiteHost]);

  const handlePasteClick = async () => {
    resetAutoHide();
    if (autoPasteQueue.length > 0 && autoPasteIdx < autoPasteQueue.length) {
      const text = autoPasteQueue[autoPasteIdx];
      onPasteText(text, pointerPos.x, pointerPos.y, autoEnterForSite);
      const nextIdx = autoPasteIdx + 1;
      if (nextIdx >= autoPasteQueue.length) {
        setAutoPasteQueue([]);
        setAutoPasteIdx(0);
      } else {
        setAutoPasteIdx(nextIdx);
      }
      return;
    }
    try {
      const clip = await navigator.clipboard.readText();
      if (clip) onPasteText(clip, pointerPos.x, pointerPos.y, autoEnterForSite);
    } catch {
      setShowQueueModal(true);
    }
  };

  const renderCursorSvg = () => {
    if (tp.cursorDesign === 1) {
      return (
        <svg width={cursorPx} height={cursorPx} viewBox="0 0 72 72">
          <circle cx="36" cy="36" r="24" fill="none" stroke="#FFFFFF" strokeWidth="5" />
          <circle cx="36" cy="36" r="10" fill="#38BDF8" />
        </svg>
      );
    }
    if (tp.cursorDesign === 2) {
      return (
        <svg width={cursorPx} height={cursorPx} viewBox="0 0 72 72">
          <circle cx="36" cy="36" r="22" fill="none" stroke="#FFFFFF" strokeWidth="4.5" />
          <line x1="36" y1="6" x2="36" y2="66" stroke="#FFFFFF" strokeWidth="4" />
          <line x1="6" y1="36" x2="66" y2="36" stroke="#FFFFFF" strokeWidth="4" />
        </svg>
      );
    }
    if (tp.cursorDesign === 3) {
      return (
        <svg width={cursorPx} height={cursorPx} viewBox="0 0 72 72">
          <circle cx="36" cy="36" r="16" fill="#38BDF8" stroke="#FFFFFF" strokeWidth="5" />
        </svg>
      );
    }
    return (
      <svg width={cursorPx} height={cursorPx} viewBox="0 0 24 24">
        <path
          d="M4,2 L20,12 L13,14 L17,21 L14,22 L10,15 L4,19 Z"
          fill="#38BDF8"
          stroke="#FFFFFF"
          strokeWidth="1.5"
        />
      </svg>
    );
  };

  return (
    <>
      {/* Virtual Cursor Pointer */}
      {!minimized && (
        <div
          className="pointer-events-none fixed z-[45] drop-shadow-[0_2px_6px_rgba(0,0,0,0.65)]"
          style={{ left: `${pointerPos.x}px`, top: `${pointerPos.y}px` }}
        >
          {renderCursorSvg()}
        </div>
      )}

      {/* Minimized Edge Line */}
      {minimized && (
        <button
          type="button"
          aria-label="Show trackpad"
          onPointerDown={(e) => {
            edgeDragRef.current = {
              active: true,
              moved: false,
              sx: e.clientX,
              sy: e.clientY,
              dx: (tp.edgeSide === 'left' ? 0 : window.innerWidth - 8) - e.clientX,
              dy: tp.edgeY - e.clientY,
            };
            (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
          }}
          onPointerMove={(e) => {
            if (!edgeDragRef.current.active) return;
            if (
              Math.abs(e.clientX - edgeDragRef.current.sx) > 8 ||
              Math.abs(e.clientY - edgeDragRef.current.sy) > 8
            ) {
              edgeDragRef.current.moved = true;
            }
            const nextY = Math.max(16, Math.min(window.innerHeight - 84, e.clientY + edgeDragRef.current.dy));
            const nextSide = e.clientX < window.innerWidth / 2 ? 'left' : 'right';
            updateTp((prev) => ({ ...prev, edgeY: nextY, edgeSide: nextSide }));
          }}
          onPointerUp={() => {
            const moved = edgeDragRef.current.moved;
            edgeDragRef.current.active = false;
            if (!moved) {
              setMinimized(false);
              resetAutoHide();
            }
          }}
          style={{ top: `${tp.edgeY}px` }}
          className={`fixed z-40 flex h-[68px] w-[8px] touch-none items-center justify-center border border-white/50 bg-[#38BDF8]/85 shadow-lg ${
            tp.edgeSide === 'left' ? 'left-0 rounded-r-full' : 'right-0 rounded-l-full'
          }`}
        >
          <span className="h-1 w-1 rounded-full bg-white" />
        </button>
      )}

      {/* Floating Trackpad Box */}
      {!minimized && (
        <div
          style={{
            left: `${defaultX}px`,
            top: `${defaultY}px`,
            width: `${tp.width}px`,
            height: `${tp.height}px`,
          }}
          className="fixed z-40 flex overflow-hidden rounded-[14px] border-[1.5px] border-[#38BDF8]/45 bg-[#0f172a]/70 backdrop-blur-md shadow-2xl"
        >
          {/* Left Column: Touch Surface + Bottom Action Row */}
          <div className="flex min-w-0 flex-1 flex-col">
            <div
              onPointerDown={(e) => {
                resetAutoHide();
                padDragRef.current = { active: true, lastX: e.clientX, lastY: e.clientY, moved: false };
                (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
              }}
              onPointerMove={(e) => {
                if (!padDragRef.current.active) return;
                const dx = e.clientX - padDragRef.current.lastX;
                const dy = e.clientY - padDragRef.current.lastY;
                if (Math.abs(dx) > 1.5 || Math.abs(dy) > 1.5) padDragRef.current.moved = true;
                padDragRef.current.lastX = e.clientX;
                padDragRef.current.lastY = e.clientY;
                setPointerPos((prev) => ({
                  x: Math.max(0, Math.min(window.innerWidth - cursorPx, prev.x + dx * tp.speed)),
                  y: Math.max(0, Math.min(window.innerHeight - cursorPx, prev.y + dy * tp.speed)),
                }));
              }}
              onPointerUp={() => {
                const moved = padDragRef.current.moved;
                padDragRef.current.active = false;
                if (!moved) {
                  const now = Date.now();
                  const isDbl = now - lastAreaTapRef.current < 260;
                  lastAreaTapRef.current = now;
                  onDispatchClick(pointerPos.x, pointerPos.y, isDbl);
                }
              }}
              className="relative flex flex-1 touch-none items-center justify-center select-none"
            >
              <span className="pointer-events-none text-[10px] tracking-wider text-[#38BDF8]/40 uppercase">
                Trackpad
              </span>
              <button
                type="button"
                onClick={onClose}
                title="Close Trackpad"
                className="absolute top-1.5 left-1.5 rounded-full bg-white/10 px-2 py-0.5 text-[10px] text-white/70 hover:bg-white/20"
              >
                ×
              </button>
            </div>

            {/* Bottom Controls */}
            <div className="flex h-[34px] border-t border-[#38BDF8]/50">
              <button
                type="button"
                title="Drag to Pan / Double-tap to Zoom"
                onPointerDown={(e) => {
                  resetAutoHide();
                  panDragRef.current = { active: true, lx: e.clientX, ly: e.clientY };
                  (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
                  const now = Date.now();
                  if (now - lastZoomTapRef.current < 280) {
                    const nextZ = !zoomed;
                    setZoomed(nextZ);
                    onToggleZoom(nextZ);
                  }
                  lastZoomTapRef.current = now;
                }}
                onPointerMove={(e) => {
                  if (!panDragRef.current.active) return;
                  onScrollViewport(
                    (panDragRef.current.lx - e.clientX) * 2.2,
                    (panDragRef.current.ly - e.clientY) * 2.2
                  );
                  panDragRef.current.lx = e.clientX;
                  panDragRef.current.ly = e.clientY;
                }}
                onPointerUp={() => {
                  panDragRef.current.active = false;
                }}
                className="flex-1 touch-none text-[13px] text-[#94A3B8] hover:bg-white/5"
              >
                ↔
              </button>

              <button
                type="button"
                onClick={handlePasteClick}
                onContextMenu={(e) => {
                  e.preventDefault();
                  setShowQueueModal(true);
                }}
                title="Paste (Right-click for Auto-Paste Queue)"
                className="flex-[1.5] border-x border-[#38BDF8]/40 text-[11.5px] font-medium text-[#38BDF8] hover:bg-white/5"
              >
                {autoPasteQueue.length > 0
                  ? `Paste (${autoPasteIdx + 1}/${autoPasteQueue.length})`
                  : 'Paste'}
              </button>

              <button
                type="button"
                title="Move Trackpad"
                onPointerDown={(e) => {
                  resetAutoHide();
                  moveDragRef.current = {
                    active: true,
                    dx: defaultX - e.clientX,
                    dy: defaultY - e.clientY,
                  };
                  (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
                }}
                onPointerMove={(e) => {
                  if (!moveDragRef.current.active) return;
                  const nx = Math.max(
                    0,
                    Math.min(window.innerWidth - tp.width, e.clientX + moveDragRef.current.dx)
                  );
                  const ny = Math.max(
                    0,
                    Math.min(window.innerHeight - tp.height, e.clientY + moveDragRef.current.dy)
                  );
                  updateTp((prev) => ({ ...prev, x: nx, y: ny }));
                }}
                onPointerUp={() => {
                  moveDragRef.current.active = false;
                }}
                className="flex-1 touch-none text-[13px] text-white hover:bg-white/5"
              >
                ✥
              </button>
            </div>
          </div>

          {/* Right Column: Resize (+), Scroll Strip, Minimize (-) */}
          <div className="flex w-[36px] flex-col items-center border-l border-[#38BDF8]/50 bg-[#0f172a]/40">
            <button
              type="button"
              title="Drag to Resize / Double-tap for Settings"
              onPointerDown={(e) => {
                resetAutoHide();
                const now = Date.now();
                if (now - lastPlusTapRef.current < 280) {
                  setShowSettings(true);
                }
                lastPlusTapRef.current = now;
                resizeDragRef.current = {
                  active: true,
                  sx: e.clientX,
                  sy: e.clientY,
                  sw: tp.width,
                  sh: tp.height,
                };
                (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
              }}
              onPointerMove={(e) => {
                if (!resizeDragRef.current.active) return;
                const nw = Math.max(
                  140,
                  Math.min(340, resizeDragRef.current.sw + (e.clientX - resizeDragRef.current.sx))
                );
                const nh = Math.max(
                  140,
                  Math.min(360, resizeDragRef.current.sh + (resizeDragRef.current.sy - e.clientY))
                );
                updateTp((prev) => ({ ...prev, width: nw, height: nh }));
              }}
              onPointerUp={() => {
                resizeDragRef.current.active = false;
              }}
              className="h-[34px] w-full touch-none text-base font-medium text-[#38BDF8]"
            >
              +
            </button>

            <div
              title="Drag up/down to scroll"
              onPointerDown={(e) => {
                resetAutoHide();
                wheelDragRef.current = { active: true, ly: e.clientY };
                (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
              }}
              onPointerMove={(e) => {
                if (!wheelDragRef.current.active) return;
                onScrollViewport(0, (wheelDragRef.current.ly - e.clientY) * 2.5);
                wheelDragRef.current.ly = e.clientY;
              }}
              onPointerUp={() => {
                wheelDragRef.current.active = false;
              }}
              className="my-1.5 flex w-full flex-1 touch-none items-center justify-center"
            >
              <div className="h-full w-1 rounded-full bg-slate-200/80" />
            </div>

            <button
              type="button"
              title="Minimize to Edge"
              onClick={() => setMinimized(true)}
              className="h-[34px] w-full text-base font-medium text-[#FF9800]"
            >
              −
            </button>
          </div>
        </div>
      )}

      {/* Trackpad Settings Accordion Modal */}
      {showSettings && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm"
          onClick={() => setShowSettings(false)}
        >
          <div
            className="flex max-h-[85vh] w-full max-w-[400px] flex-col gap-2 overflow-y-auto rounded-[22px] border border-white/16 bg-[#0e1015]/95 p-4"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="mb-1 flex items-center justify-between">
              <span className="text-[15.5px] font-medium text-[#F3EBDA]">Trackpad Settings</span>
              <button
                type="button"
                onClick={() => setShowSettings(false)}
                className="rounded-full border border-white/20 bg-white/[0.08] px-3 py-1 text-xs text-[#F3F2EE]"
              >
                Done
              </button>
            </div>

            {[
              {
                title: `Cursor Speed: ${tp.speed}x`,
                items: [
                  { label: '1.6x', active: tp.speed === 1.6, onClick: () => updateTp((p) => ({ ...p, speed: 1.6 })) },
                  { label: '2.4x', active: tp.speed === 2.4, onClick: () => updateTp((p) => ({ ...p, speed: 2.4 })) },
                  { label: '3.3x', active: tp.speed === 3.3, onClick: () => updateTp((p) => ({ ...p, speed: 3.3 })) },
                ],
              },
              {
                title: `Auto-Hide: ${tp.autoHideSeconds === 0 ? 'Off' : `${tp.autoHideSeconds}s`}`,
                items: [0, 5, 10, 15].map((sec) => ({
                  label: sec === 0 ? 'Off' : `${sec}s`,
                  active: tp.autoHideSeconds === sec,
                  onClick: () => updateTp((p) => ({ ...p, autoHideSeconds: sec })),
                })),
              },
              {
                title: `Cursor Size: ${['Small', 'Medium', 'Large'][tp.cursorSizeStage]}`,
                items: ['Small', 'Medium', 'Large'].map((lbl, idx) => ({
                  label: lbl,
                  active: tp.cursorSizeStage === idx,
                  onClick: () => updateTp((p) => ({ ...p, cursorSizeStage: idx })),
                })),
              },
              {
                title: `Click Area: ${
                  tp.clickAreaRadiusPx === 1 ? 'Precise' : tp.clickAreaRadiusPx === 24 ? 'Wide' : 'Normal'
                }`,
                items: [
                  { label: 'Precise (1px)', v: 1 },
                  { label: 'Normal (12px)', v: 12 },
                  { label: 'Wide (24px)', v: 24 },
                ].map((opt) => ({
                  label: opt.label,
                  active: tp.clickAreaRadiusPx === opt.v,
                  onClick: () => updateTp((p) => ({ ...p, clickAreaRadiusPx: opt.v })),
                })),
              },
              {
                title: `Cursor Design: ${['Arrow', 'Neon Ring', 'Crosshair', 'Dot'][tp.cursorDesign]}`,
                items: ['Classic Arrow', 'Neon Ring', 'Crosshair', 'Pointer Dot'].map((lbl, idx) => ({
                  label: lbl,
                  active: tp.cursorDesign === idx,
                  onClick: () => updateTp((p) => ({ ...p, cursorDesign: idx })),
                })),
              },
              {
                title: 'Actions & Site',
                items: [
                  {
                    label: `Site Auto-Enter: ${autoEnterForSite ? 'ON' : 'OFF'}`,
                    active: autoEnterForSite,
                    onClick: () => {
                      if (!activeSiteHost) return;
                      updateTp((p) => ({
                        ...p,
                        autoEnterSites: {
                          ...p.autoEnterSites,
                          [activeSiteHost]: !autoEnterForSite,
                        },
                      }));
                    },
                  },
                  {
                    label: `Auto-Paste List (${autoPasteQueue.length})`,
                    active: false,
                    onClick: () => {
                      setShowSettings(false);
                      setShowQueueModal(true);
                    },
                  },
                  {
                    label: 'Hide to Edge Line',
                    active: false,
                    onClick: () => {
                      setShowSettings(false);
                      setMinimized(true);
                    },
                  },
                ],
              },
            ].map((grp, gIdx) => (
              <div key={grp.title}>
                <button
                  type="button"
                  onClick={() => setOpenGroup(openGroup === gIdx ? null : gIdx)}
                  className="flex w-full items-center justify-between rounded-[14px] border border-white/10 bg-white/[0.04] px-3 py-2.5 text-left text-[13.5px] text-[#F3F2EE]"
                >
                  <span>{grp.title}</span>
                  <span>›</span>
                </button>
                {openGroup === gIdx && (
                  <div className="mt-1 ml-4 flex flex-col gap-1">
                    {grp.items.map((it) => (
                      <button
                        key={it.label}
                        type="button"
                        onClick={it.onClick}
                        className={`rounded-xl px-3 py-2 text-left text-[13px] ${
                          it.active
                            ? 'bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] font-semibold text-[#141519]'
                            : 'text-[#F3F2EE]/85 hover:bg-white/5'
                        }`}
                      >
                        {it.label}
                      </button>
                    ))}
                  </div>
                )}
              </div>
            ))}
          </div>
        </div>
      )}

      {/* Auto-Paste List Modal */}
      {showQueueModal && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm"
          onClick={() => setShowQueueModal(false)}
        >
          <div
            className="flex w-full max-w-[380px] flex-col gap-3 rounded-[22px] border border-white/16 bg-[#0e1015]/95 p-4"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="text-[16px] font-medium text-[#F3EBDA]">Auto-Paste List</div>
            <textarea
              rows={6}
              value={queueInput}
              onChange={(e) => setQueueInput(e.target.value)}
              placeholder="Paste one item per line..."
              className="w-full rounded-[14px] border border-white/12 bg-[#19202e] p-3 text-sm text-white outline-none placeholder:text-[#64748B]"
            />
            <div className="flex gap-2.5">
              <button
                type="button"
                onClick={() => setShowQueueModal(false)}
                className="flex-1 rounded-full bg-[#1B2230] py-2.5 text-xs font-medium text-[#94A3B8]"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  const lines = queueInput
                    .split('\n')
                    .map((s) => s.trim())
                    .filter(Boolean);
                  setAutoPasteQueue(lines);
                  setAutoPasteIdx(0);
                  setShowQueueModal(false);
                }}
                className="flex-1 rounded-full bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] py-2.5 text-xs font-semibold text-[#141519]"
              >
                Start Queue
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
};
