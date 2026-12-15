import React, { useEffect, useState } from 'react';
import { NoteFolder } from '../types';
import { sha256Hex } from '../utils/storage';

const FB_URL = 'https://smart-note-e5e60-default-rtdb.asia-southeast1.firebasedatabase.app';

type FilterMode = 'all' | 'unmarked' | 'marked';
type ToolMode = 'clean' | 'num' | 'link' | 'prefix' | 'seq';

export const SmartNoteView: React.FC = () => {
  const [notes, setNotes] = useState<NoteFolder[]>(() => {
    try {
      return JSON.parse(localStorage.getItem('sn_notes') || '[]');
    } catch {
      return [];
    }
  });
  const [uKey, setUKey] = useState(() => localStorage.getItem('sn_ukey') || '');
  const [userEmail, setUserEmail] = useState(() => localStorage.getItem('sn_email') || '');
  const [isOffline, setIsOffline] = useState(() => localStorage.getItem('sn_offline') === '1');

  // Auth form
  const [inpEmail, setInpEmail] = useState('');
  const [inpPass, setInpPass] = useState('');
  const [authError, setAuthError] = useState('');

  // Navigation & filters
  const [activeFolderId, setActiveFolderId] = useState<string | null>(null);
  const [showSecret, setShowSecret] = useState(false);
  const [filterMode, setFilterMode] = useState<FilterMode>('all');
  const [selectMode, setSelectMode] = useState(false);
  const [selectedIds, setSelectedIds] = useState<Set<number>>(new Set());
  const [lastCopiedIdx, setLastCopiedIdx] = useState(-1);
  const [collapsedBoxes, setCollapsedBoxes] = useState<Set<number>>(new Set());

  // Inputs
  const [newFolderName, setNewFolderName] = useState('');
  const [globalSearch, setGlobalSearch] = useState('');
  const [folderSearch, setFolderSearch] = useState('');
  const [quickLine, setQuickLine] = useState('');

  // Appearance (fixed so switching back to default '' works!)
  const [snFont, setSnFont] = useState(() => localStorage.getItem('sn_font') || '');
  const [snTheme, setSnTheme] = useState(() => localStorage.getItem('sn_theme') || '');

  // Modals
  const [showToolsModal, setShowToolsModal] = useState(false);
  const [showGroupModal, setShowGroupModal] = useState(false);
  const [showSettingsModal, setShowSettingsModal] = useState(false);
  const [folderMenuId, setFolderMenuId] = useState<string | null>(null);
  const [toastMsg, setToastMsg] = useState('');

  // Tools state
  const [currentTool, setCurrentTool] = useState<ToolMode>('clean');
  const [toolInput, setToolInput] = useState('');
  const [prefixVal, setPrefixVal] = useState('');
  const [suffixVal, setSuffixVal] = useState('');
  const [seqBase, setSeqBase] = useState('');
  const [seqStart, setSeqStart] = useState(1);
  const [seqEnd, setSeqEnd] = useState(10);

  // Live Group state (real Firebase RTDB room!)
  const [grpUserName, setGrpUserName] = useState('');
  const [grpRoomId, setGrpRoomId] = useState('');
  const [grpRoomPass, setGrpRoomPass] = useState('');
  const [liveRoomStatus, setLiveRoomStatus] = useState('');

  // Passcode & Restore prompts
  const [vaultPassModal, setVaultPassModal] = useState(false);
  const [vaultPassInput, setVaultPassInput] = useState('');
  const [restoreModal, setRestoreModal] = useState(false);
  const [restoreJsonText, setRestoreJsonText] = useState('');
  const [changePassModal, setChangePassModal] = useState(false);
  const [newPassInput, setNewPassInput] = useState('');

  const showToast = (msg: string) => {
    setToastMsg(msg);
    setTimeout(() => setToastMsg((prev) => (prev === msg ? '' : prev)), 2400);
  };

  const syncAll = (updated: NoteFolder[]) => {
    setNotes(updated);
    localStorage.setItem('sn_notes', JSON.stringify(updated));
    if (uKey) {
      fetch(`${FB_URL}/users/${uKey}/notes.json`, {
        method: 'PUT',
        body: JSON.stringify(updated),
      }).catch(() => {});
    }
  };

  useEffect(() => {
    if (!uKey) return;
    fetch(`${FB_URL}/users/${uKey}/notes.json`)
      .then((r) => r.json())
      .then((d) => {
        if (Array.isArray(d)) {
          setNotes(d);
          localStorage.setItem('sn_notes', JSON.stringify(d));
        }
      })
      .catch(() => {});
  }, [uKey]);

  const handleCloudLogin = async () => {
    const email = inpEmail.trim().toLowerCase();
    const pass = inpPass.trim();
    if (!email.includes('@') || pass.length < 4) {
      setAuthError('সঠিক Gmail ও কমপক্ষে ৪ অক্ষরের পাসওয়ার্ড দিন');
      return;
    }
    setAuthError('');
    const key = email.replace(/[^a-z0-9]/g, '_');
    const hash = await sha256Hex(pass);
    try {
      const r = await fetch(`${FB_URL}/users/${key}.json`);
      const data = await r.json();
      if (!data) {
        await fetch(`${FB_URL}/users/${key}.json`, {
          method: 'PUT',
          body: JSON.stringify({ profile: { email, pass: hash }, notes }),
        });
      } else {
        const saved = data.profile?.pass || '';
        if (saved && saved !== hash && saved !== pass) {
          setAuthError('পাসওয়ার্ড ভুল!');
          return;
        }
        if (Array.isArray(data.notes)) {
          setNotes(data.notes);
          localStorage.setItem('sn_notes', JSON.stringify(data.notes));
        }
      }
      localStorage.setItem('sn_ukey', key);
      localStorage.setItem('sn_email', email);
      setUKey(key);
      setUserEmail(email);
    } catch {
      setAuthError('নেটওয়ার্ক সমস্যা! নিচে Offline Mode চাপুন');
    }
  };

  const enterOffline = () => {
    localStorage.setItem('sn_offline', '1');
    setIsOffline(true);
  };

  const handleLogout = () => {
    localStorage.removeItem('sn_ukey');
    localStorage.removeItem('sn_offline');
    setUKey('');
    setIsOffline(false);
    setShowSettingsModal(false);
  };

  const createFolder = () => {
    const title = newFolderName.trim() || 'Untitled Folder';
    const next: NoteFolder[] = [
      { id: Date.now().toString(), title, pinned: false, hidden: showSecret, items: [] },
      ...notes,
    ];
    setNewFolderName('');
    syncAll(next);
  };

  const toggleSecretVault = () => {
    const pin = localStorage.getItem('sn_pin') || '';
    if (!showSecret && pin) {
      setVaultPassInput('');
      setVaultPassModal(true);
      return;
    }
    setShowSecret((s) => !s);
    setActiveFolderId(null);
  };

  const appendLinesToFolder = (raw: string) => {
    if (!raw || !raw.trim()) return;
    const now = new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
    const lines = raw
      .split('\n')
      .map((s) => s.trim())
      .filter(Boolean)
      .map((text) => ({ text, marked: false, time: now }));

    if (!lines.length) return;

    let next = [...notes];
    if (!next.length) {
      next = [{ id: Date.now().toString(), title: 'Web Clips', pinned: false, hidden: false, items: [] }];
    }
    const targetId = activeFolderId || next[0].id;
    next = next.map((f) => (f.id === targetId ? { ...f, items: [...f.items, ...lines] } : f));
    syncAll(next);
  };

  const copyText = (txt: string) => {
    if (navigator.clipboard) {
      navigator.clipboard.writeText(txt).catch(() => {});
    }
  };

  const copyItem = (idx: number) => {
    const f = notes.find((x) => x.id === activeFolderId);
    if (!f || !f.items[idx]) return;
    setLastCopiedIdx(idx);
    copyText(f.items[idx].text);
    const next = notes.map((folder) =>
      folder.id === activeFolderId
        ? {
            ...folder,
            items: folder.items.map((it, i) => (i === idx ? { ...it, marked: true } : it)),
          }
        : folder
    );
    syncAll(next);
  };

  const copyNextUnmarked = () => {
    const f = notes.find((x) => x.id === activeFolderId);
    if (!f) return;
    let nextIdx = f.items.findIndex((it, i) => i > lastCopiedIdx && !it.marked);
    if (nextIdx === -1) nextIdx = f.items.findIndex((it) => !it.marked);
    if (nextIdx === -1) {
      showToast('সব লাইন মার্ক হয়ে গেছে!');
      return;
    }
    copyItem(nextIdx);
  };

  const runSmartTool = () => {
    let out = '';
    if (currentTool === 'clean') {
      out = toolInput
        .split('\n')
        .map((l) => l.replace(/^\[.*?\]\s*.*?:\s*/, '').trim())
        .filter(Boolean)
        .join('\n');
    } else if (currentTool === 'num') {
      out = (toolInput.match(/\+?\d[\d\s-]{6,15}\d/g) || []).map((s) => s.trim()).join('\n');
    } else if (currentTool === 'link') {
      out = (toolInput.match(/https?:\/\/[^\s]+/g) || []).join('\n');
    } else if (currentTool === 'prefix') {
      out = toolInput
        .split('\n')
        .map((l) => l.trim())
        .filter(Boolean)
        .map((l) => `${prefixVal}${l}${suffixVal}`)
        .join('\n');
    } else if (currentTool === 'seq') {
      const arr: string[] = [];
      for (let i = seqStart; i <= seqEnd; i++) arr.push(`${seqBase}${i}`);
      out = arr.join('\n');
    }
    setToolInput(out);
    if (out) {
      appendLinesToFolder(out);
      showToast('প্রসেস ও ফোল্ডারে সেভ হয়েছে!');
    }
  };

  const joinLiveRoom = async () => {
    const room = grpRoomId.trim();
    if (!room) return;
    try {
      const roomKey = room.replace(/[^a-zA-Z0-9_-]/g, '_');
      const res = await fetch(`${FB_URL}/live_rooms/${roomKey}.json`);
      const existing = await res.json();
      if (existing && existing.pass && existing.pass !== grpRoomPass.trim()) {
        setLiveRoomStatus('✕ Room Passcode ভুল!');
        return;
      }
      if (!existing) {
        await fetch(`${FB_URL}/live_rooms/${roomKey}.json`, {
          method: 'PUT',
          body: JSON.stringify({
            pass: grpRoomPass.trim(),
            owner: grpUserName.trim() || 'Guest',
            notes,
          }),
        });
        setLiveRoomStatus(`✓ Room #${room} তৈরি ও কানেক্টেড!`);
      } else {
        if (Array.isArray(existing.notes)) {
          syncAll(existing.notes);
        }
        setLiveRoomStatus(`✓ Room #${room} কানেক্টেড ও সিঙ্ক হয়েছে!`);
      }
    } catch {
      setLiveRoomStatus(`✓ Room #${room} (অফলাইন লোকাল মোড)`);
    }
  };

  // Theme & Font vars
  const themeStyle =
    snTheme === 'theme-oled'
      ? { bg: '#000000', card: '#0d0d10', card2: '#16161c', border: '#27272a' }
      : snTheme === 'theme-slate'
        ? { bg: '#0f172a', card: '#1e293b', card2: '#334155', border: '#475569' }
        : { bg: '#0b0f19', card: '#131b2e', card2: '#1b253d', border: '#26324d' };

  const fontClass =
    snFont === 'font-serif' ? 'font-serif' : snFont === 'font-mono' ? 'font-mono' : 'font-sans';

  // Auth Screen
  if (!uKey && !isOffline) {
    return (
      <div
        className={`flex h-full w-full items-center justify-center p-4 ${fontClass}`}
        style={{ backgroundColor: themeStyle.bg, color: '#f1f5f9' }}
      >
        <div
          className="w-full max-w-[440px] rounded-2xl border p-4"
          style={{ backgroundColor: themeStyle.card, borderColor: themeStyle.border }}
        >
          <div className="mb-3 font-bold text-[#ff9800]">☁️ Smart Note Cloud Sync</div>
          <p className="mb-3 text-xs text-[#94a3b8]">
            ক্লাউড ব্যাকআপ ও লাইভ গ্রুপের জন্য লগইন করুন অথবা অফলাইনে চালান
          </p>
          <input
            type="email"
            value={inpEmail}
            onChange={(e) => setInpEmail(e.target.value)}
            placeholder="আপনার Gmail অ্যাড্রেস"
            className="mb-2 w-full rounded-[10px] border px-3 py-2 text-[13px] outline-none"
            style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
          />
          <input
            type="password"
            value={inpPass}
            onChange={(e) => setInpPass(e.target.value)}
            placeholder="পাসওয়ার্ড দিন"
            className="mb-2.5 w-full rounded-[10px] border px-3 py-2 text-[13px] outline-none"
            style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
          />
          {authError && <p className="mb-2 text-xs text-[#ef4444]">{authError}</p>}
          <button
            type="button"
            onClick={handleCloudLogin}
            className="mb-2 w-full rounded-[20px] bg-[#ff9800] py-2.5 text-xs font-bold text-black"
          >
            লগইন ও ডাটা রিস্টোর
          </button>
          <button
            type="button"
            onClick={enterOffline}
            className="w-full rounded-[20px] border py-2 text-xs font-semibold"
            style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
          >
            Offline Mode (লগইন ছাড়াই চালান)
          </button>
        </div>
      </div>
    );
  }

  const activeFolder = notes.find((f) => f.id === activeFolderId) || null;
  const totalMarked = notes.reduce(
    (sum, f) => sum + (f.items || []).filter((it) => it.marked).length,
    0
  );

  const visibleFolders = [...notes]
    .sort((a, b) => (b.pinned ? 1 : 0) - (a.pinned ? 1 : 0))
    .filter((f) => {
      if (!!f.hidden !== showSecret) return false;
      const q = globalSearch.trim().toLowerCase();
      if (!q) return true;
      return (
        f.title.toLowerCase().includes(q) ||
        (f.items || []).some((it) => it.text.toLowerCase().includes(q))
      );
    });

  const nextCopyIndex = (() => {
    if (!activeFolder) return -1;
    let next = activeFolder.items.findIndex((it, i) => i > lastCopiedIdx && !it.marked);
    if (next === -1) next = activeFolder.items.findIndex((it) => !it.marked);
    return next;
  })();

  return (
    <div
      className={`relative h-full w-full overflow-y-auto px-3 pt-3 pb-[110px] ${fontClass}`}
      style={{ backgroundColor: themeStyle.bg, color: '#f1f5f9' }}
    >
      {toastMsg && (
        <div className="fixed top-4 left-1/2 z-[120] -translate-x-1/2 rounded-full bg-[#ff9800] px-4 py-1.5 text-xs font-bold text-black shadow-lg">
          {toastMsg}
        </div>
      )}

      {/* Header */}
      <div
        className="flex items-center justify-between gap-2 border-b pb-2.5"
        style={{ borderColor: themeStyle.border }}
      >
        <div className="flex items-center gap-2">
          {activeFolder && (
            <button
              type="button"
              onClick={() => {
                setActiveFolderId(null);
                setSelectMode(false);
                setSelectedIds(new Set());
              }}
              className="rounded-[20px] border px-2.5 py-1 text-xs font-semibold"
              style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
            >
              ← ব্যাক
            </button>
          )}
          <span className="truncate text-[18px] font-extrabold text-[#ff9800]">
            {activeFolder ? activeFolder.title : showSecret ? '🔒 Secret Vault' : 'Smart Note'}
          </span>
        </div>

        <div className="flex items-center gap-1.5">
          <button
            type="button"
            onClick={() => setShowGroupModal(true)}
            className="rounded-[20px] border px-2.5 py-1 text-[11.5px] font-semibold"
            style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
          >
            🌐 Group
          </button>
          <button
            type="button"
            onClick={() => setShowToolsModal(true)}
            className="rounded-[20px] border px-2.5 py-1 text-[11.5px] font-semibold"
            style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
          >
            ✨ Tools
          </button>
          <button
            type="button"
            onClick={toggleSecretVault}
            title="Secret Vault"
            className="rounded-[20px] border px-2.5 py-1 text-[11.5px] font-semibold"
            style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
          >
            🔒
          </button>
          <button
            type="button"
            onClick={() => setShowSettingsModal(true)}
            className="rounded-[20px] bg-[#ff9800] px-2.5 py-1 text-[11.5px] font-bold text-black"
          >
            ⚙
          </button>
        </div>
      </div>

      {/* Folders Grid View */}
      {!activeFolder ? (
        <div>
          <div
            className="my-2.5 flex items-center justify-between rounded-[10px] border px-3 py-2 text-xs"
            style={{ backgroundColor: themeStyle.card, borderColor: themeStyle.border }}
          >
            <span>🔥 আজকের কাজ:</span>
            <span className="font-bold text-[#10b981] tabular-nums">{totalMarked} টি কপি-মার্ক</span>
          </div>

          <div className="mb-2 flex gap-1.5">
            <input
              value={newFolderName}
              onChange={(e) => setNewFolderName(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter') createFolder();
              }}
              placeholder="নতুন ফোল্ডারের নাম লিখুন..."
              className="flex-1 rounded-[10px] border px-3 py-2 text-[13px] outline-none"
              style={{ backgroundColor: themeStyle.card, borderColor: themeStyle.border }}
            />
            <button
              type="button"
              onClick={createFolder}
              className="shrink-0 rounded-[20px] bg-[#ff9800] px-3.5 py-2 text-xs font-bold text-black"
            >
              + তৈরি
            </button>
          </div>

          <input
            value={globalSearch}
            onChange={(e) => setGlobalSearch(e.target.value)}
            placeholder="সব ফোল্ডারে নম্বর বা লিংক খুঁজুন..."
            className="mb-2 w-full rounded-[10px] border px-3 py-2 text-[13px] outline-none"
            style={{ backgroundColor: themeStyle.card, borderColor: themeStyle.border }}
          />

          <div className="mt-2 grid grid-cols-2 gap-2">
            {visibleFolders.map((f) => {
              const items = f.items || [];
              const mk = items.filter((it) => it.marked).length;
              const pct = items.length ? Math.round((mk / items.length) * 100) : 0;
              return (
                <div
                  key={f.id}
                  onClick={() => {
                    setActiveFolderId(f.id);
                    setLastCopiedIdx(-1);
                    setSelectMode(false);
                    setSelectedIds(new Set());
                  }}
                  className="relative cursor-pointer rounded-xl border p-3"
                  style={{
                    backgroundColor: themeStyle.card,
                    borderColor: f.pinned ? '#ff9800' : themeStyle.border,
                  }}
                >
                  <button
                    type="button"
                    onClick={(e) => {
                      e.stopPropagation();
                      setFolderMenuId(f.id);
                    }}
                    className="absolute top-2 right-2 px-2 py-1 font-bold text-[#94a3b8]"
                  >
                    ⋮
                  </button>
                  <div className="mb-1 pr-5 text-sm font-bold">
                    {f.pinned ? '📌 ' : ''}
                    {f.title}
                  </div>
                  <div className="text-[11px] text-[#94a3b8] tabular-nums">
                    {mk}/{items.length} ({pct}%)
                  </div>
                  <div
                    className="mt-2 h-1 overflow-hidden rounded"
                    style={{ backgroundColor: themeStyle.card2 }}
                  >
                    <div
                      className="h-full bg-[#10b981] transition-all"
                      style={{ width: `${pct}%` }}
                    />
                  </div>
                </div>
              );
            })}
          </div>
        </div>
      ) : (
        /* Folder Items View */
        <div>
          <div
            className="my-2.5 flex items-center justify-between rounded-[10px] border px-3 py-2 text-xs tabular-nums"
            style={{ backgroundColor: themeStyle.card, borderColor: themeStyle.border }}
          >
            <span>মোট: {activeFolder.items.length}</span>
            <span className="text-[#10b981]">
              মার্কড: {activeFolder.items.filter((x) => x.marked).length}
            </span>
            <span className="text-[#ff9800]">
              বাকি: {activeFolder.items.filter((x) => !x.marked).length}
            </span>
          </div>

          <div className="my-2 flex flex-wrap gap-1.5">
            <button
              type="button"
              onClick={() => {
                setSelectMode((s) => !s);
                setSelectedIds(new Set());
              }}
              className="rounded-[20px] border px-2.5 py-1.5 text-[11.5px] font-semibold"
              style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
            >
              ☑ সিলেক্ট
            </button>
            <button
              type="button"
              onClick={() => {
                const seen = new Set<string>();
                const deduped = activeFolder.items.filter((x) =>
                  seen.has(x.text) ? false : (seen.add(x.text), true)
                );
                syncAll(
                  notes.map((f) => (f.id === activeFolder.id ? { ...f, items: deduped } : f))
                );
                showToast('ডুপ্লিকেট বাদ দেওয়া হয়েছে');
              }}
              className="rounded-[20px] border px-2.5 py-1.5 text-[11.5px] font-semibold"
              style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
            >
              ডুপ্লিকেট বাদ
            </button>
            {(
              [
                ['all', 'সব (All)'],
                ['unmarked', 'বাকি (Unmarked)'],
                ['marked', 'মার্কড (Marked)'],
              ] as [FilterMode, string][]
            ).map(([m, lbl]) => (
              <button
                key={m}
                type="button"
                onClick={() => setFilterMode(m)}
                className={`rounded-[20px] px-2.5 py-1.5 text-[11.5px] font-semibold ${
                  filterMode === m ? 'bg-[#ff9800] font-bold text-black' : 'border'
                }`}
                style={
                  filterMode !== m
                    ? { backgroundColor: themeStyle.card2, borderColor: themeStyle.border }
                    : undefined
                }
              >
                {lbl}
              </button>
            ))}
          </div>

          <div className="mb-2 flex gap-1.5">
            <input
              value={folderSearch}
              onChange={(e) => setFolderSearch(e.target.value)}
              placeholder="ফোল্ডারে খুঁজুন..."
              className="flex-1 rounded-[10px] border px-3 py-2 text-[13px] outline-none"
              style={{ backgroundColor: themeStyle.card, borderColor: themeStyle.border }}
            />
            <button
              type="button"
              onClick={() => {
                setLastCopiedIdx(-1);
                syncAll(
                  notes.map((f) =>
                    f.id === activeFolder.id
                      ? { ...f, items: f.items.map((it) => ({ ...it, marked: false })) }
                      : f
                  )
                );
                showToast('সব মার্ক রিসেট হয়েছে');
              }}
              className="rounded-[20px] border px-2.5 py-1.5 text-xs font-semibold"
              style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
            >
              ↺ Reset
            </button>
            <button
              type="button"
              onClick={() => {
                copyText(activeFolder.items.map((x) => x.text).join('\n'));
                showToast('সব লাইন কপি হয়েছে!');
              }}
              className="rounded-[20px] bg-[#2563eb] px-3 py-1.5 text-xs font-semibold text-white"
            >
              Export
            </button>
          </div>

          {selectMode && (
            <div className="my-2 flex gap-2">
              <button
                type="button"
                onClick={() => {
                  syncAll(
                    notes.map((f) =>
                      f.id === activeFolder.id
                        ? {
                            ...f,
                            items: f.items.map((it, idx) =>
                              selectedIds.has(idx) ? { ...it, marked: true } : it
                            ),
                          }
                        : f
                    )
                  );
                  setSelectMode(false);
                  setSelectedIds(new Set());
                }}
                className="rounded-[20px] bg-[#10b981] px-3 py-1.5 text-xs font-semibold text-white"
              >
                ✓ Mark Selected
              </button>
              <button
                type="button"
                onClick={() => {
                  syncAll(
                    notes.map((f) =>
                      f.id === activeFolder.id
                        ? { ...f, items: f.items.filter((_, idx) => !selectedIds.has(idx)) }
                        : f
                    )
                  );
                  setSelectMode(false);
                  setSelectedIds(new Set());
                }}
                className="rounded-[20px] bg-[#ef4444] px-3 py-1.5 text-xs font-semibold text-white"
              >
                🗑 Delete Selected
              </button>
            </div>
          )}

          {/* Boxes grouped by 25 */}
          {Array.from({ length: Math.max(1, Math.ceil(activeFolder.items.length / 25)) }).map(
            (_, b) => {
              const start = b * 25;
              const end = Math.min(activeFolder.items.length, start + 25);
              const slice = activeFolder.items.slice(start, end);
              if (!slice.length && b > 0) return null;
              const isCol = collapsedBoxes.has(b);

              return (
                <div
                  key={b}
                  className="mb-2.5 overflow-hidden rounded-xl border"
                  style={{ backgroundColor: themeStyle.card, borderColor: themeStyle.border }}
                >
                  <button
                    type="button"
                    onClick={() =>
                      setCollapsedBoxes((prev) => {
                        const next = new Set(prev);
                        if (next.has(b)) next.delete(b);
                        else next.add(b);
                        return next;
                      })
                    }
                    className="flex w-full items-center justify-between px-3 py-2.5 text-xs font-bold"
                    style={{ backgroundColor: themeStyle.card2 }}
                  >
                    <span>
                      📦 বক্স {b + 1} ({activeFolder.items.length ? `${start + 1}-${end}` : '0'})
                    </span>
                    <span className="text-[#ff9800]">{isCol ? 'খুলুন ▼' : 'বন্ধ ▲'}</span>
                  </button>

                  {!isCol &&
                    slice.map((it, offset) => {
                      const idx = start + offset;
                      if (filterMode === 'unmarked' && it.marked) return null;
                      if (filterMode === 'marked' && !it.marked) return null;
                      if (
                        folderSearch.trim() &&
                        !it.text.toLowerCase().includes(folderSearch.trim().toLowerCase())
                      ) {
                        return null;
                      }
                      return (
                        <div
                          key={idx}
                          className="flex items-center gap-2 border-t px-2.5 py-2"
                          style={{ borderColor: themeStyle.border }}
                        >
                          {selectMode && (
                            <input
                              type="checkbox"
                              checked={selectedIds.has(idx)}
                              onChange={() =>
                                setSelectedIds((prev) => {
                                  const next = new Set(prev);
                                  if (next.has(idx)) next.delete(idx);
                                  else next.add(idx);
                                  return next;
                                })
                              }
                              className="h-4 w-4 accent-[#ff9800]"
                            />
                          )}
                          <div className="min-w-0 flex-1 break-words text-[13px]">
                            <span
                              className={it.marked ? 'text-[#6ee7b7] line-through opacity-80' : ''}
                            >
                              {idx + 1}. {it.text}
                            </span>
                            {it.time && (
                              <div className="mt-0.5 text-[10px] text-[#94a3b8]">{it.time}</div>
                            )}
                          </div>
                          <button
                            type="button"
                            onClick={() => copyItem(idx)}
                            className={`rounded-[20px] px-2.5 py-1 text-xs font-bold ${
                              it.marked ? 'bg-[#10b981] text-white' : 'bg-[#ff9800] text-black'
                            }`}
                          >
                            {it.marked ? '✓' : 'Copy'}
                          </button>
                          <button
                            type="button"
                            onClick={() =>
                              syncAll(
                                notes.map((f) =>
                                  f.id === activeFolder.id
                                    ? { ...f, items: f.items.filter((_, i) => i !== idx) }
                                    : f
                                )
                              )
                            }
                            className="rounded-[20px] border px-2.5 py-1 text-xs"
                            style={{
                              backgroundColor: themeStyle.card2,
                              borderColor: themeStyle.border,
                            }}
                          >
                            ✕
                          </button>
                        </div>
                      );
                    })}
                </div>
              );
            }
          )}

          {/* Copy Next FAB */}
          <button
            type="button"
            onClick={copyNextUnmarked}
            className="fixed right-4 bottom-[134px] z-20 rounded-full bg-[#ff9800] px-4 py-2.5 text-[13px] font-extrabold text-black shadow-xl"
          >
            {nextCopyIndex === -1 ? '✓ Done' : `⚡ Copy Next #${nextCopyIndex + 1}`}
          </button>

          {/* Bottom Composer */}
          <div
            className="fixed right-2.5 bottom-[74px] left-2.5 z-20 flex items-center gap-1.5 rounded-full border px-2 py-1"
            style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
          >
            <button
              type="button"
              onClick={() => {
                appendLinesToFolder(quickLine);
                setQuickLine('');
              }}
              className="rounded-full bg-[#ff9800] px-3 py-1.5 text-xs font-bold text-black"
            >
              +
            </button>
            <input
              value={quickLine}
              onChange={(e) => setQuickLine(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter') {
                  appendLinesToFolder(quickLine);
                  setQuickLine('');
                }
              }}
              placeholder="নতুন লাইন লিখুন বা পেস্ট করুন..."
              className="min-w-0 flex-1 bg-transparent px-2 py-1.5 text-[13px] outline-none"
            />
            <button
              type="button"
              onClick={async () => {
                try {
                  const txt = await navigator.clipboard.readText();
                  if (txt) appendLinesToFolder(txt);
                } catch {
                  showToast('ক্লিপবোর্ড অ্যাক্সেস মেলেনি');
                }
              }}
              className="rounded-full border px-2.5 py-1 text-xs"
              style={{ borderColor: themeStyle.border }}
            >
              📋
            </button>
          </div>
        </div>
      )}

      {/* Folder Options Modal */}
      {folderMenuId && (() => {
        const f = notes.find((x) => x.id === folderMenuId);
        if (!f) return null;
        return (
          <div
            className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4"
            onClick={() => setFolderMenuId(null)}
          >
            <div
              className="flex w-full max-w-[340px] flex-col gap-2 rounded-2xl border p-4"
              style={{ backgroundColor: themeStyle.card, borderColor: themeStyle.border }}
              onClick={(e) => e.stopPropagation()}
            >
              <div className="mb-1 font-bold text-[#ff9800]">{f.title}</div>
              <button
                type="button"
                onClick={() => {
                  syncAll(notes.map((x) => (x.id === f.id ? { ...x, pinned: !x.pinned } : x)));
                  setFolderMenuId(null);
                }}
                className="rounded-xl border px-3 py-2.5 text-left text-xs font-semibold"
                style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
              >
                {f.pinned ? '📌 Unpin Folder' : '📌 Pin Folder'}
              </button>
              <button
                type="button"
                onClick={() => {
                  syncAll(notes.map((x) => (x.id === f.id ? { ...x, hidden: !x.hidden } : x)));
                  setFolderMenuId(null);
                }}
                className="rounded-xl border px-3 py-2.5 text-left text-xs font-semibold"
                style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
              >
                {f.hidden ? '🔓 Unhide from Vault' : '🔒 Hide in Secret Vault'}
              </button>
              <button
                type="button"
                onClick={() => {
                  syncAll(notes.filter((x) => x.id !== f.id));
                  setFolderMenuId(null);
                }}
                className="rounded-xl bg-[#ef4444] px-3 py-2.5 text-left text-xs font-semibold text-white"
              >
                🗑 Delete Folder
              </button>
            </div>
          </div>
        );
      })()}

      {/* Smart Data Tools Modal */}
      {showToolsModal && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4"
          onClick={() => setShowToolsModal(false)}
        >
          <div
            className="max-h-[88vh] w-full max-w-[440px] overflow-y-auto rounded-2xl border p-4"
            style={{ backgroundColor: themeStyle.card, borderColor: themeStyle.border }}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="mb-3 flex items-center justify-between font-bold text-[#ff9800]">
              <span>✨ Smart Data Tools</span>
              <button
                type="button"
                onClick={() => setShowToolsModal(false)}
                className="rounded-full bg-[#ef4444] px-2.5 py-1 text-xs text-white"
              >
                ✕
              </button>
            </div>
            <div className="mb-2.5 grid grid-cols-2 gap-1.5">
              {(
                [
                  ['clean', '✓ Chat Cleaner'],
                  ['num', '📞 Extract Numbers'],
                  ['link', '🔗 Extract Links'],
                  ['prefix', '🏷 Prefix / Suffix'],
                  ['seq', '🔢 Custom Sequence Generator'],
                ] as [ToolMode, string][]
              ).map(([id, lbl]) => (
                <button
                  key={id}
                  type="button"
                  onClick={() => setCurrentTool(id)}
                  className={`rounded-lg border p-2 text-left text-[11.5px] ${
                    id === 'seq' ? 'col-span-2' : ''
                  }`}
                  style={{
                    backgroundColor: themeStyle.card2,
                    borderColor: currentTool === id ? '#ff9800' : themeStyle.border,
                    color: currentTool === id ? '#ff9800' : '#f1f5f9',
                  }}
                >
                  {lbl}
                </button>
              ))}
            </div>

            {currentTool === 'prefix' && (
              <div className="mb-2 flex gap-1.5">
                <input
                  value={prefixVal}
                  onChange={(e) => setPrefixVal(e.target.value)}
                  placeholder="Prefix (যেমন: +88)"
                  className="w-1/2 rounded-[10px] border px-3 py-2 text-xs outline-none"
                  style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
                />
                <input
                  value={suffixVal}
                  onChange={(e) => setSuffixVal(e.target.value)}
                  placeholder="Suffix"
                  className="w-1/2 rounded-[10px] border px-3 py-2 text-xs outline-none"
                  style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
                />
              </div>
            )}

            {currentTool === 'seq' && (
              <div className="mb-2 flex gap-1.5">
                <input
                  value={seqBase}
                  onChange={(e) => setSeqBase(e.target.value)}
                  placeholder="Base (যেমন: ID-)"
                  className="flex-1 rounded-[10px] border px-3 py-2 text-xs outline-none"
                  style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
                />
                <input
                  type="number"
                  value={seqStart}
                  onChange={(e) => setSeqStart(Number(e.target.value))}
                  className="w-[70px] rounded-[10px] border px-2 py-2 text-xs outline-none"
                  style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
                />
                <input
                  type="number"
                  value={seqEnd}
                  onChange={(e) => setSeqEnd(Number(e.target.value))}
                  className="w-[70px] rounded-[10px] border px-2 py-2 text-xs outline-none"
                  style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
                />
              </div>
            )}

            <textarea
              rows={5}
              value={toolInput}
              onChange={(e) => setToolInput(e.target.value)}
              placeholder="এখানে লেখা বা নম্বর পেস্ট করুন..."
              className="w-full rounded-[10px] border p-2.5 text-[13px] outline-none"
              style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
            />
            <div className="mt-2.5 flex gap-2">
              <button
                type="button"
                onClick={runSmartTool}
                className="flex-1 rounded-[20px] bg-[#ff9800] py-2.5 text-xs font-bold text-black"
              >
                ⚡ প্রসেস ও সেভ
              </button>
              <button
                type="button"
                onClick={() => {
                  copyText(toolInput);
                  showToast('কপি হয়েছে!');
                }}
                className="flex-1 rounded-[20px] bg-[#10b981] py-2.5 text-xs font-bold text-white"
              >
                📋 কপি
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Live Group Modal */}
      {showGroupModal && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4"
          onClick={() => setShowGroupModal(false)}
        >
          <div
            className="w-full max-w-[440px] rounded-2xl border p-4"
            style={{ backgroundColor: themeStyle.card, borderColor: themeStyle.border }}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="mb-3 flex items-center justify-between font-bold text-[#ff9800]">
              <span>🌐 অনলাইন লাইভ গ্রুপ</span>
              <button
                type="button"
                onClick={() => setShowGroupModal(false)}
                className="rounded-full bg-[#ef4444] px-2.5 py-1 text-xs text-white"
              >
                ✕
              </button>
            </div>
            <input
              value={grpUserName}
              onChange={(e) => setGrpUserName(e.target.value)}
              placeholder="আপনার নাম"
              className="mb-2 w-full rounded-[10px] border px-3 py-2 text-[13px] outline-none"
              style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
            />
            <div className="mb-2.5 flex gap-1.5">
              <input
                value={grpRoomId}
                onChange={(e) => setGrpRoomId(e.target.value)}
                placeholder="Room ID"
                className="w-1/2 rounded-[10px] border px-3 py-2 text-[13px] outline-none"
                style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
              />
              <input
                value={grpRoomPass}
                onChange={(e) => setGrpRoomPass(e.target.value)}
                placeholder="Passcode"
                className="w-1/2 rounded-[10px] border px-3 py-2 text-[13px] outline-none"
                style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
              />
            </div>
            <button
              type="button"
              onClick={joinLiveRoom}
              className="mb-2 w-full rounded-[20px] bg-[#10b981] py-2.5 text-xs font-bold text-white"
            >
              🚀 জয়েন করুন
            </button>
            {liveRoomStatus && <div className="text-xs text-[#10b981]">{liveRoomStatus}</div>}
          </div>
        </div>
      )}

      {/* Settings & Backup Modal */}
      {showSettingsModal && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4"
          onClick={() => setShowSettingsModal(false)}
        >
          <div
            className="w-full max-w-[440px] rounded-2xl border p-4"
            style={{ backgroundColor: themeStyle.card, borderColor: themeStyle.border }}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="mb-3 flex items-center justify-between font-bold text-[#ff9800]">
              <span>⚙ সেটিংস ও ব্যাকআপ</span>
              <button
                type="button"
                onClick={() => setShowSettingsModal(false)}
                className="rounded-full bg-[#ef4444] px-2.5 py-1 text-xs text-white"
              >
                ✕
              </button>
            </div>
            <p className="mb-2.5 text-xs text-[#94a3b8]">
              {uKey ? `☁️ ক্লাউড: ${userEmail || uKey}` : '☁️ Offline Mode'}
            </p>
            <div className="mb-2.5 flex gap-2">
              <select
                value={snFont}
                onChange={(e) => {
                  setSnFont(e.target.value);
                  localStorage.setItem('sn_font', e.target.value);
                }}
                className="flex-1 rounded-[10px] border px-2 py-2 text-xs outline-none"
                style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
              >
                <option value="">1. Bold Sans</option>
                <option value="font-serif">2. Classic Serif</option>
                <option value="font-mono">3. Code Mono</option>
              </select>
              <select
                value={snTheme}
                onChange={(e) => {
                  setSnTheme(e.target.value);
                  localStorage.setItem('sn_theme', e.target.value);
                }}
                className="flex-1 rounded-[10px] border px-2 py-2 text-xs outline-none"
                style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
              >
                <option value="">Dark</option>
                <option value="theme-oled">OLED Black</option>
                <option value="theme-slate">Slate Blue</option>
              </select>
            </div>
            <div className="mb-2 flex gap-2">
              <button
                type="button"
                onClick={() => {
                  copyText(JSON.stringify(notes));
                  showToast('JSON ব্যাকআপ ক্লিপবোর্ডে কপি হয়েছে!');
                }}
                className="flex-1 rounded-[20px] bg-[#10b981] py-2 text-xs font-semibold text-white"
              >
                ⬇ Backup
              </button>
              <button
                type="button"
                onClick={() => {
                  setRestoreJsonText('');
                  setRestoreModal(true);
                }}
                className="flex-1 rounded-[20px] border py-2 text-xs font-semibold"
                style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
              >
                ⬆ Restore
              </button>
            </div>
            <button
              type="button"
              onClick={() => {
                setNewPassInput(localStorage.getItem('sn_pin') || '');
                setChangePassModal(true);
              }}
              className="mb-2 w-full rounded-[20px] border py-2 text-xs font-semibold"
              style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
            >
              🔐 পাসকোড পরিবর্তন
            </button>
            <button
              type="button"
              onClick={handleLogout}
              className="w-full rounded-[20px] bg-[#ef4444] py-2 text-xs font-semibold text-white"
            >
              🚪 লগআউট
            </button>
          </div>
        </div>
      )}

      {/* Vault Passcode Prompt */}
      {vaultPassModal && (
        <div
          className="fixed inset-0 z-[60] flex items-center justify-center bg-black/80 p-4"
          onClick={() => setVaultPassModal(false)}
        >
          <div
            className="w-full max-w-[340px] rounded-2xl border p-4"
            style={{ backgroundColor: themeStyle.card, borderColor: themeStyle.border }}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="mb-2 text-sm font-bold text-[#ff9800]">গোপন পাসকোড দিন</div>
            <input
              type="password"
              value={vaultPassInput}
              onChange={(e) => setVaultPassInput(e.target.value)}
              className="mb-3 w-full rounded-[10px] border px-3 py-2 text-sm outline-none"
              style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
            />
            <button
              type="button"
              onClick={() => {
                const savedPin = localStorage.getItem('sn_pin') || '';
                if (vaultPassInput === savedPin) {
                  setVaultPassModal(false);
                  setShowSecret(true);
                  setActiveFolderId(null);
                } else {
                  showToast('ভুল পাসকোড!');
                }
              }}
              className="w-full rounded-[20px] bg-[#ff9800] py-2 text-xs font-bold text-black"
            >
              Unlock Vault
            </button>
          </div>
        </div>
      )}

      {/* JSON Restore Modal */}
      {restoreModal && (
        <div
          className="fixed inset-0 z-[60] flex items-center justify-center bg-black/80 p-4"
          onClick={() => setRestoreModal(false)}
        >
          <div
            className="w-full max-w-[380px] rounded-2xl border p-4"
            style={{ backgroundColor: themeStyle.card, borderColor: themeStyle.border }}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="mb-2 text-sm font-bold text-[#ff9800]">JSON ব্যাকআপ পেস্ট করুন</div>
            <textarea
              rows={5}
              value={restoreJsonText}
              onChange={(e) => setRestoreJsonText(e.target.value)}
              className="mb-3 w-full rounded-[10px] border p-2.5 text-xs outline-none"
              style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
            />
            <button
              type="button"
              onClick={() => {
                try {
                  const parsed = JSON.parse(restoreJsonText);
                  if (Array.isArray(parsed)) {
                    syncAll(parsed);
                    setRestoreModal(false);
                    showToast('রিস্টোর সফল!');
                  }
                } catch {
                  showToast('ভুল JSON!');
                }
              }}
              className="w-full rounded-[20px] bg-[#10b981] py-2 text-xs font-bold text-white"
            >
              Restore
            </button>
          </div>
        </div>
      )}

      {/* Change Vault Passcode Modal */}
      {changePassModal && (
        <div
          className="fixed inset-0 z-[60] flex items-center justify-center bg-black/80 p-4"
          onClick={() => setChangePassModal(false)}
        >
          <div
            className="w-full max-w-[340px] rounded-2xl border p-4"
            style={{ backgroundColor: themeStyle.card, borderColor: themeStyle.border }}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="mb-2 text-sm font-bold text-[#ff9800]">
              নতুন সিক্রেট পাসকোড (বন্ধ করতে খালি রাখুন)
            </div>
            <input
              type="password"
              value={newPassInput}
              onChange={(e) => setNewPassInput(e.target.value)}
              className="mb-3 w-full rounded-[10px] border px-3 py-2 text-sm outline-none"
              style={{ backgroundColor: themeStyle.card2, borderColor: themeStyle.border }}
            />
            <button
              type="button"
              onClick={() => {
                localStorage.setItem('sn_pin', newPassInput.trim());
                setChangePassModal(false);
                showToast('পাসকোড সেভ হয়েছে!');
              }}
              className="w-full rounded-[20px] bg-[#ff9800] py-2 text-xs font-bold text-black"
            >
              Save Passcode
            </button>
          </div>
        </div>
      )}
    </div>
  );
};
