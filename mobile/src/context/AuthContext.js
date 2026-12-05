import React, { createContext, useContext, useEffect, useMemo, useState } from 'react';
import { authService } from '../api/services';
import { sessionStorage } from '../api/storage';

const AuthContext = createContext(null);

export const withStoreContext = (user, previousUser = null) => ({
  ...previousUser,
  ...user,
  storeId: user?.storeId ?? previousUser?.storeId ?? null,
  storeName: user?.storeName ?? previousUser?.storeName ?? null
});

export const AuthProvider = ({ children }) => {
  const [user, setUser] = useState(null);
  const [bootstrapping, setBootstrapping] = useState(true);

  useEffect(() => sessionStorage.subscribeRejected(() => setUser(null)), []);

  useEffect(() => {
    let active = true;

    const restoreSession = async () => {
      try {
        const storedUser = await authService.getStoredUser();
        if (!storedUser) {
          return null;
        }

        try {
          return withStoreContext(await authService.getCurrentUser(), storedUser);
        } catch (error) {
          if (error.response?.status === 401) {
            await authService.clearSession();
            return null;
          }
          return storedUser;
        }
      } catch {
        await authService.clearSession();
        return null;
      }
    };

    restoreSession()
      .catch(() => null)
      .then((restoredUser) => {
        if (active) {
          setUser(restoredUser);
        }
      })
      .finally(() => {
        if (active) {
          setBootstrapping(false);
        }
      });

    return () => {
      active = false;
    };
  }, []);

  const value = useMemo(
    () => ({
      user,
      bootstrapping,
      isAuthenticated: !!user,
      async login(username, password, options) {
        const result = await authService.login(username, password, options);
        if (result?.requiresTwoFactor) {
          return result;
        }
        const userWithStore = withStoreContext(result, user);
        setUser(userWithStore);
        return userWithStore;
      },
      async verifyTwoFactor(challengeToken, code) {
        const loggedInUser = await authService.verifyTwoFactor(challengeToken, code);
        const userWithStore = withStoreContext(loggedInUser, user);
        setUser(userWithStore);
        return userWithStore;
      },
      async logout() {
        try {
          await authService.logout();
        } catch {
          // A failed server logout must not trap the user in a stale local session.
        } finally {
          setUser(null);
        }
      }
    }),
    [bootstrapping, user]
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
};

export const useAuth = () => {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used within AuthProvider');
  }
  return context;
};
