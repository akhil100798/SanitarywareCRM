import api from './api';
import type { DiscountResolutionDTO, StoreDiscountRuleDTO } from '../types/dto';

export type StoreDiscountRuleInput = Omit<StoreDiscountRuleDTO, 'id' | 'storeId'>;

const discountRuleService = {
    getAll: () => api.get<StoreDiscountRuleDTO[]>('/discount-rules'),
    create: (data: StoreDiscountRuleInput) => api.post<StoreDiscountRuleDTO>('/discount-rules', data),
    update: (id: number | string, data: StoreDiscountRuleInput) =>
        api.put<StoreDiscountRuleDTO>(`/discount-rules/${id}`, data),
    delete: (id: number | string) => api.delete<void>(`/discount-rules/${id}`),
    resolve: (productId: number | string, customerId?: number | string | null, asOfDate?: string) =>
        api.get<DiscountResolutionDTO>('/discount-rules/resolve', {
            params: { productId, customerId: customerId || undefined, asOfDate },
        }),
};

export default discountRuleService;
