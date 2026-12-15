import React, { useEffect, useState } from 'react';

interface PinLockScreenProps {
  title: string;
  isSetup: boolean;
  onValidate: (code: string) => boolean;
  onSuccess: (code: string) => void;
  onCancel?: () => void;
}

export const PinLockScreen: React.FC<PinLockScreenProps> = ({
  title,
  isSetup,
  onValidate,
  onSuccess,
  onCancel,
}) => {
  const [code, setCode] = useState('');
  const [padOpen, setPadOpen] = useState(true);
  const [status, setStatus] = useState<'idle' | 'ok' | 'err'>('idle');
  const [displayTitle, setDisplayTitle] = useState(title);

  useEffect(() => {
    setDisplayTitle(title);
    setCode('');
    setStatus('idle');
  }, [title, isSetup]);

  const submitPin = (candidate: string) => {
    if (candidate.length < 4 || status !== 'idle') return;
    const ok = onValidate(candidate);
    if (ok) {
      setStatus('ok');
      setTimeout(() => onSuccess(candidate), 200);
    } else {
      setStatus('err');
      setDisplayTitle('Wrong PIN');
      setTimeout(() => {
        setStatus('idle');
        setDisplayTitle(title);
        setCode('');
      }, 380);
    }
  };

  const handleDigit = (digit: string) => {
    if (status !== 'idle' || code.length >= 4) return;
    const next = code + digit;
    setCode(next);
    if (next.length === 4 && !isSetup) {
      setTimeout(() => submitPin(next), 110);
    }
  };

  const handleDelete = () => {
    if (status !== 'idle') return;
    setCode((prev) => prev.slice(0, -1));
  };

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key >= '0' && e.key <= '9') {
        setPadOpen(true);
        handleDigit(e.key);
      } else if (e.key === 'Backspace') {
        handleDelete();
      } else if (e.key === 'Enter') {
        submitPin(code);
      } else if (e.key === 'Escape' && onCancel) {
        onCancel();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  });

  const keys = ['1', '2', '3', '4', '5', '6', '7', '8', '9', '×', '0', 'OK'];

  return (
    <div
      className="fixed inset-0 z-50 flex flex-col items-center justify-center overflow-hidden"
      style={{
        background: 'linear-gradient(180deg, #161e2e 0%, #090c13 74%)',
      }}
    >
      {onCancel && (
        <button
          type="button"
          onClick={onCancel}
          className="absolute top-6 right-6 rounded-full border border-white/20 bg-white/10 px-4 py-1.5 text-xs text-[#F3F2EE] hover:bg-white/15"
        >
          Cancel
        </button>
      )}

      <div
        className={`flex w-full max-w-[300px] flex-col items-center pb-[32vh] transition-all duration-300 ${
          status === 'ok' ? 'scale-105 opacity-0' : 'opacity-100'
        }`}
      >
        <div className="mb-4 text-center text-[20px] font-medium tracking-[0.4px] text-[#F3EBDA]">
          {displayTitle}
        </div>

        <button
          type="button"
          onClick={() => setPadOpen(true)}
          className={`flex h-[58px] w-full items-center justify-center gap-[22px] rounded-[18px] bg-[#0e1015]/45 shadow-[0_8px_24px_rgba(0,0,0,0.38),inset_0_0_12px_rgba(255,255,255,0.04)] transition-all duration-200 border ${
            status === 'ok'
              ? 'border-[#5eead4]/75 shadow-[0_0_22px_rgba(94,234,212,0.28)]'
              : status === 'err'
                ? 'animate-pin-shake border-[#f87171]/80'
                : padOpen
                  ? 'border-[#f3ebda]/45'
                  : 'border-white/16'
          }`}
        >
          {[0, 1, 2, 3].map((idx) => {
            const filled = idx < code.length;
            return (
              <span
                key={idx}
                className={`h-[13px] w-[13px] rounded-full border-[1.5px] transition-all duration-150 ${
                  filled
                    ? 'scale-125 border-[#F3EBDA] bg-[#F3EBDA]'
                    : 'border-[#F3EBDA]/60 bg-transparent'
                }`}
              />
            );
          })}
        </button>
      </div>

      <div
        className={`fixed right-0 bottom-0 left-0 flex justify-center px-6 pt-3 pb-7 transition-all duration-300 ${
          padOpen && status !== 'ok'
            ? 'translate-y-0 opacity-100'
            : 'pointer-events-none translate-y-full opacity-0'
        }`}
      >
        <div className="grid w-full max-w-[296px] grid-cols-3 justify-items-center gap-x-[22px] gap-y-[14px]">
          {keys.map((k) => {
            const isAction = k === '×' || k === 'OK';
            return (
              <button
                key={k}
                type="button"
                onClick={() => {
                  if (k === '×') handleDelete();
                  else if (k === 'OK') submitPin(code);
                  else handleDigit(k);
                }}
                className={`flex h-[64px] w-[64px] select-none items-center justify-center rounded-full border border-white/12 bg-[#0e1015]/55 shadow-[0_4px_16px_rgba(0,0,0,0.42),inset_0_0_10px_rgba(255,255,255,0.04)] transition-transform active:scale-90 active:border-[#F3EBDA]/50 ${
                  isAction
                    ? 'text-[13px] font-semibold tracking-[0.5px] text-[#F3EBDA]'
                    : 'text-[22px] font-normal text-[#F3F2EE]'
                }`}
              >
                {k}
              </button>
            );
          })}
        </div>
      </div>
    </div>
  );
};
