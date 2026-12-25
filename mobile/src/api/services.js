import { NativeModules, Platform } from 'react-native';
import * as FileSystem from 'expo-file-system/legacy';
import { api } from './client';
import { sessionStorage } from './storage';
import { API_BASE_URL } from './config';
import { formatDate } from '../utils/formatters';
import {
  dispatchPdfToWhatsApp,
  persistAndroidPdf,
  sanitizeDownloadPdfName
} from '../utils/pdfActions';

export const resolveMediaUrl = (url) => {
  if (!url) return null;
  if (url.startsWith('http://') || url.startsWith('https://') || url.startsWith('data:')) return url;
  const base = (API_BASE_URL || '').replace(/\/api\/?$/, '');
  return `${base}${url.startsWith('/') ? '' : '/'}${url}`;
};

const unwrapPage = (data) => {
  if (Array.isArray(data)) return data;
  if (Array.isArray(data?.content)) return data.content;
  if (data && typeof data === 'object') return [data];
  return [];
};

const joinMeta = (...parts) => parts.filter(Boolean).join(' | ');
const money = (value) =>
  value === null || value === undefined || value === '' ? null : `INR ${value}`;

const buildFileFormData = async (asset, fallbackName = 'upload.jpg', fallbackType = 'image/jpeg') => {
  if (typeof FormData !== 'undefined' && asset instanceof FormData) {
    return asset;
  }
  const formData = new FormData();
  if (Platform.OS === 'web') {
    if (typeof Blob !== 'undefined' && (asset instanceof Blob || (typeof File !== 'undefined' && asset instanceof File))) {
      formData.append('file', asset, asset.name || fallbackName);
    } else if (asset?.file) {
      formData.append('file', asset.file, asset.fileName || asset.file.name || fallbackName);
    } else if (typeof asset?.uri === 'string' && (asset.uri.startsWith('blob:') || asset.uri.startsWith('data:'))) {
      const res = await fetch(asset.uri);
      const blob = await res.blob();
      formData.append('file', blob, asset.fileName || fallbackName);
    } else {
      formData.append('file', asset);
    }
  } else {
    formData.append('file', {
      uri: asset.uri,
      name: asset.fileName || asset.name || fallbackName,
      type: asset.mimeType || asset.type || fallbackType
    });
  }
  return formData;
};

const sanitizePdfName = (fileName) => {
  const cleaned = (fileName || 'catalog.pdf').replace(/[^\x20-\x7E]/g, '').replace(/[^a-zA-Z0-9._-]/g, '_');
  return cleaned.toLowerCase().endsWith('.pdf') ? cleaned : `${cleaned || 'catalog'}.pdf`;
};

const buildMinimalPdfContent = (title = 'Sanitaryware Catalog') => {
  const safeTitle = String(title || 'Catalog').replace(/[()\\]/g, ' ');
  return [
    '%PDF-1.4',
    '1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj',
    '2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj',
    '3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >> endobj',
    `4 0 obj << /Length ${44 + safeTitle.length} >> stream\nBT /F1 18 Tf 72 720 Td (${safeTitle}) Tj ET\nendstream endobj`,
    '5 0 obj << /Type /Font /Subtype /Type1 /BaseFont /Helvetica >> endobj',
    'xref',
    '0 6',
    '0000000000 65535 f ',
    '0000000009 00000 n ',
    '0000000058 00000 n ',
    '0000000115 00000 n ',
    '0000000241 00000 n ',
    '0000000360 00000 n ',
    'trailer << /Size 6 /Root 1 0 R >>',
    'startxref',
    '430',
    '%%EOF'
  ].join('\n');
};

export const createCatalogPdfFormData = async (fileName, catalogTitle) => {
  const safeName = sanitizePdfName(fileName);
  const pdfContent = buildMinimalPdfContent(catalogTitle);
  const formData = new FormData();

  if (Platform.OS === 'web') {
    const blob = new Blob([pdfContent], { type: 'application/pdf' });
    formData.append('file', blob, safeName);
    return formData;
  }

  const baseDir = FileSystem.cacheDirectory || FileSystem.documentDirectory;
  const targetUri = `${baseDir}${safeName}`;
  await FileSystem.writeAsStringAsync(targetUri, pdfContent);
  formData.append('file', {
    uri: targetUri,
    name: safeName,
    type: 'application/pdf'
  });
  return formData;
};

const fetchAuthenticatedPdfToCache = async (endpointPath, fileName) => {
  const safeFileName = sanitizeDownloadPdfName(fileName, 'document.pdf');

  if (Platform.OS === 'web') {
    const response = await api.get(endpointPath, {
      responseType: 'blob'
    });
    return {
      blob: new Blob([response.data], { type: 'application/pdf' }),
      fileName: safeFileName,
      status: 200
    };
  }

  const baseDir = FileSystem.cacheDirectory || FileSystem.documentDirectory;
  if (!baseDir) {
    throw new Error('Device file storage directory is unavailable.');
  }
  const targetUri = `${baseDir}${safeFileName}`;

  const runDownload = async (authToken) => FileSystem.downloadAsync(
    `${API_BASE_URL}${endpointPath}`,
    targetUri,
    {
      headers: {
        'X-Client-Platform': 'mobile',
        ...(authToken ? { Authorization: `Bearer ${authToken}` } : {})
      }
    }
  );

  let token = await sessionStorage.getToken();
  let downloadResult = await runDownload(token);

  if (downloadResult.status === 401) {
    try {
      await api.get('/auth/me');
      token = await sessionStorage.getToken();
      downloadResult = await runDownload(token);
    } catch {
      // Keep original 401 status if refresh fails.
    }
  }

  if (downloadResult.status !== 200) {
    await FileSystem.deleteAsync(targetUri, { idempotent: true }).catch(() => {});
    throw new Error(`Failed to download PDF: HTTP ${downloadResult.status}`);
  }

  const info = await FileSystem.getInfoAsync(downloadResult.uri);
  if (!info?.exists || (info.size !== undefined && info.size <= 0)) {
    throw new Error('Downloaded PDF file was empty.');
  }

  return {
    localUri: downloadResult.uri,
    fileName: safeFileName,
    status: downloadResult.status
  };
};

const downloadAuthenticatedPdf = async (endpointPath, fileName) => {
  const cached = await fetchAuthenticatedPdfToCache(endpointPath, fileName);

  if (Platform.OS === 'web') {
    const url = window.URL.createObjectURL(cached.blob);
    const link = document.createElement('a');
    link.href = url;
    link.setAttribute('download', cached.fileName);
    document.body.appendChild(link);
    link.click();
    link.parentNode.removeChild(link);
    window.URL.revokeObjectURL(url);
    return { uri: cached.fileName, fileName: cached.fileName, locationLabel: cached.fileName };
  }

  if (Platform.OS === 'android') {
    const saved = await persistAndroidPdf({
      pdfBridge: NativeModules.PdfBridge,
      fileSystem: FileSystem,
      sourceUri: cached.localUri,
      fileName: cached.fileName
    });
    return {
      ...saved,
      status: cached.status
    };
  }

  return {
    uri: cached.localUri,
    localUri: cached.localUri,
    fileName: cached.fileName,
    locationLabel: cached.fileName,
    status: cached.status
  };
};

export const openDownloadedPdf = async (uriOrLocalUri) => {
  if (!uriOrLocalUri || Platform.OS === 'web') return false;
  if (NativeModules.PdfBridge && typeof NativeModules.PdfBridge.openPdf === 'function') {
    return NativeModules.PdfBridge.openPdf(uriOrLocalUri);
  }
  return false;
};

export const sharePdfViaWhatsApp = async (endpointPath, fileName, { phoneNumber, caption } = {}) => {
  const cached = await fetchAuthenticatedPdfToCache(endpointPath, fileName);
  if (Platform.OS === 'web') {
    throw new Error('WhatsApp PDF attachment sharing is only supported on the mobile app.');
  }
  await dispatchPdfToWhatsApp({
    pdfBridge: NativeModules.PdfBridge,
    localUri: cached.localUri,
    phoneNumber,
    caption
  });
  return cached;
};

const persistAuthSession = async (payload) => {
  const { token, refreshToken, ...user } = payload;
  delete user.challengeToken;
  delete user.requiresTwoFactor;
  await sessionStorage.setToken(token);
  if (refreshToken && typeof sessionStorage.setRefreshToken === 'function') {
    await sessionStorage.setRefreshToken(refreshToken);
  }
  await sessionStorage.setUser(user);
  return user;
};

const isTransientWakeupError = (error) => (
  !error?.response && (error?.code === 'ECONNABORTED' || error?.message === 'Network Error')
);

export const authService = {
  async login(username, password, { totpCode, onSlowWakeup } = {}) {
    let wakeupTimer = null;
    if (typeof onSlowWakeup === 'function') {
      wakeupTimer = setTimeout(onSlowWakeup, 5000);
    }
    const payload = totpCode ? { username, password, totpCode } : { username, password };
    const attemptLogin = () => api.post('/auth/login', payload, { timeout: 65000 });
    try {
      let response;
      try {
        response = await attemptLogin();
      } catch (err) {
        if (!isTransientWakeupError(err)) {
          throw err;
        }
        response = await attemptLogin();
      }
      if (response.data?.requiresTwoFactor) {
        return {
          requiresTwoFactor: true,
          challengeToken: response.data.challengeToken,
          user: response.data
        };
      }
      return await persistAuthSession(response.data);
    } finally {
      if (wakeupTimer) {
        clearTimeout(wakeupTimer);
      }
    }
  },

  async verifyTwoFactor(challengeToken, code) {
    const response = await api.post('/auth/2fa/verify', { challengeToken, code }, { timeout: 65000 });
    return persistAuthSession(response.data);
  },

  async logout() {
    try {
      const refreshToken = typeof sessionStorage.getRefreshToken === 'function'
        ? await sessionStorage.getRefreshToken()
        : null;
      await api.post('/auth/logout', refreshToken ? { refreshToken } : {});
    } finally {
      await sessionStorage.clear();
    }
  },

  async getCurrentUser() {
    const response = await api.get('/auth/me');
    return response.data;
  },

  clearSession() {
    return sessionStorage.clear();
  },

  getStoredUser() {
    return Promise.all([sessionStorage.getUser(), sessionStorage.getToken()]).then(([storedUser, accessToken]) => {
      if (!storedUser || !accessToken) {
        return sessionStorage.clear().then(() => null);
      }
      const { token, ...user } = storedUser;
      if (token) {
        // Migrate sessions created by versions that stored the bearer token twice.
        return sessionStorage.setUser(user).then(() => user);
      }
      return user;
    });
  }
};

export const dashboardService = {
  async getStats() {
    const response = await api.get('/dashboard/stats');
    return response.data;
  }
};

export const listServices = {
  customers: {
    title: 'Customers',
    endpoint: '/customers',
    searchEndpoint: '/customers/search',
    params: { size: 50, sort: 'id,desc' },
    mapItem: (item) => ({
      id: item.id,
      title: item.name,
      subtitle: item.company || item.phoneNumber || item.email || 'Customer',
      meta: joinMeta(item.city, item.customerType),
      badge: item.isActive === false ? 'Inactive' : 'Active'
    })
  },
  products: {
    title: 'Products',
    endpoint: '/products',
    searchEndpoint: '/products/search',
    params: { size: 50 },
    mapItem: (item) => {
      const rawImg = item.images?.find((img) => img.isPrimary)?.imageUrl ||
        item.images?.[0]?.imageUrl ||
        item.imageUrls?.[0] ||
        item.imageUrl;
      return {
        id: item.id,
        title: item.name,
        subtitle: joinMeta(item.sku || 'No SKU', item.brandName, item.size && item.size !== '--' && item.size),
        meta: `Stock ${item.stockQuantity ?? 0} ${item.unit || ''}`,
        amount: money(item.sellingPrice),
        badge: item.stockQuantity <= item.reorderLevel ? 'Low stock' : (item.isAvailable === false ? 'Unavailable' : 'In stock'),
        imageUrl: resolveMediaUrl(rawImg),
        raw: item
      };
    }
  },
  orders: {
    title: 'Orders',
    endpoint: '/orders',
    params: { size: 50, sort: 'id,desc' },
    mapItem: (item) => ({
      id: item.id,
      title: item.orderNumber || `Order #${item.id}`,
      subtitle: item.customerName || 'Customer',
      meta: joinMeta(item.orderDate, item.status, item.paymentStatus),
      amount: money(item.total),
      badge: item.status
    })
  },
  quotations: {
    title: 'Quotations',
    endpoint: '/quotations',
    params: { size: 50, sort: 'id,desc' },
    mapItem: (item) => ({
      id: item.id,
      title: item.quotationNumber || `Quotation #${item.id}`,
      subtitle: item.customerName || 'Customer',
      meta: joinMeta(item.quotationDate, item.validUntil && `Valid ${item.validUntil}`),
      amount: money(item.total),
      badge: item.status
    })
  },
  payments: {
    title: 'Payments',
    endpoint: '/payments',
    mapItem: (item) => ({
      id: item.id,
      title: item.paymentNumber || `Payment #${item.id}`,
      subtitle: item.orderNumber || 'Order payment',
      meta: joinMeta(item.paymentDate, item.paymentMethod),
      amount: money(item.amount),
      badge: item.receivedByName
    })
  },
  distributors: {
    title: 'Distributors',
    endpoint: '/distributors',
    params: { size: 50 },
    mapItem: (item) => ({
      id: item.id,
      title: item.name,
      subtitle: item.contactPerson || item.phoneNumber || item.email || 'Distributor',
      meta: joinMeta(item.city, item.state),
      amount: money(item.outstandingBalance),
      badge: item.isActive === false ? 'Inactive' : 'Active'
    })
  },
  purchaseOrders: {
    title: 'Purchase Orders',
    endpoint: '/purchase-orders',
    params: { size: 50 },
    mapItem: (item) => ({
      id: item.id,
      title: item.poNumber || `PO #${item.id}`,
      subtitle: item.distributorName || 'Distributor',
      meta: joinMeta(item.orderDate, item.status),
      amount: money(item.total),
      badge: item.balanceAmount ? `Balance ${item.balanceAmount}` : item.status
    })
  },
  distributorPayments: {
    title: 'Distributor Payments',
    endpoint: '/distributor-payments',
    params: { size: 50 },
    mapItem: (item) => ({
      id: item.id,
      title: item.paymentNumber || `Distributor payment #${item.id}`,
      subtitle: item.distributorName || item.poNumber || 'Distributor payment',
      meta: joinMeta(item.paymentDate, item.paymentMethod),
      amount: money(item.amount),
      badge: item.paidByName
    })
  },
  brands: {
    title: 'Brands',
    endpoint: '/brands',
    params: { size: 50 },
    mapItem: (item) => ({
      id: item.id,
      title: item.name,
      subtitle: item.description || 'Brand',
      meta: formatDate(item.createdAt),
      badge: item.isActive === false ? 'Inactive' : 'Active'
    })
  },
  categories: {
    title: 'Categories',
    endpoint: '/categories',
    params: { size: 50 },
    mapItem: (item) => ({
      id: item.id,
      title: item.name,
      subtitle: item.parentName ? `Under ${item.parentName}` : 'Root category',
      meta: item.description,
      badge: item.isActive === false ? 'Inactive' : 'Active'
    })
  },
  settings: {
    title: 'Settings',
    endpoint: '/settings',
    mapItem: (item) => ({
      id: item.id || 'settings',
      title: item.companyName || 'Company settings',
      subtitle: joinMeta(item.phone, item.email),
      meta: joinMeta(item.city, item.state, item.gstNumber),
      badge: item.currencySymbol || 'Settings'
    })
  }
};

export const fetchList = async (resource, query) => {
  const config = listServices[resource];
  const isSearch = query?.trim() && config.searchEndpoint;
  const response = await api.get(isSearch ? config.searchEndpoint : config.endpoint, {
    params: isSearch ? { ...config.params, query: query.trim() } : config.params
  });
  let items = unwrapPage(response.data);
  if (resource === 'brands') {
    items = [...items].sort((a, b) => (b.id || 0) - (a.id || 0));
  }
  return items.map(config.mapItem);
};
export const customerService = {
  async getById(customerId) {
    const response = await api.get(`/customers/${customerId}`);
    return response.data;
  },

  async create(payload) {
    const response = await api.post('/customers', payload);
    return response.data;
  },

  async update(customerId, payload) {
    const response = await api.put(`/customers/${customerId}`, payload);
    return response.data;
  },

  async getActive() {
    const response = await api.get('/customers/active');
    return unwrapPage(response.data);
  },

  async getAll(params = { size: 100, sort: 'id,desc' }) {
    const response = await api.get('/customers', { params });
    return unwrapPage(response.data);
  },

  async search(query, params = { size: 50 }) {
    const trimmed = query?.trim();
    if (!trimmed) {
      return this.getAll(params);
    }
    const response = await api.get('/customers/search', { params: { ...params, query: trimmed } });
    return unwrapPage(response.data);
  },

  async getQuotations(customerId) {
    const response = await api.get(`/quotations/customer/${customerId}`);
    return unwrapPage(response.data);
  },

  async getOrders(customerId) {
    const response = await api.get(`/orders/customer/${customerId}`);
    return unwrapPage(response.data);
  }
};

export const productService = {
  async getProducts(params = { size: 50 }) {
    const response = await api.get('/products', { params });
    return unwrapPage(response.data);
  },

  async getAll(params = {}) {
    const response = await api.get('/products', { params });
    return unwrapPage(response.data);
  },

  async getLowStock() {
    const response = await api.get('/products/low-stock');
    return unwrapPage(response.data);
  },

  async search(query, params = {}) {
    const response = await api.get('/products/search', { params: { ...params, query } });
    return unwrapPage(response.data);
  },

  async searchProducts(query, params = { size: 50 }) {
    const trimmed = query?.trim();
    const response = await api.get('/products', {
      params: { ...params, ...(trimmed ? { query: trimmed } : {}) }
    });
    return unwrapPage(response.data);
  },

  async getFilteredPage(query, params = { size: 50 }) {
    const trimmed = query?.trim();
    const cleanParams = Object.fromEntries(
      Object.entries({ ...params, ...(trimmed ? { query: trimmed } : {}) })
        .filter(([, val]) => val !== undefined && val !== null && val !== '')
    );
    const response = await api.get('/products', { params: cleanParams });
    const data = response.data;
    const content = unwrapPage(data);
    return {
      content,
      totalElements: typeof data?.totalElements === 'number' ? data.totalElements : content.length
    };
  },

  async getById(productId) {
    const response = await api.get(`/products/${productId}`);
    return response.data;
  },

  async getVariantsByModel(brandId, query) {
    if (!brandId) return [];
    const response = await api.get('/products', {
      params: { brandId, query: query?.trim(), size: 30 }
    });
    return unwrapPage(response.data);
  },

  async updateStock(productId, quantity, reason = 'PO_RECEIVING', rmaCode = null) {
    const response = await api.patch(`/products/${productId}/stock`, null, {
      params: { quantity, reason, ...(rmaCode ? { rmaCode } : {}) }
    });
    return response.data;
  },

  async create(payload) {
    const response = await api.post('/products', payload);
    return response.data;
  },

  async getByBarcode(barcode) {
    const response = await api.get(`/products/barcode/${encodeURIComponent(String(barcode || '').trim())}`);
    return response.data;
  },

  async addImage(productId, asset, isPrimary = true) {
    const formData = await buildFileFormData(asset, `product-${productId}.jpg`, 'image/jpeg');
    const response = await api.post(`/products/${productId}/images`, formData, {
      params: { isPrimary },
      headers: { 'Content-Type': 'multipart/form-data' }
    });
    return response.data;
  },

  async previewBulkCatalog(brandId, fileOrAsset) {
    const formData = await buildFileFormData(fileOrAsset, 'catalog.pdf', 'application/pdf');
    const response = await api.post('/products/bulk-catalog-preview', formData, {
      params: { brandId },
      headers: { 'Content-Type': 'multipart/form-data' }
    });
    return response.data;
  },

  async confirmBulkCatalog(brandId, fileOrAsset, previewSha256, selectedSkus = []) {
    const formData = await buildFileFormData(fileOrAsset, 'catalog.pdf', 'application/pdf');
    const params = { brandId, previewSha256, confirmed: true };
    if (Array.isArray(selectedSkus) && selectedSkus.length > 0) {
      selectedSkus.forEach((sku) => formData.append('selectedSkus', sku));
    }
    const response = await api.post('/products/bulk-catalog-upload', formData, {
      params,
      headers: { 'Content-Type': 'multipart/form-data' }
    });
    return response.data;
  },

  async previewBulkCatalogAsync(brandId, fileOrAsset) {
    const formData = await buildFileFormData(fileOrAsset, 'catalog.pdf', 'application/pdf');
    const response = await api.post('/products/bulk-catalog-preview-async', formData, {
      params: { brandId },
      headers: { 'Content-Type': 'multipart/form-data' }
    });
    return response.data;
  },

  async confirmBulkCatalogAsync(brandId, fileOrAsset, previewSha256, selectedSkus = []) {
    const formData = await buildFileFormData(fileOrAsset, 'catalog.pdf', 'application/pdf');
    if (Array.isArray(selectedSkus) && selectedSkus.length > 0) {
      selectedSkus.forEach((sku) => formData.append('selectedSkus', sku));
    }
    const response = await api.post('/products/bulk-catalog-upload-async', formData, {
      params: { brandId, previewSha256, confirmed: true },
      headers: { 'Content-Type': 'multipart/form-data' }
    });
    return response.data;
  },

  async getCatalogJobProgress(jobId) {
    const response = await api.get(`/products/catalog-jobs/${jobId}`);
    return response.data;
  },

  async pollCatalogJob(jobId, onProgress, { intervalMs = 1500, timeoutMs = 420000, maxConsecutiveErrors = 5 } = {}) {
    const startedAt = Date.now();
    let consecutiveErrors = 0;
    while (Date.now() - startedAt < timeoutMs) {
      try {
        const status = await this.getCatalogJobProgress(jobId);
        consecutiveErrors = 0;
        onProgress?.(status);
        if (status?.status === 'COMPLETED' || status?.status === 'FAILED') {
          return status;
        }
        await new Promise((resolve) => setTimeout(resolve, intervalMs));
      } catch (err) {
        consecutiveErrors += 1;
        if (consecutiveErrors >= maxConsecutiveErrors) {
          throw err;
        }
        const backoffMs = Math.min(5000, intervalMs * consecutiveErrors);
        await new Promise((resolve) => setTimeout(resolve, backoffMs));
      }
    }
    throw new Error('Catalogue processing timed out. Check backend logs and try again.');
  }
};

export const categoryService = {
  async getAll(params = {}) {
    const response = await api.get('/categories', { params });
    return unwrapPage(response.data);
  },

  async getActive(params = {}) {
    const response = await api.get('/categories/active', { params });
    return unwrapPage(response.data);
  }
};

export const distributorService = {
  async getAll(params = { size: 100 }) {
    const response = await api.get('/distributors', { params });
    return unwrapPage(response.data);
  },

  async getActive() {
    const response = await api.get('/distributors/active');
    return unwrapPage(response.data);
  },

  async getById(id) {
    const response = await api.get(`/distributors/${id}`);
    return response.data;
  },

  async create(payload) {
    const response = await api.post('/distributors', payload);
    return response.data;
  }
};

export const distributorInvoiceService = {
  async preview(brandId, fileOrAsset, { distributorId, supplierName } = {}) {
    const formData = await buildFileFormData(fileOrAsset, 'distributor-invoice.pdf', 'application/pdf');
    const params = {
      brandId,
      ...(distributorId ? { distributorId } : {}),
      ...(supplierName && supplierName.trim() ? { supplierName: supplierName.trim() } : {})
    };
    const response = await api.post('/distributor-invoices/preview', formData, {
      params,
      headers: { 'Content-Type': 'multipart/form-data' },
      timeout: 120000
    });
    return response.data;
  },

  async confirm(payload) {
    const response = await api.post('/distributor-invoices/confirm', payload, {
      timeout: 120000
    });
    return response.data;
  },

  async getAll(params = { size: 30, sort: 'createdAt,desc' }) {
    const response = await api.get('/distributor-invoices', { params });
    return unwrapPage(response.data);
  },

  async getById(id) {
    const response = await api.get(`/distributor-invoices/${id}`);
    return response.data;
  }
};

export const purchaseOrderService = {
  async getAll(params = { size: 50, sort: 'id,desc' }) {
    const response = await api.get('/purchase-orders', { params });
    return unwrapPage(response.data);
  },

  async getById(id) {
    const response = await api.get(`/purchase-orders/${id}`);
    return response.data;
  },

  async getByDistributor(distributorId) {
    const response = await api.get(`/purchase-orders/distributor/${distributorId}`);
    return unwrapPage(response.data);
  },

  async create(payload) {
    const response = await api.post('/purchase-orders', payload);
    return response.data;
  },

  async receive(id) {
    const response = await api.post(`/purchase-orders/${id}/receive`);
    return response.data;
  }
};

export const brandService = {
  async getAll() {
    const response = await api.get('/brands');
    return unwrapPage(response.data);
  },

  async getActive() {
    const response = await api.get('/brands/active');
    return unwrapPage(response.data);
  },

  async getById(brandId) {
    const response = await api.get(`/brands/${brandId}`);
    return response.data;
  },

  async create(payload) {
    const response = await api.post('/brands', payload);
    return response.data;
  },

  async attachCatalog(brandId, fileOrFormData) {
    const formData = await buildFileFormData(fileOrFormData, `brand-${brandId}-catalog.pdf`, 'application/pdf');
    const response = await api.post(`/brands/${brandId}/catalog`, formData, {
      headers: { 'Content-Type': 'multipart/form-data' }
    });
    return response.data;
  },

  async getCatalogVersions(brandId) {
    const response = await api.get(`/brands/${brandId}/catalog-versions`);
    return response.data;
  },

  async downloadCatalog(brandId, fileName) {
    return downloadAuthenticatedPdf(
      `/brands/${brandId}/catalog`,
      fileName || `brand-${brandId}-catalog.pdf`
    );
  }
};

export const quotationService = {
  async getById(quotationId) {
    const response = await api.get(`/quotations/${quotationId}`);
    return response.data;
  },

  async create(payload, idempotencyKey) {
    const config = idempotencyKey
      ? { headers: { 'Idempotency-Key': idempotencyKey } }
      : undefined;
    const response = await api.post('/quotations', payload, config);
    return response.data;
  },

  async sendWhatsApp(quotationId, phoneNumber) {
    const response = await api.post(`/quotations/${quotationId}/send-whatsapp`, phoneNumber ? { phoneNumber } : {});
    return response.data;
  },

  async downloadPdf(quotationId, fileName) {
    return downloadAuthenticatedPdf(
      `/quotations/${quotationId}/pdf`,
      fileName || `quotation-${quotationId}.pdf`
    );
  },

  async sharePdfOnWhatsApp(quotationId, { fileName, phoneNumber, caption } = {}) {
    return sharePdfViaWhatsApp(
      `/quotations/${quotationId}/pdf`,
      fileName || `quotation-${quotationId}.pdf`,
      { phoneNumber, caption }
    );
  },

  async importContractorNote(asset) {
    const formData = await buildFileFormData(asset, 'contractor_note.jpg', 'image/jpeg');
    const response = await api.post('/quotations/import-boq', formData, {
      headers: {
        'Content-Type': 'multipart/form-data'
      }
    });
    return response.data;
  }
};

export const orderService = {
  async getById(orderId) {
    const response = await api.get(`/orders/${orderId}`);
    return response.data;
  },

  async create(payload, key) {
    const response = await api.post('/orders', payload, key ? { headers: { 'Idempotency-Key': key } } : {});
    return response.data;
  },

  async update(orderId, payload) {
    const response = await api.put(`/orders/${orderId}`, payload);
    return response.data;
  },

  async getAll(params = { size: 50, sort: 'id,desc' }) {
    const response = await api.get('/orders', { params });
    return unwrapPage(response.data);
  },

  async createFromQuotation(quotationId) {
    const response = await api.post(`/orders/from-quotation/${quotationId}`);
    return response.data;
  },

  async updateStatus(orderId, status) {
    const response = await api.patch(`/orders/${orderId}/status`, null, {
      params: { status }
    });
    return response.data;
  },

  async downloadInvoice(orderId, fileName) {
    return downloadAuthenticatedPdf(
      `/orders/${orderId}/invoice/pdf`,
      fileName || `invoice-${orderId}.pdf`
    );
  },

  async shareInvoiceOnWhatsApp(orderId, { fileName, phoneNumber, caption } = {}) {
    return sharePdfViaWhatsApp(
      `/orders/${orderId}/invoice/pdf`,
      fileName || `invoice-${orderId}.pdf`,
      { phoneNumber, caption }
    );
  },

  async processReturn(orderId, payload) {
    const response = await api.post(`/orders/${orderId}/returns`, payload);
    return response.data;
  },

  async getReturns(orderId) {
    const response = await api.get(`/orders/${orderId}/returns`);
    return Array.isArray(response.data) ? response.data : [];
  }
};

export const discountRuleService = {
  async resolve(productId, customerId) {
    const response = await api.get('/discount-rules/resolve', {
      params: { productId, customerId: customerId || undefined }
    });
    return response.data;
  }
};

export const paymentService = {
  async getAll(params = {}) {
    const response = await api.get('/payments', { params });
    return unwrapPage(response.data);
  },

  async getByOrder(orderId) {
    const response = await api.get(`/payments/order/${orderId}`);
    return unwrapPage(response.data);
  },

  async create(payload, key) {
    const response = await api.post('/payments', payload, key ? { headers: { 'Idempotency-Key': key } } : {});
    return response.data;
  },

  async sendWhatsApp(paymentId, phoneNumber) {
    const response = await api.post(`/payments/${paymentId}/send-whatsapp`, phoneNumber ? { phoneNumber } : {});
    return response.data;
  }
};

export const inventoryAnalyticsService = {
  async getSummary() {
    const response = await api.get('/inventory-analytics/summary');
    return response.data;
  },

  async getAlerts() {
    const response = await api.get('/inventory-analytics/alerts');
    return unwrapPage(response.data);
  },

  async getReorderSuggestions() {
    const response = await api.get('/inventory-analytics/reorder-suggestions');
    return unwrapPage(response.data);
  }
};

export const notificationService = {
  async getDispatchLogs(params = {}) {
    const response = await api.get('/notifications/logs', { params });
    return response.data;
  },

  async retryDispatch(id) {
    const response = await api.post(`/notifications/retry/${id}`);
    return response.data;
  },

  async triggerLowStock() {
    const response = await api.post('/notifications/trigger/low-stock');
    return response.data;
  },

  async triggerPaymentDue() {
    const response = await api.post('/notifications/trigger/payment-due');
    return response.data;
  }
};

export const reportService = {
  async getGstTaxSummary(params = {}) {
    const response = await api.get('/reports/gst-summary', { params });
    return response.data;
  },

  async getPaymentAging(params = {}) {
    const response = await api.get('/reports/payment-aging', { params });
    return response.data;
  },

  async getDeadStock(params = {}) {
    const response = await api.get('/reports/dead-stock', { params });
    return response.data;
  },

  async getBrandMargins(params = {}) {
    const response = await api.get('/reports/brand-margins', { params });
    return response.data;
  }
};
