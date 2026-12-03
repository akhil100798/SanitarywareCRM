import api from './api';
import type {
    PaymentDTO,
    WhatsAppMessageRequestDTO,
    WhatsAppMessageResponseDTO,
} from '../types/dto';

const paymentService = {
    getAll: () => api.get<PaymentDTO[]>('/payments'),
    getById: (id: number | string) => api.get<PaymentDTO>(`/payments/${id}`),
    getByOrder: (orderId: number | string) => api.get<PaymentDTO[]>(`/payments/order/${orderId}`),
    create: (data: PaymentDTO, key?: string) =>
        api.post<PaymentDTO>('/payments', data, key ? { headers: { 'Idempotency-Key': key } } : {}),
    delete: (id: number | string) => api.delete<void>(`/payments/${id}`),
    sendWhatsApp: (id: number | string, data?: WhatsAppMessageRequestDTO) =>
        api.post<WhatsAppMessageResponseDTO>(`/payments/${id}/send-whatsapp`, data || {}),
};

export default paymentService;
