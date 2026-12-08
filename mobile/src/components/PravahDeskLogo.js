import React from 'react';
import Svg, { Defs, G, LinearGradient, Path, Rect, Stop } from 'react-native-svg';

/**
 * Vector monogram matching the PravahDesk SVG Brand Kit (interconnected "pd" loop).
 */
const PravahDeskLogo = ({ size = 40, badge = true }) => (
  <Svg width={size} height={size} viewBox="0 0 120 120" accessibilityLabel="PravahDesk Logo">
    <Defs>
      <LinearGradient id="pdBg" x1="0%" y1="0%" x2="100%" y2="100%">
        <Stop offset="0%" stopColor="#1E293B" />
        <Stop offset="100%" stopColor="#0F172A" />
      </LinearGradient>
      <LinearGradient id="pdGradP" x1="20%" y1="15%" x2="85%" y2="85%">
        <Stop offset="0%" stopColor="#0D9488" />
        <Stop offset="100%" stopColor="#2DD4BF" />
      </LinearGradient>
      <LinearGradient id="pdGradD" x1="85%" y1="15%" x2="15%" y2="85%">
        <Stop offset="0%" stopColor="#2DD4BF" />
        <Stop offset="55%" stopColor="#0D9488" />
        <Stop offset="100%" stopColor="#0F766E" />
      </LinearGradient>
    </Defs>
    {badge ? <Rect width="120" height="120" rx="26" fill="url(#pdBg)" /> : null}
    <G transform={badge ? 'translate(6, 6) scale(0.9)' : undefined}>
      <Path
        d="M 26.00 90.00 L 26.00 53.00 A 21.00 21.00 0 1 1 68.00 53.00 A 21.00 21.00 0 1 1 26.00 53.00"
        fill="none"
        stroke="url(#pdGradP)"
        strokeWidth="11.5"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
      <Path
        d="M 94.00 30.00 L 94.00 67.00 A 21.00 21.00 0 1 1 52.00 67.00 A 21.00 21.00 0 1 1 94.00 67.00"
        fill="none"
        stroke="url(#pdGradD)"
        strokeWidth="11.5"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
      <Path
        d="M 59.79 83.33 A 21.00 21.00 0 0 1 52.92 60.87"
        fill="none"
        stroke="url(#pdGradD)"
        strokeWidth="11.5"
        strokeLinecap="butt"
      />
      <Path
        d="M 60.21 36.67 A 21.00 21.00 0 0 1 67.08 59.13"
        fill="none"
        stroke="url(#pdGradP)"
        strokeWidth="11.5"
        strokeLinecap="butt"
      />
    </G>
  </Svg>
);

export default PravahDeskLogo;
