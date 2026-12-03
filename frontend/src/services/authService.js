import api from './api';

const authChannel = typeof BroadcastChannel === 'undefined'
    ? null
    : new BroadcastChannel('sanitaryware-crm-auth');

const LOGIN_TIMEOUT_MS = 65000;
const COLD_START_NOTICE_DELAY_MS = 5000;

const clearSession = () => {
    sessionStorage.removeItem('token');
    sessionStorage.removeItem('user');
};

const withoutToken = (user) => {
    if (!user || typeof user !== 'object') return user;
    const { token: _token, refreshToken: _refreshToken, challengeToken: _challengeToken, ...safeUser } = user;
    return safeUser;
};

const isTransientTimeoutOrNetworkError = (error) => (
    error?.code === 'ECONNABORTED'
    || error?.code === 'ERR_NETWORK'
    || (!error?.response && Boolean(error?.request))
);

const persistAuthenticatedSession = (payload) => {
    if (payload?.token) {
        sessionStorage.setItem('token', payload.token);
        sessionStorage.setItem('user', JSON.stringify(withoutToken(payload)));
    }
    return withoutToken(payload);
};

export const authService = {
    login: async (username, password, options = {}) => {
        const { totpCode, onSlowWakeup } = options;
        let wakeupTimer = null;
        if (typeof onSlowWakeup === 'function') {
            wakeupTimer = setTimeout(() => onSlowWakeup(true), COLD_START_NOTICE_DELAY_MS);
        }

        const payload = totpCode ? { username, password, totpCode } : { username, password };
        const postLogin = () => api.post('/auth/login', payload, { timeout: LOGIN_TIMEOUT_MS });

        try {
            let response;
            try {
                response = await postLogin();
            } catch (firstError) {
                if (isTransientTimeoutOrNetworkError(firstError)) {
                    onSlowWakeup?.(true);
                    response = await postLogin();
                } else {
                    throw firstError;
                }
            }

            if (response.data?.requiresTwoFactor) {
                return response.data;
            }
            return persistAuthenticatedSession(response.data);
        } finally {
            if (wakeupTimer) clearTimeout(wakeupTimer);
        }
    },

    verifyTwoFactor: async (challengeToken, code) => {
        const response = await api.post('/auth/2fa/verify', { challengeToken, code });
        return persistAuthenticatedSession(response.data);
    },

    setupTwoFactor: async () => {
        const response = await api.post('/auth/2fa/setup');
        return response.data;
    },

    enableTwoFactor: async (code) => {
        const response = await api.post('/auth/2fa/enable', { code });
        return response.data;
    },

    disableTwoFactor: async (code) => {
        const response = await api.post('/auth/2fa/disable', { code });
        return response.data;
    },

    requestPasswordReset: async (email) => {
        const response = await api.post('/auth/forgot-password', { email });
        return response.data;
    },

    resetPassword: async (token, newPassword) => {
        const response = await api.post('/auth/reset-password', { token, newPassword });
        return response.data;
    },

    register: async (userData) => {
        const response = await api.post('/auth/register', userData);
        return response.data;
    },

    logout: async () => {
        try {
            await api.post('/auth/logout');
        } catch (error) {
            // Silently ignore server error so client logout always succeeds
        } finally {
            clearSession();
            authChannel?.postMessage({ type: 'LOGOUT' });
        }
    },

    getCurrentUser: () => {
        const userStr = sessionStorage.getItem('user');
        if (!userStr) return null;

        const user = JSON.parse(userStr);
        const safeUser = withoutToken(user);
        if (user?.token) {
            sessionStorage.setItem('user', JSON.stringify(safeUser));
        }
        return safeUser;
    },

    isAuthenticated: () => {
        return !!sessionStorage.getItem('token');
    },

    onLogout: (callback) => {
        if (!authChannel) return () => {};
        const listener = (event) => {
            if (event.data?.type === 'LOGOUT') {
                clearSession();
                callback();
            }
        };
        authChannel.addEventListener('message', listener);
        return () => authChannel.removeEventListener('message', listener);
    },

    updateProfile: async (data) => {
        const response = await api.put('/auth/profile', data);
        if (response.data) {
            const currentUser = JSON.parse(sessionStorage.getItem('user'));
            const updatedUser = withoutToken({ ...currentUser, ...response.data });
            sessionStorage.setItem('user', JSON.stringify(updatedUser));
        }
        return response;
    },
};
