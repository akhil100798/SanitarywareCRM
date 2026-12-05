const getBackendOrigin = () => {
    const configuredBase = (
        import.meta.env?.VITE_API_BASE_URL
        || import.meta.env?.VITE_API_URL
        || ''
    ).trim();

    if (!configuredBase || configuredBase.startsWith('/')) return '';

    try {
        return new URL(configuredBase).origin;
    } catch {
        return '';
    }
};

export const resolveMediaUrl = (url) => {
    if (typeof url !== 'string' || !url.trim()) return url;

    const mediaUrl = url.trim();
    if (/^(https?:|blob:|data:)/i.test(mediaUrl)) return mediaUrl;
    if (!mediaUrl.startsWith('/api/')) return mediaUrl;

    const backendOrigin = getBackendOrigin();
    return backendOrigin ? `${backendOrigin}${mediaUrl}` : mediaUrl;
};

export default resolveMediaUrl;
