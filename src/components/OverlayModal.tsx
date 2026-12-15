import React from 'react';

interface OverlayModalProps {
  visible: boolean;
  word: string;
  successful: boolean;
}

export const OverlayModal: React.FC<OverlayModalProps> = ({ visible, word, successful }) => {
  if (!visible) return null;

  return (
    <div className="fixed inset-0 z-[70] flex flex-col items-center justify-center bg-[#090D16]/95 backdrop-blur-sm">
      <div className="mb-[18px] flex items-center justify-center">
        {successful ? (
          <span className="text-[26px] font-medium text-[#22C55E]">Successful</span>
        ) : (
          <span className="text-[26px] font-medium tracking-wide text-[#F4F6FB]">{word}</span>
        )}
      </div>

      <div className="relative h-[4.5px] w-[225px] overflow-hidden rounded-full bg-white/12">
        {successful ? (
          <div className="h-full w-full rounded-full bg-[#22C55E]" />
        ) : (
          <div
            className="animate-overlay-bar h-full w-[102px] rounded-full"
            style={{
              background: 'linear-gradient(90deg, #38BDF8, #22C55E, #A855F7, #F97316)',
            }}
          />
        )}
      </div>
    </div>
  );
};
