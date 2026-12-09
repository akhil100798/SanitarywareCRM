import api from './api';
import type { ListQueryParams, OrderDTO, PageResponse } from '../types/dto';

export interface OrderReturnItemDTO {
    id: number;
    orderItemId: number;
    productId: number;
    productName: string;
    productSku: string;
    quantity: number;
    unitPrice: number;
    discountPercentage: number;
    lineTotal: number;
}

export interface OrderReturnDTO {
    id: number;
    orderId: number;
    orderNumber: string;
    returnNumber: string;
    returnDate: string;
    reason?: string;
    returnedSubtotal: number;
    returnedTaxAmount: number;
    returnedDiscountAmount: number;
    returnedTotal: number;
    refundAmount: number;
    refundMethod?: string;
    restocked: boolean;
    notes?: string;
    createdByName?: string;
    createdAt?: string;
    adjustedOrderTotal?: number;
    adjustedPaidAmount?: number;
    adjustedBalanceAmount?: number;
    adjustedPaymentStatus?: string;
    items: OrderReturnItemDTO[];
}

export interface CreateOrderReturnRequest {
    returnDate?: string;
    reason?: string;
    refundMethod?: string;
    restock?: boolean;
    notes?: string;
    items: Array<{ orderItemId: number; quantity: number }>;
}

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
    processReturn: (id: number | string, data: CreateOrderReturnRequest) =>
        api.post<OrderReturnDTO>(`/orders/${id}/returns`, data),
    getReturns: (id: number | string) =>
        api.get<OrderReturnDTO[]>(`/orders/${id}/returns`),
};

export default orderService;
