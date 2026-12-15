import React, { useEffect, useState } from 'react';

interface SplashScreenProps {
  onDone: () => void;
}

export const SplashScreen: React.FC<SplashScreenProps> = ({ onDone }) => {
  const [fading, setFading] = useState(false);

  useEffect(() => {
    const fadeTimer = setTimeout(() => setFading(true), 1700);
    const doneTimer = setTimeout(() => onDone(), 1960);
    return () => {
      clearTimeout(fadeTimer);
      clearTimeout(doneTimer);
    };
  }, [onDone]);

  return (
    <div
      className={`fixed inset-0 z-50 flex flex-col items-center justify-center bg-[#070A12] transition-opacity duration-250 ${
        fading ? 'opacity-0 pointer-events-none' : 'opacity-100'
      }`}
    >
      <div className="flex h-[94px] w-[94px] items-center justify-center rounded-[26px] border-2 border-[#22C55E] bg-[#0C1220] shadow-xl">
        <svg width="48" height="48" viewBox="0 0 108 108" aria-label="SmartWeb Logo">
          <path d="M0,0h108v108h-108z" fill="#0D1321" />
          <path
            d="M24,24h60c4.4,0 8,3.6 8,8v44c0,4.4 -3.6,8 -8,8H24c-4.4,0 -8,-3.6 -8,-8V32c0,-4.4 3.6,-8 8,-8z"
            fill="#1E293B"
          />
          <path d="M32,40h44v7H32zM32,53h34v7H32z" fill="#38BDF8" />
          <path d="M32,66h22v7H32zM66,60l12,7l-12,7z" fill="#FF9800" />
        </svg>
      </div>

      <h1 className="py-4 text-[23px] font-medium tracking-wide text-[#4ADE80]">SmartWeb</h1>

      <div className="relative h-[4.5px] w-[210px] overflow-hidden rounded-full bg-white/12">
        <div
          className="animate-splash-slide h-full w-[96px] rounded-full"
          style={{
            background: 'linear-gradient(90deg, #38BDF8, #22C55E, #A855F7, #F97316)',
          }}
        />
      </div>
    </div>
  );
};
