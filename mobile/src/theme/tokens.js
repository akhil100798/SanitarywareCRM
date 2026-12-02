/**
 * Swiss Ceramic Institutional Design System Tokens (v2)
 * Supports Light (Alabaster & Pure Ceramic) and Dark (Obsidian Slate & Ceramic Teal) themes.
 */

export const lightPalette = {
  mode: 'light',
  primary: '#0F766E', // Architectural Teal
  primaryAccent: '#0D9488',
  primaryDark: '#115E59',
  primarySubtle: '#F0FDFA', // Primary Soft
  primaryBorder: '#99F6E4',
  accent: '#0D9488',
  danger: '#DC2626', // Semantic Crimson
  dangerBg: '#FEF2F2',
  dangerBorder: '#FECACA',
  warning: '#D97706', // Semantic Amber
  warningBg: '#FFFBEB',
  warningBorder: '#FDE68A',
  success: '#059669', // Semantic Emerald
  successBg: '#ECFDF5',
  successBorder: '#A7F3D0',
  info: '#0F766E',
  infoBg: '#F0FDFA',
  infoBorder: '#99F6E4',
  neutral: '#475569',
  neutralBg: '#F1F5F9',
  neutralBorder: '#CBD5E1',
  background: '#F8FAFC', // Alabaster Canvas
  canvas: '#F8FAFC',
  surface: '#FFFFFF', // Pure Ceramic
  surfaceElevated: '#FFFFFF',
  card: '#FFFFFF',
  text: '#0F172A', // Deep Ink
  textSecondary: '#475569',
  muted: '#64748B', // Muted Slate
  border: '#E2E8F0', // Hairline Border
  borderLight: '#F1F5F9',
  overlay: 'rgba(15, 23, 42, 0.55)',
  white: '#FFFFFF',
  onPrimary: '#FFFFFF',
  tabBarBg: '#FFFFFF',
  tabBarBorder: '#E2E8F0'
};

export const darkPalette = {
  mode: 'dark',
  primary: '#14B8A6', // Luminous Ceramic Teal
  primaryAccent: '#2DD4BF',
  primaryDark: '#0F766E',
  primarySubtle: '#0D2E2B',
  primaryBorder: '#115E59',
  accent: '#14B8A6',
  danger: '#F87171',
  dangerBg: '#3B1219',
  dangerBorder: '#7F1D1D',
  warning: '#FBBF24',
  warningBg: '#3A250B',
  warningBorder: '#78350F',
  success: '#34D399',
  successBg: '#0B2E24',
  successBorder: '#065F46',
  info: '#2DD4BF',
  infoBg: '#0D2E2B',
  infoBorder: '#115E59',
  neutral: '#CBD5E1',
  neutralBg: '#1E293B',
  neutralBorder: '#334155',
  background: '#0B1120', // Deep Obsidian Canvas
  canvas: '#0B1120',
  surface: '#131C31', // Architectural Slate Surface
  surfaceElevated: '#1A2640',
  card: '#131C31',
  text: '#F8FAFC',
  textSecondary: '#CBD5E1',
  muted: '#94A3B8',
  border: '#1E293B',
  borderLight: '#1E293B',
  overlay: 'rgba(2, 6, 23, 0.78)',
  white: '#FFFFFF',
  onPrimary: '#042F2E',
  tabBarBg: '#131C31',
  tabBarBorder: '#1E293B'
};

export const palettes = {
  light: lightPalette,
  dark: darkPalette
};

export const getThemeColors = (mode = 'light') =>
  mode === 'dark' ? darkPalette : lightPalette;

export const spacing = {
  xxs: 2,
  xs: 4,
  sm: 8,
  md: 12,
  lg: 16,
  xl: 20,
  xxl: 24,
  xxxl: 32
};

export const radii = {
  xs: 4,
  sm: 6,
  md: 8,
  lg: 12,
  xl: 16,
  full: 9999
};

export const borders = {
  hairline: 1,
  medium: 1.5,
  focused: 2
};

// Pure platform-safe font stacks (loaded without crashing Expo if custom fonts are absent)
export const fontFamilies = {
  uiSans: 'System',
  displaySans: 'System',
  mono: 'monospace'
};

export const typography = {
  screenTitle: {
    fontSize: 22,
    fontWeight: '900',
    letterSpacing: -0.4
  },
  headerTitle: {
    fontSize: 18,
    fontWeight: '800',
    letterSpacing: -0.2
  },
  sectionTitle: {
    fontSize: 16,
    fontWeight: '800',
    letterSpacing: -0.2
  },
  cardTitle: {
    fontSize: 15,
    fontWeight: '800'
  },
  body: {
    fontSize: 14,
    fontWeight: '400'
  },
  bodyBold: {
    fontSize: 14,
    fontWeight: '700'
  },
  caption: {
    fontSize: 12,
    fontWeight: '500'
  },
  mono: {
    fontFamily: fontFamilies.mono,
    fontVariant: ['tabular-nums']
  },
  tabularNumber: {
    fontVariant: ['tabular-nums']
  },
  kpiNumber: {
    fontSize: 22,
    fontWeight: '900',
    letterSpacing: -0.5,
    fontVariant: ['tabular-nums']
  },
  kpiLabel: {
    fontSize: 11,
    fontWeight: '700',
    textTransform: 'uppercase',
    letterSpacing: 0.6
  }
};
