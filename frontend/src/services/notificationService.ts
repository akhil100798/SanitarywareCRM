import api from './api';
import type { ListQueryParams, NotificationDispatchLogDTO, PageResponse } from '../types/dto';

export const notificationService = {
    getDispatchLogs: (params?: ListQueryParams) =>
        api.get<PageResponse<NotificationDispatchLogDTO>>('/notifications/logs', { params }),
    retryDispatch: (id: number | string) =>
        api.post<NotificationDispatchLogDTO>(`/notifications/retry/${id}`),
    triggerLowStock: () =>
        api.post<void>('/notifications/trigger/low-stock'),
    triggerPaymentDue: () =>
        api.post<void>('/notifications/trigger/payment-due'),
};

export default notificationService;
