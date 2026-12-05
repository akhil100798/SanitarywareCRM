import type { AxiosProgressEvent } from 'axios';
import api from './api';
import type {
    BrandDTO,
    BulkUploadResponseDTO,
    CatalogImportPreviewResponseDTO,
    CatalogJobProgressDTO,
    CatalogVersionDTO,
    CategoryDTO,
    ListQueryParams,
    PageResponse,
    ProductDTO,
    ProductImageDTO,
} from '../types/dto';

export const productService = {
    getAll: (params?: ListQueryParams) =>
        api.get<PageResponse<ProductDTO>>('/products', { params }),
    getById: (id: number | string) =>
        api.get<ProductDTO>(`/products/${id}`),
    create: (data: ProductDTO) =>
        api.post<ProductDTO>('/products', data),
    update: (id: number | string, data: ProductDTO) =>
        api.put<ProductDTO>(`/products/${id}`, data),
    delete: (id: number | string) =>
        api.delete<void>(`/products/${id}`),
    search: (query: string, params?: ListQueryParams, signal?: AbortSignal) =>
        api.get<PageResponse<ProductDTO>>('/products/search', { params: { ...params, query }, signal }),
    getLowStock: () =>
        api.get<ProductDTO[]>('/products/low-stock'),
    getFeatured: () =>
        api.get<ProductDTO[]>('/products/featured'),
    updateStock: (id: number | string, quantity: number, reason?: string, rmaCode?: string) =>
        api.patch<ProductDTO>(`/products/${id}/stock`, null, { params: { quantity, reason, rmaCode } }),
    updateAvailability: (id: number | string, available: boolean) =>
        api.patch<ProductDTO>(`/products/${id}/availability`, null, { params: { available } }),
    getByCategory: (categoryId: number | string, params?: ListQueryParams) =>
        api.get<PageResponse<ProductDTO>>(`/products/category/${categoryId}`, { params }),
    getByBrand: (brandId: number | string, params?: ListQueryParams) =>
        api.get<PageResponse<ProductDTO>>(`/products/brand/${brandId}`, { params }),
    getByBarcode: (barcode: string) =>
        api.get<ProductDTO>(`/products/barcode/${encodeURIComponent(barcode)}`),
    getByHsn: (hsnCode: string, params?: ListQueryParams) =>
        api.get<PageResponse<ProductDTO>>(`/products/hsn/${encodeURIComponent(hsnCode)}`, { params }),
    getImages: (productId: number | string) =>
        api.get<ProductImageDTO[]>(`/products/${productId}/images`),
    uploadImage: (
        productId: number | string,
        file: File,
        isPrimary?: boolean | null,
        displayOrder?: number | null
    ) => {
        const formData = new FormData();
        formData.append('file', file);
        if (isPrimary !== undefined && isPrimary !== null) {
            formData.append('isPrimary', String(isPrimary));
        }
        if (displayOrder !== undefined && displayOrder !== null) {
            formData.append('displayOrder', String(displayOrder));
        }
        return api.post<ProductImageDTO>(`/products/${productId}/images`, formData, {
            headers: {
                'Content-Type': 'multipart/form-data',
            },
        });
    },
    deleteImage: (productId: number | string, imageId: number | string) =>
        api.delete<void>(`/products/${productId}/images/${imageId}`),
    previewCatalogUpload: (brandId: number | string, file: File) => {
        const formData = new FormData();
        formData.append('brandId', String(brandId));
        formData.append('file', file);
        return api.post<CatalogImportPreviewResponseDTO>('/products/bulk-catalog-preview', formData, {
            headers: {
                'Content-Type': 'multipart/form-data',
            },
        });
    },
    previewCatalogUploadAsync: (
        brandId: number | string,
        file: File,
        onUploadProgress?: (progressEvent: AxiosProgressEvent) => void
    ) => {
        const formData = new FormData();
        formData.append('brandId', String(brandId));
        formData.append('file', file);
        return api.post<CatalogJobProgressDTO>('/products/bulk-catalog-preview-async', formData, {
            headers: {
                'Content-Type': 'multipart/form-data',
            },
            onUploadProgress,
            timeout: 180000,
        });
    },
    bulkCatalogUpload: (
        brandId: number | string,
        file: File,
        previewSha256: string,
        selectedSkus: string[],
        unavailableSkus: string[]
    ) => {
        const formData = new FormData();
        formData.append('brandId', String(brandId));
        formData.append('file', file);
        formData.append('previewSha256', previewSha256);
        selectedSkus.forEach((sku) => formData.append('selectedSkus', sku));
        unavailableSkus.forEach((sku) => formData.append('unavailableSkus', sku));
        formData.append('confirmed', 'true');
        return api.post<BulkUploadResponseDTO>('/products/bulk-catalog-upload', formData, {
            headers: {
                'Content-Type': 'multipart/form-data',
            },
        });
    },
    bulkCatalogUploadAsync: (
        brandId: number | string,
        file: File,
        previewSha256: string,
        selectedSkus: string[],
        unavailableSkus: string[]
    ) => {
        const formData = new FormData();
        formData.append('brandId', String(brandId));
        formData.append('file', file);
        formData.append('previewSha256', previewSha256);
        selectedSkus.forEach((sku) => formData.append('selectedSkus', sku));
        unavailableSkus.forEach((sku) => formData.append('unavailableSkus', sku));
        formData.append('confirmed', 'true');
        return api.post<CatalogJobProgressDTO>('/products/bulk-catalog-upload-async', formData, {
            headers: {
                'Content-Type': 'multipart/form-data',
            },
        });
    },
    getCatalogJobProgress: (jobId: string) =>
        api.get<CatalogJobProgressDTO>(`/products/catalog-jobs/${jobId}`),
    deleteAll: () =>
        api.delete<void>('/products/all'),
};

export const brandService = {
    getAll: () => api.get<BrandDTO[]>('/brands'),
    getActive: () => api.get<BrandDTO[]>('/brands/active'),
    getById: (id: number | string) => api.get<BrandDTO>(`/brands/${id}`),
    create: (data: BrandDTO) => api.post<BrandDTO>('/brands', data),
    update: (id: number | string, data: BrandDTO) => api.put<BrandDTO>(`/brands/${id}`, data),
    delete: (id: number | string) => api.delete<void>(`/brands/${id}`),
    attachCatalog: (id: number | string, file: File) => {
        const formData = new FormData();
        formData.append('file', file);
        return api.post<BrandDTO>(`/brands/${id}/catalog`, formData, {
            headers: { 'Content-Type': 'multipart/form-data' },
        });
    },
    downloadCatalog: (id: number | string) =>
        api.get<Blob>(`/brands/${id}/catalog`, { responseType: 'blob' }),
};

export const catalogVersionService = {
    getVersionsByBrand: (brandId: number | string) =>
        api.get<CatalogVersionDTO[]>(`/brands/${brandId}/catalog-versions`),
    rollbackVersion: (versionId: number | string) =>
        api.post<CatalogVersionDTO>(`/catalog-versions/${versionId}/rollback`),
    downloadCircular: (versionId: number | string) =>
        api.get<Blob>(`/catalog-versions/${versionId}/circular`, { responseType: 'blob' }),
};

export const categoryService = {
    getAll: (params?: ListQueryParams) => api.get<CategoryDTO[]>('/categories', { params }),
    getActive: (params?: ListQueryParams) => api.get<CategoryDTO[]>('/categories/active', { params }),
    getRoots: () => api.get<CategoryDTO[]>('/categories/roots'),
    getSubs: (parentId: number | string) => api.get<CategoryDTO[]>(`/categories/${parentId}/subs`),
    getById: (id: number | string) => api.get<CategoryDTO>(`/categories/${id}`),
    create: (data: CategoryDTO) => api.post<CategoryDTO>('/categories', data),
    update: (id: number | string, data: CategoryDTO) => api.put<CategoryDTO>(`/categories/${id}`, data),
    delete: (id: number | string) => api.delete<void>(`/categories/${id}`),
};
