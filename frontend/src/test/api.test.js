import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import api, { normalizeApiBaseUrl, refreshClient } from '../services/api';
import checkDatabaseHealth from '../services/healthService';
import orderService from '../services/orderService';

describe('api service interceptors', () => {
    const originalLocation = window.location;

    beforeEach(() => {
        sessionStorage.clear();
        delete window.location;
        window.location = { href: 'http://localhost/' };
    });

    afterEach(() => {
        window.location = originalLocation;
        vi.restoreAllMocks();
    });

    it.each([
        ['https://sanitarywarecrm.onrender.com', 'https://sanitarywarecrm.onrender.com/api'],
        ['https://sanitarywarecrm.onrender.com/api', 'https://sanitarywarecrm.onrender.com/api'],
        ['https://sanitarywarecrm.onrender.com/', 'https://sanitarywarecrm.onrender.com/api'],
        ['https://sanitarywarecrm.onrender.com/api///', 'https://sanitarywarecrm.onrender.com/api'],
    ])('normalizes API base URL %s to %s', (value, expected) => {
        expect(normalizeApiBaseUrl(value)).toBe(expected);
    });

    it('uses /api as the default API base URL', () => {
        expect(normalizeApiBaseUrl()).toBe('/api');
        expect(normalizeApiBaseUrl('  ')).toBe('/api');
    });

    it('checks database health once through the shared client at /health', async () => {
        const getSpy = vi.spyOn(api, 'get').mockResolvedValue({
            data: { database: 'UP', status: 'UP' },
        });

        await expect(checkDatabaseHealth()).resolves.toBe(true);

        expect(api.defaults.baseURL).toMatch(/\/api$/);
        expect(api.defaults.baseURL).not.toMatch(/\/api\/api$/);
        expect(getSpy).toHaveBeenCalledTimes(1);
        expect(getSpy).toHaveBeenCalledWith('/health');
    });

    it('attaches Bearer token to request header when token exists in sessionStorage', async () => {
        sessionStorage.setItem('token', 'sample-jwt-token');

        // Extract the request interceptor handler
        const requestInterceptor = api.interceptors.request.handlers[0].fulfilled;
        const config = { headers: {} };
        const result = await requestInterceptor(config);

        expect(result.headers.Authorization).toBe('Bearer sample-jwt-token');
    });

    it('does not set Authorization header if no token in sessionStorage', async () => {
        const requestInterceptor = api.interceptors.request.handlers[0].fulfilled;
        const config = { headers: {} };
        const result = await requestInterceptor(config);

        expect(result.headers.Authorization).toBeUndefined();
    });

    it('clears sessionStorage and redirects to /login on 401 when refresh fails', async () => {
        sessionStorage.setItem('token', 'expired-token');
        sessionStorage.setItem('user', JSON.stringify({ username: 'user1' }));
        vi.spyOn(refreshClient, 'post').mockRejectedValue(new Error('Refresh expired'));

        const responseErrorInterceptor = api.interceptors.response.handlers[0].rejected;
        const error = {
            config: { url: '/orders' },
            response: { status: 401, data: { message: 'Unauthorized' } },
        };

        await expect(responseErrorInterceptor(error)).rejects.toBe(error);

        expect(refreshClient.post).toHaveBeenCalledWith('/auth/refresh', {});
        expect(sessionStorage.getItem('token')).toBeNull();
        expect(sessionStorage.getItem('user')).toBeNull();
        expect(window.location.href).toBe('/login');
    });

    it('silently refreshes access token once on 401 and replays request', async () => {
        sessionStorage.setItem('token', 'expired-token');
        const refreshSpy = vi.spyOn(refreshClient, 'post').mockResolvedValue({
            data: { token: 'rotated-access-token', username: 'admin', role: 'ADMIN' },
        });
        const originalAdapter = api.defaults.adapter;
        let replayedHeader = null;
        api.defaults.adapter = async (cfg) => {
            replayedHeader = cfg.headers.Authorization;
            return { status: 200, data: { ok: true }, headers: {}, config: cfg };
        };

        try {
            const responseErrorInterceptor = api.interceptors.response.handlers[0].rejected;
            const res = await responseErrorInterceptor({
                config: { url: '/orders', method: 'get', headers: {} },
                response: { status: 401, data: { message: 'Expired' } },
            });

            expect(refreshSpy).toHaveBeenCalledTimes(1);
            expect(sessionStorage.getItem('token')).toBe('rotated-access-token');
            expect(replayedHeader).toBe('Bearer rotated-access-token');
            expect(res.data).toEqual({ ok: true });
            expect(window.location.href).toBe('http://localhost/');
        } finally {
            api.defaults.adapter = originalAdapter;
        }
    });

    it('does not clear sessionStorage or redirect on 401 for /auth/login', async () => {
        sessionStorage.setItem('token', 'existing-token');
        const responseErrorInterceptor = api.interceptors.response.handlers[0].rejected;
        const error = {
            config: { url: '/auth/login' },
            response: { status: 401, data: { message: 'Bad credentials' } },
        };

        await expect(responseErrorInterceptor(error)).rejects.toBe(error);

        expect(sessionStorage.getItem('token')).toBe('existing-token');
        expect(window.location.href).not.toBe('/login');
    });

    it('does not clear sessionStorage or redirect on 401 for /portal/ routes', async () => {
        sessionStorage.setItem('token', 'existing-token');
        const responseErrorInterceptor = api.interceptors.response.handlers[0].rejected;
        const error = {
            config: { url: '/portal/quotations/test-token' },
            response: { status: 401, data: { message: 'Invalid token' } },
        };

        await expect(responseErrorInterceptor(error)).rejects.toBe(error);

        expect(sessionStorage.getItem('token')).toBe('existing-token');
        expect(window.location.href).not.toBe('/login');
    });

    it('parses Blob error response body into structured JSON if present', async () => {
        const responseErrorInterceptor = api.interceptors.response.handlers[0].rejected;
        const blobData = new Blob([JSON.stringify({ error: 'File too large' })], { type: 'application/json' });
        blobData.text = async () => JSON.stringify({ error: 'File too large' });
        const error = {
            config: { url: '/files/upload' },
            response: { status: 400, data: blobData },
        };

        await expect(responseErrorInterceptor(error)).rejects.toBe(error);
        expect(error.response.data).toEqual({ error: 'File too large' });
    });

    it('attaches Idempotency-Key header when creating an order with an intent key', async () => {
        const postSpy = vi.spyOn(api, 'post').mockResolvedValue({ data: { id: 99 } });

        await orderService.create({ customerId: 1, items: [] }, 'ord-idem-key-1234');
        expect(postSpy).toHaveBeenCalledWith(
            '/orders',
            { customerId: 1, items: [] },
            { headers: { 'Idempotency-Key': 'ord-idem-key-1234' } }
        );

        await orderService.create({ customerId: 1, items: [] });
        expect(postSpy).toHaveBeenLastCalledWith('/orders', { customerId: 1, items: [] }, {});
    });
});
