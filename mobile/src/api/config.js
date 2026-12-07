const configuredApiBaseUrl = process.env.EXPO_PUBLIC_API_BASE_URL?.trim();
const isDevelopment = typeof __DEV__ !== 'undefined' && __DEV__;
const isProductionBundle = typeof __DEV__ !== 'undefined' && __DEV__ === false;
const isWebLocalhost =
  typeof window !== 'undefined' &&
  window.location &&
  (window.location.hostname === 'localhost' || window.location.hostname === '127.0.0.1');

const devFallbackUrl = isDevelopment ? 'http://10.0.2.2:8081/api' : 'https://sanitarywarecrm.onrender.com/api';

export const API_BASE_URL =
  configuredApiBaseUrl || (isWebLocalhost ? '/api' : devFallbackUrl);

if (
  isProductionBundle &&
  !isWebLocalhost &&
  !API_BASE_URL.startsWith('https://')
) {
  throw new Error('Production mobile builds require an HTTPS API URL.');
}
