import api from './api';
import type { PageResponse, PurchaseOrderDTO } from '../types/dto';

const purchaseOrderService = {
    getAllPurchaseOrders: async (page = 0, size = 10): Promise<PageResponse<PurchaseOrderDTO>> => {
        const response = await api.get<PageResponse<PurchaseOrderDTO>>(`/purchase-orders?page=${page}&size=${size}`);
        return response.data;
    },

    getPurchaseOrderById: async (id: number | string): Promise<PurchaseOrderDTO> => {
        const response = await api.get<PurchaseOrderDTO>(`/purchase-orders/${id}`);
        return response.data;
    },

    getPurchaseOrdersByDistributor: async (distributorId: number | string): Promise<PurchaseOrderDTO[]> => {
        const response = await api.get<PurchaseOrderDTO[]>(`/purchase-orders/distributor/${distributorId}`);
        return response.data;
    },

    createPurchaseOrder: async (orderData: PurchaseOrderDTO): Promise<PurchaseOrderDTO> => {
        const response = await api.post<PurchaseOrderDTO>('/purchase-orders', orderData);
        return response.data;
    },

    updatePurchaseOrder: async (id: number | string, orderData: PurchaseOrderDTO): Promise<PurchaseOrderDTO> => {
        const response = await api.put<PurchaseOrderDTO>(`/purchase-orders/${id}`, orderData);
        return response.data;
    },

    updateStatus: async (id: number | string, status: string): Promise<PurchaseOrderDTO> => {
        const response = await api.patch<PurchaseOrderDTO>(`/purchase-orders/${id}/status?status=${status}`);
        return response.data;
    },

    receivePurchaseOrder: async (id: number | string): Promise<PurchaseOrderDTO> => {
        const response = await api.post<PurchaseOrderDTO>(`/purchase-orders/${id}/receive`);
        return response.data;
    },

    deletePurchaseOrder: async (id: number | string): Promise<void> => {
        const response = await api.delete<void>(`/purchase-orders/${id}`);
        return response.data;
    },

    downloadPdf: async (id: number | string): Promise<Blob> => {
        const response = await api.get<Blob>(`/purchase-orders/${id}/pdf`, { responseType: 'blob' });
        return response.data;
    },
};

export default purchaseOrderService;
