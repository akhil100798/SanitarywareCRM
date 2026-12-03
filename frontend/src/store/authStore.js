import { create } from 'zustand';
import { authService } from '../services/authService';

export const useAuthStore = create((set) => ({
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

    setUser: (user) => set({ user, isAuthenticated: !!user }),
}));

authService.onLogout(() => useAuthStore.setState({ user: null, isAuthenticated: false }));
