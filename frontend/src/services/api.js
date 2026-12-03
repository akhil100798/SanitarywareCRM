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
    headers: {
        'Content-Type': 'application/json',
    },
});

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

// Response interceptor to handle errors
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
        const url = error.config?.url || '';
        if (error.response?.status === 401 && !url.includes('/auth/login') && !url.includes('/portal/')) {
            sessionStorage.removeItem('token');
            sessionStorage.removeItem('user');
            window.location.href = '/login';
        }
        return Promise.reject(error);
    }
);

export default api;
