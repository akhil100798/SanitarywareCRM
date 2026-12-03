import * as Sentry from '@sentry/react';

const REDACTED = '[REDACTED]';
const JWT_REGEX = /eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]*/g;
const BEARER_REGEX = /Bearer\s+[A-Za-z0-9._-]+/gi;
const PHONE_REGEX = /(?<!\d)(?:\+91[-\s]?|0)?[6-9]\d{9}(?!\d)/g;

const isSensitiveKey = (key = '') => {
    const lower = String(key).toLowerCase();
    return (
        lower.includes('authorization')
        || lower.includes('cookie')
        || lower.includes('password')
        || lower.includes('secret')
        || lower.includes('token')
        || lower.includes('phone')
        || lower.includes('mobile')
    );
};

export const scrubSensitiveText = (value) => {
    if (typeof value !== 'string') return value;
    return value
        .replace(JWT_REGEX, REDACTED)
        .replace(BEARER_REGEX, `Bearer ${REDACTED}`)
        .replace(PHONE_REGEX, REDACTED);
};

const scrubRecord = (record) => {
    if (!record || typeof record !== 'object') return record;
    const cleaned = {};
    for (const [key, val] of Object.entries(record)) {
        if (isSensitiveKey(key)) {
            cleaned[key] = REDACTED;
        } else if (typeof val === 'string') {
            cleaned[key] = scrubSensitiveText(val);
        } else {
            cleaned[key] = val;
        }
    }
    return cleaned;
};

export const scrubPiiEvent = (event) => {
    if (!event || typeof event !== 'object') return event;
    const copy = { ...event };
    delete copy.user;

    if (copy.request) {
        copy.request = {
            ...copy.request,
            cookies: undefined,
            data: undefined,
            headers: scrubRecord(copy.request.headers),
            query_string: scrubSensitiveText(copy.request.query_string),
        };
    }

    if (copy.message) {
        copy.message = scrubSensitiveText(copy.message);
    }

    if (Array.isArray(copy.exception?.values)) {
        copy.exception = {
            ...copy.exception,
            values: copy.exception.values.map((item) => ({
                ...item,
                value: scrubSensitiveText(item.value),
            })),
        };
    }

    if (copy.extra) {
        copy.extra = scrubRecord(copy.extra);
    }

    return copy;
};

export const scrubPiiBreadcrumb = (breadcrumb) => {
    if (!breadcrumb || typeof breadcrumb !== 'object') return breadcrumb;
    return {
        ...breadcrumb,
        message: scrubSensitiveText(breadcrumb.message),
        data: scrubRecord(breadcrumb.data),
    };
};

let initialized = false;

export const initFrontendSentry = (
    dsn = import.meta.env.VITE_SENTRY_DSN,
    release = import.meta.env.VITE_APP_RELEASE || 'sanitaryware-crm-web@1.3.0',
    environment = import.meta.env.MODE || 'production'
) => {
    const cleanDsn = typeof dsn === 'string' ? dsn.trim() : '';
    if (!cleanDsn) {
        return false;
    }
    Sentry.init({
        dsn: cleanDsn,
        release,
        environment,
        sendDefaultPii: false,
        tracesSampleRate: 0.1,
        beforeSend: scrubPiiEvent,
        beforeBreadcrumb: scrubPiiBreadcrumb,
    });
    initialized = true;
    return true;
};

export const captureFrontendException = (error, context = {}) => {
    if (!initialized) return;
    Sentry.captureException(error, { extra: scrubRecord(context) });
};
