import api from './api';

export const productService = {
    getAll: (params) => api.get('/products', { params }),
    getById: (id) => api.get(`/products/${id}`),
    create: (data) => api.post('/products', data),
    update: (id, data) => api.put(`/products/${id}`, data),
    delete: (id) => api.delete(`/products/${id}`),
    search: (query, params) => api.get('/products/search', { params: { ...params, query } }),
    getLowStock: () => api.get('/products/low-stock'),
    getFeatured: () => api.get('/products/featured'),
    updateStock: (id, quantity, reason, rmaCode) => api.patch(`/products/${id}/stock`, null, { params: { quantity, reason, rmaCode } }),
    updateAvailability: (id, available) => api.patch(`/products/${id}/availability`, null, { params: { available } }),
    getByCategory: (categoryId, params) => api.get(`/products/category/${categoryId}`, { params }),
    getByBrand: (brandId, params) => api.get(`/products/brand/${brandId}`, { params }),
    getByBarcode: (barcode) => api.get(`/products/barcode/${encodeURIComponent(barcode)}`),
    getByHsn: (hsnCode, params) => api.get(`/products/hsn/${encodeURIComponent(hsnCode)}`, { params }),
    getImages: (productId) => api.get(`/products/${productId}/images`),
    uploadImage: (productId, file, isPrimary, displayOrder) => {
        const formData = new FormData();
        formData.append('file', file);
        if (isPrimary !== undefined && isPrimary !== null) {
            formData.append('isPrimary', isPrimary);
        }
        if (displayOrder !== undefined && displayOrder !== null) {
            formData.append('displayOrder', displayOrder);
        }
        return api.post(`/products/${productId}/images`, formData, {
            headers: {
                'Content-Type': 'multipart/form-data',
            },
        });
    },
    deleteImage: (productId, imageId) => api.delete(`/products/${productId}/images/${imageId}`),
    previewCatalogUpload: (brandId, file) => {
        const formData = new FormData();
        formData.append('brandId', brandId);
        formData.append('file', file);
        return api.post('/products/bulk-catalog-preview', formData, {
            headers: {
                'Content-Type': 'multipart/form-data',
            },
        });
    },
    previewCatalogUploadAsync: (brandId, file, onUploadProgress) => {
        const formData = new FormData();
        formData.append('brandId', brandId);
        formData.append('file', file);
        return api.post('/products/bulk-catalog-preview-async', formData, {
            headers: {
                'Content-Type': 'multipart/form-data',
            },
            onUploadProgress,
            timeout: 180000,
        });
    },
    bulkCatalogUpload: (brandId, file, previewSha256, selectedSkus, unavailableSkus) => {
        const formData = new FormData();
        formData.append('brandId', brandId);
        formData.append('file', file);
        formData.append('previewSha256', previewSha256);
        selectedSkus.forEach((sku) => formData.append('selectedSkus', sku));
        unavailableSkus.forEach((sku) => formData.append('unavailableSkus', sku));
        formData.append('confirmed', 'true');
        return api.post('/products/bulk-catalog-upload', formData, {
            headers: {
                'Content-Type': 'multipart/form-data',
            },
        });
    },
    bulkCatalogUploadAsync: (brandId, file, previewSha256, selectedSkus, unavailableSkus) => {
        const formData = new FormData();
        formData.append('brandId', brandId);
        formData.append('file', file);
        formData.append('previewSha256', previewSha256);
        selectedSkus.forEach((sku) => formData.append('selectedSkus', sku));
        unavailableSkus.forEach((sku) => formData.append('unavailableSkus', sku));
        formData.append('confirmed', 'true');
        return api.post('/products/bulk-catalog-upload-async', formData, {
            headers: {
                'Content-Type': 'multipart/form-data',
            },
        });
    },
    getCatalogJobProgress: (jobId) => api.get(`/products/catalog-jobs/${jobId}`),
    deleteAll: () => api.delete('/products/all'),
};

export const brandService = {
    getAll: () => api.get('/brands'),
    getActive: () => api.get('/brands/active'),
    getById: (id) => api.get(`/brands/${id}`),
    create: (data) => api.post('/brands', data),
    update: (id, data) => api.put(`/brands/${id}`, data),
    delete: (id) => api.delete(`/brands/${id}`),
    attachCatalog: (id, file) => {
        const formData = new FormData();
        formData.append('file', file);
        return api.post(`/brands/${id}/catalog`, formData, {
            headers: { 'Content-Type': 'multipart/form-data' },
        });
    },
    downloadCatalog: (id) => api.get(`/brands/${id}/catalog`, { responseType: 'blob' }),
};

export const catalogVersionService = {
    getVersionsByBrand: (brandId) => api.get(`/brands/${brandId}/catalog-versions`),
    rollbackVersion: (versionId) => api.post(`/catalog-versions/${versionId}/rollback`),
    downloadCircular: (versionId) => api.get(`/catalog-versions/${versionId}/circular`, { responseType: 'blob' }),
};

export const categoryService = {
    getAll: (params) => api.get('/categories', { params }),
    getActive: (params) => api.get('/categories/active', { params }),
    getRoots: () => api.get('/categories/roots'),
    getSubs: (parentId) => api.get(`/categories/${parentId}/subs`),
    getById: (id) => api.get(`/categories/${id}`),
    create: (data) => api.post('/categories', data),
    update: (id, data) => api.put(`/categories/${id}`, data),
    delete: (id) => api.delete(`/categories/${id}`),
};
