import api from './api';
import type { ListQueryParams, OrderDTO, PageResponse } from '../types/dto';

const orderService = {
    getAll: (params?: ListQueryParams) =>
        api.get<PageResponse<OrderDTO>>('/orders', { params }),
    getById: (id: number | string) =>
        api.get<OrderDTO>(`/orders/${id}`),
    create: (data: OrderDTO, key?: string) =>
        api.post<OrderDTO>('/orders', data, key ? { headers: { 'Idempotency-Key': key } } : {}),
    createFromQuotation: (quotationId: number | string) =>
        api.post<OrderDTO>(`/orders/from-quotation/${quotationId}`),
    update: (id: number | string, data: OrderDTO) =>
        api.put<OrderDTO>(`/orders/${id}`, data),
    delete: (id: number | string) =>
        api.delete<void>(`/orders/${id}`),
    updateStatus: (id: number | string, status: string) =>
        api.patch<OrderDTO>(`/orders/${id}/status`, null, { params: { status } }),
    updatePaymentStatus: (id: number | string, status: string) =>
        api.patch<OrderDTO>(`/orders/${id}/payment-status`, null, { params: { status } }),
    getByCustomer: (customerId: number | string) =>
        api.get<OrderDTO[]>(`/orders/customer/${customerId}`),
    downloadInvoicePdf: (id: number | string) =>
        api.get<Blob>(`/orders/${id}/invoice/pdf`, { responseType: 'blob' }),
};

export default orderService;
