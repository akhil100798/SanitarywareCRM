import api from './api';
import type { CustomerDTO, ListQueryParams, PageResponse } from '../types/dto';

const customerService = {
    getAll: (params?: ListQueryParams) =>
        api.get<PageResponse<CustomerDTO>>('/customers', { params }),
    getById: (id: number | string) =>
        api.get<CustomerDTO>(`/customers/${id}`, { timeout: 15000 }),
    create: (data: CustomerDTO) =>
        api.post<CustomerDTO>('/customers', data, { timeout: 15000 }),
    update: (id: number | string, data: CustomerDTO) =>
        api.put<CustomerDTO>(`/customers/${id}`, data, { timeout: 15000 }),
    delete: (id: number | string) =>
        api.delete<void>(`/customers/${id}`),
    search: (query: string, params?: ListQueryParams) =>
        api.get<PageResponse<CustomerDTO>>('/customers/search', { params: { ...params, query } }),
    getActive: () =>
        api.get<CustomerDTO[]>('/customers/active'),
    getByType: (type: string, params?: ListQueryParams) =>
        api.get<PageResponse<CustomerDTO>>(`/customers/type/${type}`, { params }),
};

export default customerService;
