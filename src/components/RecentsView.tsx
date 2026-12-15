import React, { useState } from 'react';
import { WebTab } from '../types';
import { getFaviconUrl, getHostname } from '../utils/storage';

interface RecentsViewProps {
  tabs: WebTab[];
  onOpenTab: (id: string) => void;
  onTogglePin: (id: string) => void;
  onCloseTab: (id: string) => void;
  onClearUnlocked: () => void;
}

export const RecentsView: React.FC<RecentsViewProps> = ({
  tabs,
  onOpenTab,
  onTogglePin,
  onCloseTab,
  onClearUnlocked,
}) => {
  const [dragY, setDragY] = useState<Record<string, number>>({});
  const [touchStart, setTouchStart] = useState<{ id: string; x: number; y: number } | null>(null);

  const memLabel = `${tabs.length} Active ${tabs.length === 1 ? 'Tab' : 'Tabs'} • ${tabs.filter((t) => t.locked).length} Pinned`;

  return (
    <div className="flex h-full w-full flex-col justify-between bg-[#0a0d14]/95 pt-8 pb-[78px]">
      <div className="px-5 text-right text-xs text-[#F3F2EE]/72 tabular-nums">{memLabel}</div>

      <div className="no-scrollbar flex items-center gap-4 overflow-x-auto px-[18vw] py-3 snap-x snap-mandatory">
        {tabs.length === 0 ? (
          <div className="w-full text-center text-sm text-[#F3F2EE]/55">No recent tabs</div>
        ) : (
          tabs.map((tab) => {
            const fav = getFaviconUrl(tab.url);
            const host = getHostname(tab.url);
            const dy = dragY[tab.id] || 0;
            const opacity = tab.locked ? 1 : Math.max(0.2, 1 + dy / 220);

            return (
              <div
                key={tab.id}
                className="w-[58vw] max-w-[250px] shrink-0 snap-center"
                style={{
                  transform: `translate3d(0, ${dy}px, 0)`,
                  opacity,
                  transition: touchStart?.id === tab.id ? 'none' : 'transform 0.2s ease, opacity 0.18s linear',
                }}
                onPointerDown={(e) => {
                  if ((e.target as HTMLElement).closest('button')) return;
                  setTouchStart({ id: tab.id, x: e.clientX, y: e.clientY });
                }}
                onPointerMove={(e) => {
                  if (!touchStart || touchStart.id !== tab.id) return;
                  const my = e.clientY - touchStart.y;
                  if (my < 0) {
                    setDragY((prev) => ({ ...prev, [tab.id]: tab.locked ? my * 0.2 : my }));
                  }
                }}
                onPointerUp={() => {
                  if (!touchStart || touchStart.id !== tab.id) return;
                  const currentDy = dragY[tab.id] || 0;
                  setTouchStart(null);
                  if (!tab.locked && currentDy < -60) {
                    onCloseTab(tab.id);
                  } else {
                    setDragY((prev) => ({ ...prev, [tab.id]: 0 }));
                  }
                }}
              >
                {/* Header */}
                <div className="mb-2 flex items-center gap-2 px-0.5">
                  <span className="grid h-[26px] w-[26px] shrink-0 place-items-center overflow-hidden rounded-[8px] bg-white/10 text-xs font-bold text-[#F3EBDA]">
                    {fav ? (
                      <img
                        src={fav}
                        alt={tab.name}
                        referrerPolicy="no-referrer"
                        className="h-full w-full object-cover"
                        onError={(e) => {
                          (e.currentTarget as HTMLImageElement).style.display = 'none';
                        }}
                      />
                    ) : null}
                    <span>{(tab.name || 'W').slice(0, 1).toUpperCase()}</span>
                  </span>
                  <span className="truncate text-[13px] font-medium text-[#F3F2EE]">
                    {tab.name}
                  </span>
                </div>

                {/* 9:19 Preview Card */}
                <div
                  onClick={() => {
                    if (Math.abs(dy) < 8) onOpenTab(tab.id);
                  }}
                  className={`relative flex aspect-[9/16] max-h-[58vh] w-full cursor-pointer flex-col justify-between overflow-hidden rounded-[26px] border bg-[#11141c] p-4 shadow-[0_22px_44px_rgba(0,0,0,0.58)] ${
                    tab.locked ? 'border-[#F3EBDA]/65' : 'border-white/20'
                  }`}
                >
                  <div className="flex items-center justify-end gap-1.5">
                    {!tab.locked && (
                      <button
                        type="button"
                        onClick={(e) => {
                          e.stopPropagation();
                          onCloseTab(tab.id);
                        }}
                        title="Close tab"
                        className="flex h-[30px] w-[30px] items-center justify-center rounded-full border border-white/25 bg-[#0c0f16]/80 text-sm text-[#F87171]"
                      >
                        ×
                      </button>
                    )}
                    <button
                      type="button"
                      onClick={(e) => {
                        e.stopPropagation();
                        onTogglePin(tab.id);
                      }}
                      title={tab.locked ? 'Unpin tab' : 'Pin tab'}
                      className={`flex h-[30px] w-[30px] items-center justify-center rounded-full border text-sm ${
                        tab.locked
                          ? 'border-[#F3EBDA] bg-gradient-to-br from-[#F3EBDA] to-[#D8CBB2] text-[#141519]'
                          : 'border-white/34 bg-[#0c0f16]/70 text-[#F3F2EE]'
                      }`}
                    >
                      {tab.locked ? '★' : '☆'}
                    </button>
                  </div>

                  <div className="my-auto flex flex-col items-center gap-2 text-center">
                    <div className="grid h-14 w-14 place-items-center rounded-2xl border border-white/15 bg-white/[0.06] text-xl font-semibold text-[#F3EBDA]">
                      {(tab.name || 'W').slice(0, 1).toUpperCase()}
                    </div>
                    <div className="max-w-full truncate text-sm font-medium text-[#F3F2EE]">
                      {tab.name}
                    </div>
                    <div className="max-w-full truncate text-[11px] text-white/45">
                      {host || tab.url}
                    </div>
                    {tab.desktop && (
                      <span className="text-[10px] text-[#38BDF8]">Desktop View</span>
                    )}
                  </div>

                  <div className="text-center text-[10px] text-white/35">
                    {tab.locked ? 'Locked (Tap to open)' : 'Tap to open · Swipe up to close'}
                  </div>
                </div>
              </div>
            );
          })
        )}
      </div>

      <button
        type="button"
        onClick={onClearUnlocked}
        aria-label="Clear unlocked tabs"
        className="mx-auto flex h-[50px] w-[50px] items-center justify-center rounded-full border border-white/22 bg-white/12 text-2xl text-[#F3F2EE] transition hover:bg-white/20"
      >
        ×
      </button>
    </div>
  );
};
