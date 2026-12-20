import React, { useEffect, useRef, useState } from 'react';
import {
  ChevronLeft,
  ChevronRight,
  FolderOpen,
  List,
  RotateCcw,
  Settings,
  Trash2,
  X,
} from 'lucide-react';
import { HOME_THEMES, HomeTheme, NoteFolder } from '../types';

const STORAGE_KEY = 'smart_serial_paster_v1';

interface SavedPasterState {
  queue: string[];
  currentIndex: number;
  edgeSide: 'left' | 'right';
  edgeYFrac: number;
  loopEnabled: boolean;
  autoEnter: boolean;
  autoHideSeconds: number;
  hasCustomPanelPos: boolean;
  panelXFrac: number;
  panelYFrac: number;
}

interface SerialPasterOverlayProps {
  theme: HomeTheme;
  lang: 'en' | 'bn';
  visible: boolean;
}

function loadState(): SavedPasterState {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (raw) {
      const parsed = JSON.parse(raw);
      const queue = Array.isArray(parsed.queue)
        ? parsed.queue.filter((x: unknown) => typeof x === 'string' && x.length > 0)
        : [];
      return {
        queue,
        currentIndex:
          queue.length > 0
            ? Math.min(Math.max(0, Number(parsed.currentIndex) || 0), queue.length - 1)
            : 0,
        edgeSide: parsed.edgeSide === 'left' ? 'left' : 'right',
        edgeYFrac:
          typeof parsed.edgeYFrac === 'number'
            ? Math.min(0.85, Math.max(0.12, parsed.edgeYFrac))
            : 0.45,
        loopEnabled: !!parsed.loopEnabled,
        autoEnter: !!parsed.autoEnter,
        autoHideSeconds: [0, 3, 4, 5].includes(Number(parsed.autoHideSeconds))
          ? Number(parsed.autoHideSeconds)
          : 4,
        hasCustomPanelPos: !!parsed.hasCustomPanelPos,
        panelXFrac:
          typeof parsed.panelXFrac === 'number'
            ? Math.min(1, Math.max(0, parsed.panelXFrac))
            : 0.2,
        panelYFrac:
          typeof parsed.panelYFrac === 'number'
            ? Math.min(1, Math.max(0, parsed.panelYFrac))
            : 0.35,
      };
    }
  } catch {
    // ignore storage errors
  }
  return {
    queue: [],
    currentIndex: 0,
    edgeSide: 'right',
    edgeYFrac: 0.45,
    loopEnabled: false,
    autoEnter: false,
    autoHideSeconds: 4,
    hasCustomPanelPos: false,
    panelXFrac: 0.2,
    panelYFrac: 0.35,
  };
}

function readSmartNoteFolders(): NoteFolder[] {
  try {
    const raw = localStorage.getItem('sn_notes') || localStorage.getItem('smartCopyNotes') || '[]';
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

export const SerialPasterOverlay: React.FC<SerialPasterOverlayProps> = ({
  theme,
  lang,
  visible,
}) => {
  const isBn = lang === 'bn';
  const accent = HOME_THEMES.find((t) => t.id === theme)?.accent || '#F3EBDA';

  const [state, setState] = useState<SavedPasterState>(() => loadState());
  const [panelOpen, setPanelOpen] = useState(false);
  const [modal, setModal] = useState<'none' | 'settings' | 'manual' | 'list' | 'folders' | 'boxes'>('none');
  const [manualText, setManualText] = useState('');
  const [folders, setFolders] = useState<NoteFolder[]>([]);
  const [showHiddenFolders, setShowHiddenFolders] = useState(false);
  const [activeFolder, setActiveFolder] = useState<NoteFolder | null>(null);
  const [selectedBoxes, setSelectedBoxes] = useState<Set<number>>(new Set());
  const [skipMarked, setSkipMarked] = useState(false);
  const [splitMultiLine, setSplitMultiLine] = useState(true);
  const [toast, setToast] = useState('');
  const [activityTick, setActivityTick] = useState(0);

  const lastFocusedRef = useRef<HTMLElement | null>(null);
  const autoHideTimerRef = useRef<number | null>(null);
  const dragRef = useRef<{
    dragging: boolean;
    moved: boolean;
    startY: number;
    startFrac: number;
  }>({ dragging: false, moved: false, startY: 0, startFrac: 0.45 });
  const panelRef = useRef<HTMLDivElement | null>(null);
  const panelDragRef = useRef<{
    dragging: boolean;
    startX: number;
    startY: number;
    origLeft: number;
    origTop: number;
    pw: number;
    ph: number;
  }>({ dragging: false, startX: 0, startY: 0, origLeft: 0, origTop: 0, pw: 238, ph: 200 });
  const [isDraggingPanel, setIsDraggingPanel] = useState(false);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
    } catch {
      // ignore
    }
  }, [state]);

  useEffect(() => {
    if (autoHideTimerRef.current) {
      window.clearTimeout(autoHideTimerRef.current);
      autoHideTimerRef.current = null;
    }
    if (!panelOpen || modal !== 'none' || isDraggingPanel || state.autoHideSeconds <= 0) return;
    autoHideTimerRef.current = window.setTimeout(() => {
      setPanelOpen(false);
    }, state.autoHideSeconds * 1000);
    return () => {
      if (autoHideTimerRef.current) {
        window.clearTimeout(autoHideTimerRef.current);
        autoHideTimerRef.current = null;
      }
    };
  }, [panelOpen, modal, isDraggingPanel, state.autoHideSeconds, activityTick]);

  const bumpAutoHide = () => setActivityTick((t) => t + 1);

  useEffect(() => {
    const onFocusIn = (e: FocusEvent) => {
      const target = e.target as HTMLElement | null;
      if (!target) return;
      if (target.closest('[data-serial-paster-ui="true"]')) return;
      const tag = target.tagName.toLowerCase();
      if (tag === 'input' || tag === 'textarea' || target.isContentEditable) {
        lastFocusedRef.current = target;
      }
    };
    document.addEventListener('focusin', onFocusIn, true);
    return () => document.removeEventListener('focusin', onFocusIn, true);
  }, []);

  const showToast = (msg: string) => {
    setToast(msg);
    setTimeout(() => setToast((prev) => (prev === msg ? '' : prev)), 2200);
  };

  if (!visible) return null;

  const { queue, currentIndex, edgeSide, edgeYFrac, loopEnabled, autoEnter } = state;
  const safeIdx = queue.length > 0 ? Math.min(currentIndex, queue.length - 1) : 0;
  const currentItem = queue[safeIdx] || '';
  const nextItem =
    queue.length === 0
      ? ''
      : safeIdx + 1 < queue.length
      ? queue[safeIdx + 1]
      : loopEnabled && queue.length > 1
      ? `${queue[0]} (loop)`
      : isBn
      ? 'শেষ'
      : 'End of queue';

  const applyLines = (lines: string[], append: boolean) => {
    if (lines.length === 0) {
      showToast(isBn ? 'কোনো লাইন পাওয়া যায়নি' : 'No lines found');
      return;
    }
    setState((prev) => {
      const nextQueue = append ? [...prev.queue, ...lines] : lines;
      return {
        ...prev,
        queue: nextQueue,
        currentIndex: append ? prev.currentIndex : 0,
      };
    });
    showToast(
      isBn ? `${lines.length} টি লাইন ইমপোর্ট হয়েছে` : `Imported ${lines.length} lines`
    );
  };

  const handlePasteNext = () => {
    if (queue.length === 0) {
      setModal('settings');
      return;
    }
    const text = queue[safeIdx];
    navigator.clipboard?.writeText(text).catch(() => {});

    const target = lastFocusedRef.current;
    if (
      target &&
      document.body.contains(target) &&
      (target instanceof HTMLInputElement ||
        target instanceof HTMLTextAreaElement ||
        target.isContentEditable)
    ) {
      target.focus();
      if (target.isContentEditable) {
        try {
          document.execCommand('selectAll', false, undefined);
          document.execCommand('delete', false, undefined);
          document.execCommand('insertText', false, text);
        } catch {
          target.textContent = text;
        }
        target.dispatchEvent(new Event('input', { bubbles: true }));
        target.dispatchEvent(new Event('change', { bubbles: true }));
      } else if (target instanceof HTMLInputElement || target instanceof HTMLTextAreaElement) {
        const proto =
          target instanceof HTMLTextAreaElement
            ? HTMLTextAreaElement.prototype
            : HTMLInputElement.prototype;
        const setter = Object.getOwnPropertyDescriptor(proto, 'value')?.set;
        if (setter) setter.call(target, '');
        else target.value = '';
        target.dispatchEvent(new Event('input', { bubbles: true }));
        if (setter) setter.call(target, text);
        else target.value = text;
        try {
          target.setSelectionRange(text.length, text.length);
        } catch {
          // ignore input types that disallow selection
        }
        target.dispatchEvent(new Event('input', { bubbles: true }));
        target.dispatchEvent(new Event('change', { bubbles: true }));
      }
      if (autoEnter) {
        target.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
        target.dispatchEvent(new KeyboardEvent('keyup', { key: 'Enter', bubbles: true }));
      }
    } else {
      showToast(
        (isBn ? 'ক্লিপবোর্ডে কপি হয়েছে: ' : 'Copied: ') + text.slice(0, 26)
      );
    }

    bumpAutoHide();
    setState((prev) => {
      if (prev.queue.length === 0) return prev;
      if (prev.currentIndex + 1 < prev.queue.length) {
        return { ...prev, currentIndex: prev.currentIndex + 1 };
      }
      if (prev.loopEnabled) {
        showToast(isBn ? 'আবার ১ নম্বর থেকে শুরু!' : 'Looped back to #1');
        return { ...prev, currentIndex: 0 };
      }
      showToast(isBn ? 'সবগুলো পেস্ট শেষ!' : 'Last item pasted!');
      return prev;
    });
  };

  const openNoteImporter = () => {
    const loaded = readSmartNoteFolders();
    setFolders(loaded);
    if (loaded.length === 0) {
      showToast(
        isBn ? 'স্মার্ট নোটে কোনো ফোল্ডার পাওয়া যায়নি' : 'No folders found in Smart Note'
      );
      return;
    }
    setShowHiddenFolders(false);
    setModal('folders');
  };

  const openFolderBoxes = (folder: NoteFolder) => {
    setActiveFolder(folder);
    const totalBoxes = Math.ceil((folder.items?.length || 0) / 100);
    setSelectedBoxes(totalBoxes === 1 ? new Set([0]) : new Set());
    setModal('boxes');
  };

  const importSelectedBoxes = (append: boolean) => {
    if (!activeFolder || selectedBoxes.size === 0) {
      showToast(isBn ? 'অন্তত একটি বক্স সিলেক্ট করুন' : 'Select at least one box');
      return;
    }
    const items = activeFolder.items || [];
    const collected: string[] = [];
    Array.from(selectedBoxes)
      .sort((a, b) => a - b)
      .forEach((boxIdx) => {
        const start = boxIdx * 100;
        const end = Math.min(start + 100, items.length);
        for (let i = start; i < end; i++) {
          const item = items[i];
          if (!item) continue;
          if (skipMarked && item.marked) continue;
          if (splitMultiLine) {
            item.text
              .split(/\r?\n/)
              .map((s) => s.trim())
              .filter(Boolean)
              .forEach((line) => collected.push(line));
          } else {
            const trimmed = item.text.trim();
            if (trimmed) collected.push(trimmed);
          }
        }
      });
    if (collected.length === 0) {
      showToast(isBn ? 'কোনো লাইন পাওয়া যায়নি' : 'No lines found in selected boxes');
      return;
    }
    applyLines(collected, append);
    setModal('none');
  };

  const handlePointerDown = (e: React.PointerEvent) => {
    dragRef.current = {
      dragging: true,
      moved: false,
      startY: e.clientY,
      startFrac: edgeYFrac,
    };
    (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
  };

  const handlePointerMove = (e: React.PointerEvent) => {
    if (!dragRef.current.dragging) return;
    const dy = e.clientY - dragRef.current.startY;
    if (Math.abs(dy) > 8) dragRef.current.moved = true;
    if (!dragRef.current.moved) return;
    const nextFrac = Math.min(0.85, Math.max(0.12, dragRef.current.startFrac + dy / window.innerHeight));
    const nextSide =
      e.clientX < window.innerWidth * 0.3
        ? 'left'
        : e.clientX > window.innerWidth * 0.7
        ? 'right'
        : edgeSide;
    setState((prev) => ({ ...prev, edgeYFrac: nextFrac, edgeSide: nextSide }));
  };

  const handlePointerUp = () => {
    const wasMoved = dragRef.current.moved;
    dragRef.current.dragging = false;
    dragRef.current.moved = false;
    if (!wasMoved) {
      setPanelOpen((v) => !v);
    }
  };

  const topPx = `${Math.round(edgeYFrac * 100)}%`;

  return (
    <div data-serial-paster-ui="true">
      {/* Slim edge-docked handle (navigation-bar-hide style) */}
      <button
        type="button"
        onPointerDown={handlePointerDown}
        onPointerMove={handlePointerMove}
        onPointerUp={handlePointerUp}
        onContextMenu={(e) => {
          e.preventDefault();
          handlePasteNext();
        }}
        title={isBn ? 'সিরিয়াল পেস্ট' : 'Serial Paster'}
        className={`fixed z-40 flex h-[78px] w-[22px] touch-none select-none flex-col items-center justify-center border border-white/20 bg-[#121620]/90 shadow-lg backdrop-blur-md transition-colors ${
          edgeSide === 'left'
            ? 'left-0 rounded-r-2xl border-l-0'
            : 'right-0 rounded-l-2xl border-r-0'
        }`}
        style={{
          top: topPx,
          transform: 'translateY(-50%)',
          borderColor: `${accent}88`,
        }}
      >
        {queue.length > 0 && (
          <span
            className="mb-1 rounded-full px-1 text-[8px] font-bold leading-[12px] text-[#0b0e15]"
            style={{ backgroundColor: accent }}
          >
            {queue.length - safeIdx}
          </span>
        )}
        <span
          className="h-9 w-[4px] rounded-full"
          style={{ backgroundColor: accent }}
        />
      </button>

      {/* Compact animated draggable floating control panel */}
      <div
        ref={panelRef}
        className={`fixed z-40 w-[238px] rounded-2xl border bg-[#121620]/95 p-3 text-[#F3F2EE] shadow-2xl backdrop-blur-md ${
          isDraggingPanel ? '' : 'transition-all duration-200 ease-out'
        } ${
          edgeSide === 'left' ? 'origin-left' : 'origin-right'
        } ${
          panelOpen
            ? 'pointer-events-auto opacity-100'
            : 'pointer-events-none opacity-0'
        }`}
        style={{
          ...(state.hasCustomPanelPos
            ? {
                left: `clamp(6px, ${Math.round(state.panelXFrac * 100)}vw, calc(100vw - 244px))`,
                top: `clamp(28px, ${Math.round(state.panelYFrac * 100)}vh, calc(100vh - 220px))`,
                transform: panelOpen
                  ? 'scale(1)'
                  : `translateX(${edgeSide === 'left' ? '-16px' : '16px'}) scale(0.86)`,
              }
            : {
                ...(edgeSide === 'left' ? { left: '30px' } : { right: '30px' }),
                top: `clamp(72px, ${topPx}, calc(100vh - 260px))`,
                transform: `translateY(-25%) ${
                  panelOpen
                    ? 'translateX(0) scale(1)'
                    : `translateX(${edgeSide === 'left' ? '-16px' : '16px'}) scale(0.86)`
                }`,
              }),
          borderColor: `${accent}66`,
        }}
      >
          <div
            onPointerDown={(e) => {
              if ((e.target as HTMLElement).closest('button')) return;
              const rect = panelRef.current?.getBoundingClientRect();
              if (!rect) return;
              panelDragRef.current = {
                dragging: true,
                startX: e.clientX,
                startY: e.clientY,
                origLeft: rect.left,
                origTop: rect.top,
                pw: rect.width,
                ph: rect.height,
              };
              setIsDraggingPanel(true);
              (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
            }}
            onPointerMove={(e) => {
              if (!panelDragRef.current.dragging) return;
              const d = panelDragRef.current;
              const nextLeft = Math.max(
                6,
                Math.min(d.origLeft + (e.clientX - d.startX), window.innerWidth - d.pw - 6)
              );
              const nextTop = Math.max(
                28,
                Math.min(d.origTop + (e.clientY - d.startY), window.innerHeight - d.ph - 20)
              );
              setState((prev) => ({
                ...prev,
                hasCustomPanelPos: true,
                panelXFrac: nextLeft / window.innerWidth,
                panelYFrac: nextTop / window.innerHeight,
              }));
            }}
            onPointerUp={() => {
              if (!panelDragRef.current.dragging) return;
              panelDragRef.current.dragging = false;
              setIsDraggingPanel(false);
              bumpAutoHide();
            }}
            onPointerCancel={() => {
              panelDragRef.current.dragging = false;
              setIsDraggingPanel(false);
              bumpAutoHide();
            }}
            className="mb-2 flex cursor-grab touch-none select-none items-center gap-1.5 active:cursor-grabbing"
          >
            <span className="text-[11px] font-bold leading-none text-slate-400">⋮⋮</span>
            <span className="flex-1 text-xs font-bold" style={{ color: accent }}>
              {isBn ? 'সিরিয়াল পেস্ট' : 'Serial Paster'}
            </span>
            <span className="rounded-md bg-white/10 px-1.5 py-0.5 text-[10px] font-semibold text-slate-200">
              {queue.length > 0 ? `${safeIdx + 1}/${queue.length}` : '0/0'}
            </span>
            <button
              type="button"
              onClick={() => setModal('settings')}
              className="flex h-6 w-6 items-center justify-center rounded-md bg-white/10 hover:bg-white/20"
            >
              <Settings className="h-3.5 w-3.5" />
            </button>
            <button
              type="button"
              onClick={() => setPanelOpen(false)}
              className="flex h-6 w-6 items-center justify-center rounded-md bg-white/10 hover:bg-white/20"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          </div>

          <button
            type="button"
            onClick={() => setModal('list')}
            className="mb-2 w-full rounded-xl bg-white/10 px-2.5 py-2 text-left hover:bg-white/15"
          >
            <div className="line-clamp-2 text-xs font-semibold text-white">
              {queue.length > 0
                ? currentItem
                : isBn
                ? 'কোনো লিস্ট নেই'
                : 'Queue is empty'}
            </div>
            <div className="mt-0.5 truncate text-[10px] text-slate-400">
              {queue.length > 0
                ? `${isBn ? 'এরপর: ' : 'Next: '}${nextItem}`
                : isBn
                ? 'সেটিংসে গিয়ে নোট ইমপোর্ট করুন'
                : 'Tap Settings to import from Smart Note'}
            </div>
          </button>

          <button
            type="button"
            onClick={handlePasteNext}
            className="mb-2 w-full rounded-xl py-2.5 text-xs font-bold text-[#0c0f16] transition active:scale-[0.98]"
            style={{ backgroundColor: accent }}
          >
            {queue.length > 0
              ? isBn
                ? `পেস্ট করুন (${safeIdx + 1}/${queue.length})`
                : `Paste Next (${safeIdx + 1}/${queue.length})`
              : isBn
              ? 'লিস্ট অ্যাড / ইমপোর্ট করুন'
              : 'Add / Import List'}
          </button>

          <div className="grid grid-cols-4 gap-1.5">
            <button
              type="button"
              onClick={() => {
                bumpAutoHide();
                setState((prev) => ({
                  ...prev,
                  currentIndex:
                    prev.queue.length === 0
                      ? 0
                      : prev.currentIndex > 0
                      ? prev.currentIndex - 1
                      : prev.loopEnabled
                      ? prev.queue.length - 1
                      : 0,
                }));
              }}
              className="flex items-center justify-center rounded-lg bg-white/10 py-1.5 hover:bg-white/20"
            >
              <ChevronLeft className="h-3.5 w-3.5" />
            </button>
            <button
              type="button"
              onClick={() => {
                bumpAutoHide();
                setState((prev) => ({
                  ...prev,
                  currentIndex:
                    prev.queue.length === 0
                      ? 0
                      : prev.currentIndex + 1 < prev.queue.length
                      ? prev.currentIndex + 1
                      : prev.loopEnabled
                      ? 0
                      : prev.queue.length - 1,
                }));
              }}
              className="flex items-center justify-center rounded-lg bg-white/10 py-1.5 hover:bg-white/20"
            >
              <ChevronRight className="h-3.5 w-3.5" />
            </button>
            <button
              type="button"
              onClick={() => {
                bumpAutoHide();
                setState((prev) => ({ ...prev, currentIndex: 0 }));
                showToast(isBn ? '১ নম্বর থেকে শুরু হবে' : 'Reset to #1');
              }}
              className="flex items-center justify-center rounded-lg bg-white/10 py-1.5 hover:bg-white/20"
            >
              <RotateCcw className="h-3.5 w-3.5" />
            </button>
            <button
              type="button"
              onClick={() => setModal('list')}
              className="flex items-center justify-center rounded-lg bg-white/10 py-1.5 hover:bg-white/20"
            >
              <List className="h-3.5 w-3.5" />
            </button>
          </div>
        </div>

      {/* Modal backdrop */}
      {modal !== 'none' && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm">
          <div
            className="w-full max-w-sm rounded-2xl border bg-[#141923] p-4 text-[#F3F2EE] shadow-2xl"
            style={{ borderColor: `${accent}55` }}
          >
            {/* SETTINGS */}
            {modal === 'settings' && (
              <>
                <div className="mb-3 flex items-center justify-between">
                  <h3 className="text-sm font-bold" style={{ color: accent }}>
                    {isBn ? 'সিরিয়াল পেস্ট সেটিংস' : 'Serial Paster Settings'}
                  </h3>
                  <button onClick={() => setModal('none')} className="rounded-lg bg-white/10 p-1">
                    <X className="h-4 w-4" />
                  </button>
                </div>
                <div className="space-y-2">
                  <button
                    onClick={openNoteImporter}
                    className="flex w-full items-center justify-center gap-2 rounded-xl py-2.5 text-xs font-bold text-[#0c0f16]"
                    style={{ backgroundColor: accent }}
                  >
                    <FolderOpen className="h-4 w-4" />
                    {isBn
                      ? 'স্মার্ট নোট থেকে ইমপোর্ট (ফোল্ডার / বক্স)'
                      : 'Import from Smart Note (Folders / Boxes)'}
                  </button>
                  <button
                    onClick={() => {
                      setManualText(queue.join('\n'));
                      setModal('manual');
                    }}
                    className="w-full rounded-xl bg-white/10 py-2.5 text-xs font-semibold hover:bg-white/15"
                  >
                    {isBn ? 'ম্যানুয়াল লিস্ট পেস্ট / এডিট' : 'Manual List Paste / Edit'}
                  </button>
                  <button
                    onClick={() =>
                      setState((prev) => ({
                        ...prev,
                        edgeSide: prev.edgeSide === 'left' ? 'right' : 'left',
                      }))
                    }
                    className="w-full rounded-xl bg-white/10 py-2 text-xs font-semibold hover:bg-white/15"
                  >
                    {isBn ? 'বাটন সাইড: ' : 'Handle Side: '}
                    {edgeSide === 'left' ? 'Left' : 'Right'}
                  </button>
                  <div className="rounded-xl bg-white/5 px-3 py-2">
                    <div className="mb-1.5 text-[11px] text-slate-300">
                      {isBn ? 'অটো হাইড টাইমার:' : 'Auto Hide Timer:'}
                    </div>
                    <div className="grid grid-cols-4 gap-1.5">
                      {[0, 3, 4, 5].map((sec) => {
                        const active = state.autoHideSeconds === sec;
                        return (
                          <button
                            key={sec}
                            type="button"
                            onClick={() =>
                              setState((prev) => ({ ...prev, autoHideSeconds: sec }))
                            }
                            className="rounded-lg py-1.5 text-[11px] font-bold transition"
                            style={{
                              backgroundColor: active ? accent : 'rgba(255,255,255,0.1)',
                              color: active ? '#0c0f16' : '#f3f2ee',
                            }}
                          >
                            {sec === 0 ? (isBn ? 'বন্ধ' : 'Off') : `${sec}s`}
                          </button>
                        );
                      })}
                    </div>
                  </div>
                  <label className="flex items-center justify-between rounded-xl bg-white/5 px-3 py-2 text-xs">
                    <span>{isBn ? 'লিস্ট শেষ হলে আবার শুরু (Loop)' : 'Loop from #1 when finished'}</span>
                    <input
                      type="checkbox"
                      checked={loopEnabled}
                      onChange={(e) =>
                        setState((prev) => ({ ...prev, loopEnabled: e.target.checked }))
                      }
                    />
                  </label>
                  <label className="flex items-center justify-between rounded-xl bg-white/5 px-3 py-2 text-xs">
                    <span>{isBn ? 'পেস্টের পর অটো Enter' : 'Auto Enter after paste'}</span>
                    <input
                      type="checkbox"
                      checked={autoEnter}
                      onChange={(e) =>
                        setState((prev) => ({ ...prev, autoEnter: e.target.checked }))
                      }
                    />
                  </label>
                  <button
                    onClick={() => {
                      setState((prev) => ({ ...prev, queue: [], currentIndex: 0 }));
                      setModal('none');
                      showToast(isBn ? 'লিস্ট ক্লিয়ার করা হয়েছে' : 'Queue cleared');
                    }}
                    className="flex w-full items-center justify-center gap-1.5 rounded-xl bg-red-500/20 py-2 text-xs font-semibold text-red-300 hover:bg-red-500/30"
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                    {isBn ? `লিস্ট ক্লিয়ার করুন (${queue.length})` : `Clear Queue (${queue.length})`}
                  </button>
                </div>
              </>
            )}

            {/* MANUAL LIST */}
            {modal === 'manual' && (
              <>
                <div className="mb-3 flex items-center justify-between">
                  <h3 className="text-sm font-bold" style={{ color: accent }}>
                    {isBn ? 'নাম্বার / নাম লিস্ট দিন' : 'Enter Numbers / Names'}
                  </h3>
                  <button onClick={() => setModal('none')} className="rounded-lg bg-white/10 p-1">
                    <X className="h-4 w-4" />
                  </button>
                </div>
                <textarea
                  value={manualText}
                  onChange={(e) => setManualText(e.target.value)}
                  rows={7}
                  placeholder={'017xxxxxxxx\n018xxxxxxxx\nRahim\nKarim'}
                  className="mb-3 w-full rounded-xl border border-white/15 bg-black/40 p-2.5 text-xs text-white outline-none"
                />
                <div className="grid grid-cols-2 gap-2">
                  <button
                    onClick={() => {
                      const lines = manualText
                        .split(/\r?\n/)
                        .map((s) => s.trim())
                        .filter(Boolean);
                      applyLines(lines, false);
                      setModal('none');
                    }}
                    className="rounded-xl py-2 text-xs font-bold text-[#0c0f16]"
                    style={{ backgroundColor: accent }}
                  >
                    {isBn ? 'রিপ্লেস' : 'Replace'}
                  </button>
                  <button
                    onClick={() => {
                      const lines = manualText
                        .split(/\r?\n/)
                        .map((s) => s.trim())
                        .filter(Boolean);
                      applyLines(lines, true);
                      setModal('none');
                    }}
                    className="rounded-xl bg-white/10 py-2 text-xs font-semibold hover:bg-white/20"
                  >
                    {isBn ? 'যোগ করুন' : 'Append'}
                  </button>
                </div>
              </>
            )}

            {/* QUEUE LIST */}
            {modal === 'list' && (
              <>
                <div className="mb-3 flex items-center justify-between">
                  <h3 className="text-sm font-bold" style={{ color: accent }}>
                    {isBn ? `সিরিয়াল লিস্ট (${queue.length})` : `Queue (${queue.length})`}
                  </h3>
                  <button onClick={() => setModal('none')} className="rounded-lg bg-white/10 p-1">
                    <X className="h-4 w-4" />
                  </button>
                </div>
                <div className="mb-3 max-h-64 space-y-1.5 overflow-y-auto pr-1">
                  {queue.length === 0 ? (
                    <div className="py-6 text-center text-xs text-slate-400">
                      {isBn ? 'কোনো আইটেম নেই' : 'No items yet'}
                    </div>
                  ) : (
                    queue.map((item, idx) => (
                      <button
                        key={`${idx}-${item.slice(0, 12)}`}
                        onClick={() => {
                          setState((prev) => ({ ...prev, currentIndex: idx }));
                          setModal('none');
                        }}
                        className={`flex w-full items-center gap-2 rounded-xl px-2.5 py-2 text-left text-xs ${
                          idx === safeIdx ? 'bg-white/20 font-semibold' : 'bg-white/5 hover:bg-white/10'
                        }`}
                      >
                        <span className="text-[11px] font-bold" style={{ color: idx === safeIdx ? accent : '#94A3B8' }}>
                          {idx + 1}.
                        </span>
                        <span className="truncate">{item}</span>
                      </button>
                    ))
                  )}
                </div>
                <button
                  onClick={() => setModal('settings')}
                  className="w-full rounded-xl bg-white/10 py-2 text-xs font-semibold hover:bg-white/20"
                >
                  {isBn ? 'ইমপোর্ট / সেটিংস' : 'Import / Settings'}
                </button>
              </>
            )}

            {/* SMART NOTE FOLDERS */}
            {modal === 'folders' && (
              <>
                <div className="mb-3 flex items-center justify-between">
                  <h3 className="text-sm font-bold" style={{ color: accent }}>
                    {isBn ? 'ফোল্ডার সিলেক্ট করুন' : 'Select Smart Note Folder'}
                  </h3>
                  <button onClick={() => setModal('none')} className="rounded-lg bg-white/10 p-1">
                    <X className="h-4 w-4" />
                  </button>
                </div>
                {folders.some((f) => f.hidden) && (
                  <label className="mb-2 flex items-center justify-between rounded-xl bg-white/5 px-3 py-1.5 text-[11px] text-slate-300">
                    <span>{isBn ? 'সিক্রেট ফোল্ডার দেখাও' : 'Show hidden folders'}</span>
                    <input
                      type="checkbox"
                      checked={showHiddenFolders}
                      onChange={(e) => setShowHiddenFolders(e.target.checked)}
                    />
                  </label>
                )}
                <div className="max-h-72 space-y-1.5 overflow-y-auto pr-1">
                  {folders
                    .filter((f) => showHiddenFolders || !f.hidden)
                    .map((folder) => {
                      const lineCount = folder.items?.length || 0;
                      const boxCount = Math.max(1, Math.ceil(lineCount / 100));
                      return (
                        <button
                          key={folder.id}
                          onClick={() => openFolderBoxes(folder)}
                          className="flex w-full items-center justify-between rounded-xl bg-white/5 px-3 py-2.5 text-left hover:bg-white/15"
                        >
                          <div className="min-w-0">
                            <div className="truncate text-xs font-bold text-white">
                              {folder.hidden ? '🔒 ' : '📁 '}
                              {folder.title}
                            </div>
                            <div className="text-[10px] text-slate-400">
                              {lineCount} {isBn ? 'টি লাইন' : 'lines'} • {boxCount}{' '}
                              {isBn ? 'টি বক্স' : 'box(es)'}
                            </div>
                          </div>
                          <ChevronRight className="h-4 w-4 shrink-0" style={{ color: accent }} />
                        </button>
                      );
                    })}
                </div>
              </>
            )}

            {/* SMART NOTE BOXES (100-item chunks) */}
            {modal === 'boxes' && activeFolder && (
              <>
                <div className="mb-2 flex items-center justify-between">
                  <h3 className="truncate text-sm font-bold" style={{ color: accent }}>
                    {activeFolder.title}
                  </h3>
                  <button onClick={() => setModal('none')} className="rounded-lg bg-white/10 p-1">
                    <X className="h-4 w-4" />
                  </button>
                </div>
                <div className="mb-2 grid grid-cols-3 gap-1.5 text-[11px]">
                  <button
                    onClick={() => setModal('folders')}
                    className="rounded-lg bg-white/10 py-1.5 font-semibold"
                  >
                    {isBn ? '← ফোল্ডার' : '← Folders'}
                  </button>
                  <button
                    onClick={() => {
                      const count = Math.ceil((activeFolder.items?.length || 0) / 100);
                      setSelectedBoxes(new Set(Array.from({ length: count }, (_, i) => i)));
                    }}
                    className="rounded-lg bg-white/10 py-1.5 font-semibold"
                  >
                    {isBn ? 'সব সিলেক্ট' : 'Select All'}
                  </button>
                  <button
                    onClick={() => setSelectedBoxes(new Set())}
                    className="rounded-lg bg-white/10 py-1.5 font-semibold"
                  >
                    {isBn ? 'ক্লিয়ার' : 'None'}
                  </button>
                </div>
                <div className="mb-2 max-h-56 space-y-1.5 overflow-y-auto pr-1">
                  {Array.from({
                    length: Math.ceil((activeFolder.items?.length || 0) / 100),
                  }).map((_, g) => {
                    const start = g * 100;
                    const end = Math.min(start + 100, activeFolder.items.length);
                    const slice = activeFolder.items.slice(start, end);
                    const markedCount = slice.filter((x) => x.marked).length;
                    const checked = selectedBoxes.has(g);
                    return (
                      <label
                        key={g}
                        className="flex cursor-pointer items-center gap-2.5 rounded-xl bg-white/5 px-2.5 py-2 hover:bg-white/10"
                      >
                        <input
                          type="checkbox"
                          checked={checked}
                          onChange={() =>
                            setSelectedBoxes((prev) => {
                              const next = new Set(prev);
                              if (next.has(g)) next.delete(g);
                              else next.add(g);
                              return next;
                            })
                          }
                        />
                        <div className="min-w-0 flex-1">
                          <div className="text-xs font-bold text-white">
                            {isBn ? `বক্স ${g + 1}` : `Box ${g + 1}`} ({start + 1}-{end}) •{' '}
                            {slice.length} {isBn ? 'লাইন' : 'lines'}
                          </div>
                          <div className="truncate text-[10px] text-slate-400">
                            {markedCount > 0 ? `✓ ${markedCount} • ` : ''}
                            {slice[0]?.text?.replace(/\n/g, ' ').slice(0, 38) || ''}
                          </div>
                        </div>
                      </label>
                    );
                  })}
                </div>
                <label className="mb-1 flex items-center justify-between text-[11px] text-slate-300">
                  <span>{isBn ? 'মার্ক করা লাইন বাদ দাও' : 'Skip marked (✓) lines'}</span>
                  <input
                    type="checkbox"
                    checked={skipMarked}
                    onChange={(e) => setSkipMarked(e.target.checked)}
                  />
                </label>
                <label className="mb-3 flex items-center justify-between text-[11px] text-slate-300">
                  <span>{isBn ? 'একাধিক লাইন আলাদা করো' : 'Split multi-line entries'}</span>
                  <input
                    type="checkbox"
                    checked={splitMultiLine}
                    onChange={(e) => setSplitMultiLine(e.target.checked)}
                  />
                </label>
                <div className="grid grid-cols-2 gap-2">
                  <button
                    onClick={() => importSelectedBoxes(false)}
                    className="rounded-xl py-2 text-xs font-bold text-[#0c0f16]"
                    style={{ backgroundColor: accent }}
                  >
                    {isBn ? 'ইমপোর্ট (নতুন)' : 'Import (Replace)'}
                  </button>
                  <button
                    onClick={() => importSelectedBoxes(true)}
                    className="rounded-xl bg-white/10 py-2 text-xs font-semibold hover:bg-white/20"
                  >
                    {isBn ? 'যোগ করুন' : 'Append'}
                  </button>
                </div>
              </>
            )}
          </div>
        </div>
      )}

      {/* Toast */}
      {toast && (
        <div className="fixed bottom-24 left-1/2 z-[60] -translate-x-1/2 rounded-full border border-white/15 bg-[#0f131c]/95 px-4 py-1.5 text-xs font-medium text-white shadow-xl">
          {toast}
        </div>
      )}
    </div>
  );
};
