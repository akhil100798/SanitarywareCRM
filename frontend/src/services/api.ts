import axios, { type InternalAxiosRequestConfig } from 'axios';
import type { AuthUserSession } from '../types/dto';

interface RetryableRequestConfig extends InternalAxiosRequestConfig {
    _retry?: boolean;
}

export const normalizeApiBaseUrl = (value?: string): string => {
    const trimmedValue = typeof value === 'string' ? value.trim() : '';
    if (!trimmedValue) return '/api';

    const withoutTrailingSlashes = trimmedValue.replace(/\/+$/, '');
    return withoutTrailingSlashes.endsWith('/api')
        ? withoutTrailingSlashes
        : `${withoutTrailingSlashes}/api`;
};

const API_BASE_URL = normalizeApiBaseUrl(
    import.meta.env.VITE_API_URL?.trim() || import.meta.env.VITE_API_BASE_URL
);

const api = axios.create({
    baseURL: API_BASE_URL,
    timeout: 30000,
    withCredentials: true,
    headers: {
        'Content-Type': 'application/json',
    },
});

export const refreshClient = axios.create({
    baseURL: API_BASE_URL,
    timeout: 30000,
    withCredentials: true,
    headers: {
        'Content-Type': 'application/json',
    },
});

let inflightRefreshPromise: Promise<string> | null = null;

export const refreshAccessToken = (): Promise<string> => {
    if (!inflightRefreshPromise) {
        inflightRefreshPromise = refreshClient
            .post<AuthUserSession>('/auth/refresh', {})
            .then((res) => {
                const nextToken = res?.data?.token;
                if (!nextToken) {
                    throw new Error('Refresh response missing token');
                }
                sessionStorage.setItem('token', nextToken);
                if (res.data) {
                    const { token: _t, refreshToken: _rt, ...safeUser } = res.data;
                    if (safeUser.username) {
                        sessionStorage.setItem('user', JSON.stringify(safeUser));
                    }
                }
                return nextToken;
            })
            .finally(() => {
                inflightRefreshPromise = null;
            });
    }
    return inflightRefreshPromise;
};

api.interceptors.request.use(
    (config) => {
        const token = sessionStorage.getItem('token');
        if (token) {
            config.headers.Authorization = `Bearer ${token}`;
        }
        return config;
    },
    (error) => Promise.reject(error)
);

const shouldSkipRefresh = (url = ''): boolean => (
    url.includes('/auth/login')
    || url.includes('/auth/refresh')
    || url.includes('/auth/forgot-password')
    || url.includes('/auth/reset-password')
    || url.includes('/auth/2fa/verify')
    || url.includes('/portal/')
);

api.interceptors.response.use(
    (response) => response,
    async (error) => {
        if (error.response?.data instanceof Blob) {
            try {
                const text = await error.response.data.text();
                error.response.data = JSON.parse(text);
            } catch {
                // Keep original blob data if not valid JSON
            }
        }
        const originalConfig = (error.config || {}) as RetryableRequestConfig;
        const url = originalConfig.url || '';
        if (error.response?.status === 401 && !shouldSkipRefresh(url)) {
            if (!originalConfig._retry) {
                originalConfig._retry = true;
                try {
                    const newToken = await refreshAccessToken();
                    originalConfig.headers = axios.AxiosHeaders.from({
                        ...(originalConfig.headers || {}),
                        Authorization: `Bearer ${newToken}`,
                    });
                    return api(originalConfig);
                } catch {
                    // Refresh failed or no valid cookie; fall through to clear session
                }
            }
            sessionStorage.removeItem('token');
            sessionStorage.removeItem('user');
            window.location.href = '/login';
        }
        return Promise.reject(error);
    }
);

export default api;
