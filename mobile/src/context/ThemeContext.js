import React, { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import AsyncStorage from '@react-native-async-storage/async-storage';
import { getThemeColors } from '../theme/tokens';

export const THEME_STORAGE_KEY = '@crm_theme_mode';

const ThemeContext = createContext({
  mode: 'light',
  isDark: false,
  colors: getThemeColors('light'),
  toggleTheme: () => {},
  setThemeMode: () => {}
});

export const ThemeProvider = ({ children }) => {
  const [mode, setMode] = useState('light');

  useEffect(() => {
    let active = true;
    AsyncStorage.getItem(THEME_STORAGE_KEY)
      .then((stored) => {
        if (active && (stored === 'light' || stored === 'dark')) {
          setMode(stored);
        }
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, []);

  const setThemeMode = useCallback((nextMode) => {
    const resolved = nextMode === 'dark' ? 'dark' : 'light';
    setMode(resolved);
    AsyncStorage.setItem(THEME_STORAGE_KEY, resolved).catch(() => {});
  }, []);

  const toggleTheme = useCallback(() => {
    setMode((curr) => {
      const next = curr === 'dark' ? 'light' : 'dark';
      AsyncStorage.setItem(THEME_STORAGE_KEY, next).catch(() => {});
      return next;
    });
  }, []);

  const value = useMemo(
    () => ({
      mode,
      isDark: mode === 'dark',
      colors: getThemeColors(mode),
      toggleTheme,
      setThemeMode
    }),
    [mode, toggleTheme, setThemeMode]
  );

  return <ThemeContext.Provider value={value}>{children}</ThemeContext.Provider>;
};

export const useTheme = () => useContext(ThemeContext);
