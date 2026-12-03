import { describe, it, expect, vi, beforeEach } from 'vitest';
import * as Sentry from '@sentry/react';
import {
    initFrontendSentry,
    scrubPiiEvent,
    scrubPiiBreadcrumb,
} from '../utils/sentry';

vi.mock('@sentry/react', () => ({
    init: vi.fn(),
    captureException: vi.fn(),
}));

describe('Frontend Sentry integration & PII scrubbing', () => {
    beforeEach(() => {
        vi.clearAllMocks();
    });

    it('stays disabled when VITE_SENTRY_DSN is blank', () => {
        expect(initFrontendSentry('')).toBe(false);
        expect(initFrontendSentry('   ')).toBe(false);
        expect(Sentry.init).not.toHaveBeenCalled();
    });

    it('initializes with release tag and PII disabled when DSN is configured', () => {
        const result = initFrontendSentry('https://public@example.ingest.sentry.io/1', 'sanitaryware-crm-web@2.0.0', 'production');

        expect(result).toBe(true);
        expect(Sentry.init).toHaveBeenCalledWith(expect.objectContaining({
            dsn: 'https://public@example.ingest.sentry.io/1',
            release: 'sanitaryware-crm-web@2.0.0',
            environment: 'production',
            sendDefaultPii: false,
            beforeSend: scrubPiiEvent,
            beforeBreadcrumb: scrubPiiBreadcrumb,
        }));
    });

    it('scrubs JWTs, passwords, cookies, user identity, and phone numbers from events and breadcrumbs', () => {
        const scrubbed = scrubPiiEvent({
            user: { email: 'admin@store.com', ip_address: '1.2.3.4' },
            message: 'Request failed for +919876543210 with Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig',
            request: {
                cookies: 'crm_refresh_token=xyz',
                data: { password: 'secret' },
                headers: {
                    Authorization: 'Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig',
                    'X-Request-Id': 'req-42',
                },
            },
            exception: {
                values: [{ value: 'Contact 9876543210 failed' }],
            },
            extra: {
                password: 'raw-password',
                refreshToken: 'ref-123',
                page: '/orders',
            },
        });

        expect(scrubbed.user).toBeUndefined();
        expect(scrubbed.request.cookies).toBeUndefined();
        expect(scrubbed.request.data).toBeUndefined();
        expect(scrubbed.request.headers.Authorization).toBe('[REDACTED]');
        expect(scrubbed.request.headers['X-Request-Id']).toBe('req-42');
        expect(scrubbed.message).not.toContain('9876543210');
        expect(scrubbed.message).not.toContain('eyJhbGciOiJIUzI1NiJ9');
        expect(scrubbed.exception.values[0].value).not.toContain('9876543210');
        expect(scrubbed.extra.password).toBe('[REDACTED]');
        expect(scrubbed.extra.refreshToken).toBe('[REDACTED]');
        expect(scrubbed.extra.page).toBe('/orders');

        const crumb = scrubPiiBreadcrumb({
            message: 'Called /api/customers/+919876543210',
            data: { token: 'jwt-val', method: 'GET' },
        });
        expect(crumb.message).not.toContain('9876543210');
        expect(crumb.data.token).toBe('[REDACTED]');
        expect(crumb.data.method).toBe('GET');
    });
});
