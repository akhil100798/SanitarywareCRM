import api from './api';
import type {
    AuthUserSession,
    LoginRequestDTO,
    MessageResponseDTO,
    RegisterRequestDTO,
    TotpSetupResponseDTO,
    UpdateProfileRequestDTO,
} from '../types/dto';

export interface LoginOptions {
    totpCode?: string;
    onSlowWakeup?: (wakingUp: boolean) => void;
}

const authChannel = typeof BroadcastChannel === 'undefined'
    ? null
    : new BroadcastChannel('sanitaryware-crm-auth');

const LOGIN_TIMEOUT_MS = 65000;
const COLD_START_NOTICE_DELAY_MS = 5000;

const clearSession = (): void => {
    sessionStorage.removeItem('token');
    sessionStorage.removeItem('user');
    try {
        for (let i = sessionStorage.length - 1; i >= 0; i -= 1) {
            const key = sessionStorage.key(i);
            if (key && key.startsWith('crm-payment-intent:')) {
                sessionStorage.removeItem(key);
            }
        }
    } catch {
        // Ignore storage cleanup errors in restricted environments
    }
};

const withoutToken = (user: AuthUserSession | null | undefined): AuthUserSession | null => {
    if (!user || typeof user !== 'object') return user ?? null;
    const { token: _token, refreshToken: _refreshToken, challengeToken: _challengeToken, ...safeUser } = user;
    return safeUser;
};

interface AxiosLikeError {
    code?: string;
    response?: unknown;
    request?: unknown;
}

const isTransientTimeoutOrNetworkError = (error: unknown): boolean => {
    const err = error as AxiosLikeError | undefined;
    return (
        err?.code === 'ECONNABORTED'
        || err?.code === 'ERR_NETWORK'
        || (!err?.response && Boolean(err?.request))
    );
};

const persistAuthenticatedSession = (payload: AuthUserSession): AuthUserSession | null => {
    if (payload?.token) {
        sessionStorage.setItem('token', payload.token);
        sessionStorage.setItem('user', JSON.stringify(withoutToken(payload)));
    }
    return withoutToken(payload);
};

export const authService = {
    login: async (
        username: string,
        password: string,
        options: LoginOptions = {}
    ): Promise<AuthUserSession | null> => {
        const { totpCode, onSlowWakeup } = options;
        let wakeupTimer: ReturnType<typeof setTimeout> | null = null;
        if (typeof onSlowWakeup === 'function') {
            wakeupTimer = setTimeout(() => onSlowWakeup(true), COLD_START_NOTICE_DELAY_MS);
        }

        const payload: LoginRequestDTO = totpCode
            ? { username, password, totpCode }
            : { username, password };
        const postLogin = () => api.post<AuthUserSession>('/auth/login', payload, { timeout: LOGIN_TIMEOUT_MS });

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

    verifyTwoFactor: async (challengeToken: string, code: string): Promise<AuthUserSession | null> => {
        const response = await api.post<AuthUserSession>('/auth/2fa/verify', { challengeToken, code });
        return persistAuthenticatedSession(response.data);
    },

    setupTwoFactor: async (): Promise<TotpSetupResponseDTO> => {
        const response = await api.post<TotpSetupResponseDTO>('/auth/2fa/setup');
        return response.data;
    },

    enableTwoFactor: async (code: string): Promise<MessageResponseDTO> => {
        const response = await api.post<MessageResponseDTO>('/auth/2fa/enable', { code });
        return response.data;
    },

    disableTwoFactor: async (code: string): Promise<MessageResponseDTO> => {
        const response = await api.post<MessageResponseDTO>('/auth/2fa/disable', { code });
        return response.data;
    },

    requestPasswordReset: async (email: string): Promise<MessageResponseDTO> => {
        const response = await api.post<MessageResponseDTO>('/auth/forgot-password', { email });
        return response.data;
    },

    resetPassword: async (token: string, newPassword: string): Promise<MessageResponseDTO> => {
        const response = await api.post<MessageResponseDTO>('/auth/reset-password', { token, newPassword });
        return response.data;
    },

    register: async (userData: RegisterRequestDTO): Promise<AuthUserSession> => {
        const response = await api.post<AuthUserSession>('/auth/register', userData);
        return response.data;
    },

    logout: async (): Promise<void> => {
        try {
            await api.post('/auth/logout');
        } catch {
            // Silently ignore server error so client logout always succeeds
        } finally {
            clearSession();
            authChannel?.postMessage({ type: 'LOGOUT' });
        }
    },

    getCurrentUser: (): AuthUserSession | null => {
        const userStr = sessionStorage.getItem('user');
        if (!userStr) return null;

        try {
            const user = JSON.parse(userStr) as AuthUserSession;
            const safeUser = withoutToken(user);
            if (user?.token) {
                sessionStorage.setItem('user', JSON.stringify(safeUser));
            }
            return safeUser;
        } catch {
            clearSession();
            return null;
        }
    },

    isAuthenticated: (): boolean => !!sessionStorage.getItem('token'),

    onLogout: (callback: () => void): (() => void) => {
        if (!authChannel) return () => {};
        const listener = (event: MessageEvent<{ type?: string }>) => {
            if (event.data?.type === 'LOGOUT') {
                clearSession();
                callback();
            }
        };
        authChannel.addEventListener('message', listener);
        return () => authChannel.removeEventListener('message', listener);
    },

    updateProfile: async (data: UpdateProfileRequestDTO) => {
        const response = await api.put<AuthUserSession>('/auth/profile', data);
        if (response.data) {
            const rawCurrent = sessionStorage.getItem('user');
            const currentUser = rawCurrent ? (JSON.parse(rawCurrent) as AuthUserSession) : {};
            const updatedUser = withoutToken({ ...currentUser, ...response.data } as AuthUserSession);
            sessionStorage.setItem('user', JSON.stringify(updatedUser));
        }
        return response;
    },
};

export default authService;
