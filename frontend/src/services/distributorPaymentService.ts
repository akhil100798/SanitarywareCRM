import api from './api';
import type { DistributorPaymentDTO, PageResponse } from '../types/dto';

const distributorPaymentService = {
    getAllPayments: async (page = 0, size = 10): Promise<PageResponse<DistributorPaymentDTO>> => {
        const response = await api.get<PageResponse<DistributorPaymentDTO>>(`/distributor-payments?page=${page}&size=${size}`);
        return response.data;
    },

    getPaymentById: async (id: number | string): Promise<DistributorPaymentDTO> => {
        const response = await api.get<DistributorPaymentDTO>(`/distributor-payments/${id}`);
        return response.data;
    },

    getPaymentsByPurchaseOrder: async (poId: number | string): Promise<DistributorPaymentDTO[]> => {
        const response = await api.get<DistributorPaymentDTO[]>(`/distributor-payments/purchase-order/${poId}`);
        return response.data;
    },

    createPayment: async (paymentData: DistributorPaymentDTO, key?: string): Promise<DistributorPaymentDTO> => {
        const response = await api.post<DistributorPaymentDTO>(
            '/distributor-payments',
            paymentData,
            key ? { headers: { 'Idempotency-Key': key } } : {}
        );
        return response.data;
    },

    deletePayment: async (id: number | string): Promise<void> => {
        const response = await api.delete<void>(`/distributor-payments/${id}`);
        return response.data;
    },
};

export default distributorPaymentService;
