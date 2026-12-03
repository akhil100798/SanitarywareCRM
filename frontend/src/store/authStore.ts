import { create } from 'zustand';
import { authService, type LoginOptions } from '../services/authService';
import type { AuthUserSession } from '../types/dto';

export interface AuthState {
    user: AuthUserSession | null;
    isAuthenticated: boolean;
    login: (username: string, password: string, options?: LoginOptions) => Promise<AuthUserSession | null>;
    verifyTwoFactor: (challengeToken: string, code: string) => Promise<AuthUserSession | null>;
    logout: () => Promise<void>;
    setUser: (user: AuthUserSession | null) => void;
}

export const useAuthStore = create<AuthState>((set) => ({
    user: authService.getCurrentUser(),
    isAuthenticated: authService.isAuthenticated(),

    login: async (username, password, options) => {
        const data = options
            ? await authService.login(username, password, options)
            : await authService.login(username, password);
        if (data?.requiresTwoFactor) {
            return data;
        }
        set({ user: data, isAuthenticated: true });
        return data;
    },

    verifyTwoFactor: async (challengeToken, code) => {
        const data = await authService.verifyTwoFactor(challengeToken, code);
        set({ user: data, isAuthenticated: true });
        return data;
    },

    logout: async () => {
        await authService.logout();
        set({ user: null, isAuthenticated: false });
    },

    setUser: (user) => set({ user, isAuthenticated: Boolean(user) }),
}));

authService.onLogout(() => useAuthStore.setState({ user: null, isAuthenticated: false }));
