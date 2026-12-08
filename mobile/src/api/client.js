import axios from 'axios';
import { API_BASE_URL } from './config.js';
import { sessionStorage } from './storage.js';

const shouldSkipRefresh = (url = '') => (
  url.includes('/auth/login')
  || url.includes('/auth/refresh')
  || url.includes('/auth/forgot-password')
  || url.includes('/auth/reset-password')
  || url.includes('/auth/2fa/verify')
);

const TRANSIENT_STATUS_CODES = new Set([502, 503, 504]);

const isTransientGetRetryable = (error, config) => {
  const method = (config?.method || 'get').toLowerCase();
  if (method !== 'get' || config?._networkRetry || shouldSkipRefresh(config?.url || '')) {
    return false;
  }
  if (!error?.response) {
    return error?.message === 'Network Error'
      || error?.code === 'ECONNABORTED'
      || error?.code === 'ETIMEDOUT'
      || /timeout/i.test(error?.message || '');
  }
  return TRANSIENT_STATUS_CODES.has(error.response.status);
};

export const createApiClient = (
  baseURL = API_BASE_URL,
  storage = sessionStorage,
  refreshClientOverride = null,
  retryDelayMs = 800
) => {
  const instance = axios.create({
    baseURL,
    timeout: 60000,
    headers: {
      'Content-Type': 'application/json',
      'X-Client-Platform': 'mobile'
    }
  });

  const refreshClient = refreshClientOverride || axios.create({
    baseURL,
    timeout: 60000,
    headers: {
      'Content-Type': 'application/json',
      'X-Client-Platform': 'mobile'
    }
  });
  instance.refreshClient = refreshClient;

  let inflightRefreshPromise = null;

  const refreshAccessToken = async () => {
    if (!inflightRefreshPromise) {
      inflightRefreshPromise = (async () => {
        const currentRefreshToken = typeof storage.getRefreshToken === 'function'
          ? await storage.getRefreshToken()
          : null;
        if (!currentRefreshToken) {
          throw new Error('Missing mobile refresh token');
        }
        const response = await refreshClient.post('/auth/refresh', { refreshToken: currentRefreshToken });
        const nextToken = response?.data?.token;
        if (!nextToken) {
          throw new Error('Refresh response missing token');
        }
        await storage.setToken?.(nextToken);
        if (response.data.refreshToken) {
          await storage.setRefreshToken?.(response.data.refreshToken);
        }
        return nextToken;
      })().finally(() => {
        inflightRefreshPromise = null;
      });
    }
    return inflightRefreshPromise;
  };

  instance.interceptors.request.use(async (config) => {
    const token = await storage.getToken();
    if (token) {
      config.headers.Authorization = `Bearer ${token}`;
    }
    if (config.data instanceof FormData) {
      delete config.headers['Content-Type'];
      config.timeout = 180000;
    }
    return config;
  });

  instance.interceptors.response.use((response) => response, async (error) => {
    const originalConfig = error.config || {};
    const url = originalConfig.url || '';
    if (error.response?.status === 401 && url !== '/auth/login') {
      if (!shouldSkipRefresh(url) && !originalConfig._retry && typeof storage.getRefreshToken === 'function') {
        originalConfig._retry = true;
        try {
          const nextToken = await refreshAccessToken();
          originalConfig.headers = {
            ...(originalConfig.headers || {}),
            Authorization: `Bearer ${nextToken}`
          };
          return instance(originalConfig);
        } catch {
          // Refresh failed or unavailable; fall through to revoke/clear session.
        }
      }
      const authorization = originalConfig.headers?.Authorization;
      if (typeof authorization === 'string' && authorization.startsWith('Bearer ')) {
        await storage.rejectToken(authorization.slice(7));
      }
    }
    if (isTransientGetRetryable(error, originalConfig)) {
      originalConfig._networkRetry = true;
      if (retryDelayMs > 0) {
        await new Promise((resolve) => setTimeout(resolve, retryDelayMs));
      }
      return instance(originalConfig);
    }
    return Promise.reject(error);
  });

  return instance;
};

export const api = createApiClient();

export const getErrorMessage = (error) => {
  if (error.response?.data?.message) {
    return error.response.data.message;
  }
  if (error.message === 'Network Error') {
    return 'Cannot reach the CRM server. Check the mobile API URL and backend status.';
  }
  if (error.code === 'ECONNABORTED' || error.code === 'ETIMEDOUT') {
    return 'Server took too long to respond (it may be waking up). Please retry.';
  }
  if (TRANSIENT_STATUS_CODES.has(error.response?.status)) {
    return 'CRM server is starting up or temporarily unavailable. Please retry in a few seconds.';
  }
  return error.message || 'Something went wrong';
};
