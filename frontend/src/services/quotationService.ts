import api from './api';
import type {
    BackToBackPoPreviewDTO,
    BoqImportResponseDTO,
    GenerateBackToBackPoRequestDTO,
    ListQueryParams,
    PageResponse,
    PurchaseOrderDTO,
    QuotationDTO,
    WhatsAppMessageRequestDTO,
    WhatsAppMessageResponseDTO,
} from '../types/dto';

const quotationService = {
    getAll: (params?: ListQueryParams) =>
        api.get<PageResponse<QuotationDTO>>('/quotations', { params }),
    getById: (id: number | string) =>
        api.get<QuotationDTO>(`/quotations/${id}`),
    create: (data: QuotationDTO) =>
        api.post<QuotationDTO>('/quotations', data),
    update: (id: number | string, data: QuotationDTO) =>
        api.put<QuotationDTO>(`/quotations/${id}`, data),
    delete: (id: number | string) =>
        api.delete<void>(`/quotations/${id}`),
    updateStatus: (id: number | string, status: string, reason?: string | null) =>
        api.patch<QuotationDTO>(`/quotations/${id}/status`, null, { params: { status, reason } }),
    getByCustomer: (customerId: number | string) =>
        api.get<QuotationDTO[]>(`/quotations/customer/${customerId}`),
    downloadPdf: (id: number | string) =>
        api.get<Blob>(`/quotations/${id}/pdf`, { responseType: 'blob' }),
    sendWhatsApp: (id: number | string, data?: WhatsAppMessageRequestDTO) =>
        api.post<WhatsAppMessageResponseDTO>(`/quotations/${id}/send-whatsapp`, data || {}),
    getByShareToken: (token: string) =>
        api.get<QuotationDTO>(`/portal/quotations/${token}`),
    downloadPortalPdf: (token: string) =>
        api.get<Blob>(`/portal/quotations/${token}/pdf`, { responseType: 'blob' }),
    acceptPortalQuotation: (token: string) =>
        api.post<QuotationDTO>(`/portal/quotations/${token}/accept`),
    importBoq: (file: File) => {
        const formData = new FormData();
        formData.append('file', file);
        return api.post<BoqImportResponseDTO>('/quotations/import-boq', formData, {
            headers: { 'Content-Type': 'multipart/form-data' },
        });
    },
    getBackToBackPreview: (id: number | string) =>
        api.get<BackToBackPoPreviewDTO>(`/quotations/${id}/back-to-back-preview`),
    generatePurchaseOrders: (id: number | string, data: GenerateBackToBackPoRequestDTO) =>
        api.post<PurchaseOrderDTO[]>(`/quotations/${id}/generate-purchase-orders`, data),
};

export default quotationService;
