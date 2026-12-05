import { afterEach, describe, expect, it, vi } from 'vitest';
import { resolveMediaUrl } from './resolveMediaUrl';

describe('resolveMediaUrl', () => {
    afterEach(() => {
        vi.unstubAllEnvs();
    });

    it.each([
        ['https://api.example.com', 'https://api.example.com/api/files/image.jpg'],
        ['https://api.example.com/api/', 'https://api.example.com/api/files/image.jpg'],
    ])('prefixes API-relative paths using backend origin %s', (baseUrl, expected) => {
        vi.stubEnv('VITE_API_BASE_URL', baseUrl);
        expect(resolveMediaUrl('/api/files/image.jpg')).toBe(expected);
    });

    it.each([
        'https://cdn.example.com/image.jpg',
        'http://cdn.example.com/image.jpg',
        'blob:https://app.example.com/id',
        'data:image/png;base64,abc',
    ])('leaves absolute media URL unchanged: %s', (url) => {
        vi.stubEnv('VITE_API_BASE_URL', 'https://api.example.com/api');
        expect(resolveMediaUrl(url)).toBe(url);
    });

    it('leaves relative media paths unchanged when no backend origin is configured', () => {
        vi.stubEnv('VITE_API_BASE_URL', '/api');
        expect(resolveMediaUrl('/api/files/image.jpg')).toBe('/api/files/image.jpg');
    });
});
