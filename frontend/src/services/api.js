import axios from 'axios';

export const normalizeApiBaseUrl = (value) => {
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

let inflightRefreshPromise = null;

export const refreshAccessToken = () => {
    if (!inflightRefreshPromise) {
        inflightRefreshPromise = refreshClient
            .post('/auth/refresh', {})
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

// Request interceptor to add auth token
api.interceptors.request.use(
    (config) => {
        const token = sessionStorage.getItem('token');
        if (token) {
            config.headers.Authorization = `Bearer ${token}`;
        }
        return config;
    },
    (error) => {
        return Promise.reject(error);
    }
);

const shouldSkipRefresh = (url = '') => (
    url.includes('/auth/login')
    || url.includes('/auth/refresh')
    || url.includes('/auth/forgot-password')
    || url.includes('/auth/reset-password')
    || url.includes('/auth/2fa/verify')
    || url.includes('/portal/')
);

// Response interceptor to refresh expired access tokens once on 401 before redirecting
api.interceptors.response.use(
    (response) => response,
    async (error) => {
        // Parse Blob error responses into structured JSON
        if (error.response?.data instanceof Blob) {
            try {
                const text = await error.response.data.text();
                error.response.data = JSON.parse(text);
            } catch (e) {
                // Keep original blob data if not valid JSON
            }
        }
        const originalConfig = error.config || {};
        const url = originalConfig.url || '';
        if (error.response?.status === 401 && !shouldSkipRefresh(url)) {
            if (!originalConfig._retry) {
                originalConfig._retry = true;
                try {
                    const newToken = await refreshAccessToken();
                    originalConfig.headers = {
                        ...(originalConfig.headers || {}),
                        Authorization: `Bearer ${newToken}`,
                    };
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
