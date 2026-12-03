import api from './api';
import type { DistributorDTO, PageResponse } from '../types/dto';

const distributorService = {
    getAllDistributors: async (page = 0, size = 10, search = ''): Promise<PageResponse<DistributorDTO>> => {
        let url = `/distributors?page=${page}&size=${size}`;
        if (search) {
            url += `&search=${encodeURIComponent(search)}`;
        }
        const response = await api.get<PageResponse<DistributorDTO>>(url);
        return response.data;
    },

    getAllActiveDistributors: async (): Promise<DistributorDTO[]> => {
        const response = await api.get<DistributorDTO[]>('/distributors/active');
        return response.data;
    },

    getDistributorById: async (id: number | string): Promise<DistributorDTO> => {
        const response = await api.get<DistributorDTO>(`/distributors/${id}`);
        return response.data;
    },

    createDistributor: async (distributorData: DistributorDTO): Promise<DistributorDTO> => {
        const response = await api.post<DistributorDTO>('/distributors', distributorData);
        return response.data;
    },

    updateDistributor: async (id: number | string, distributorData: DistributorDTO): Promise<DistributorDTO> => {
        const response = await api.put<DistributorDTO>(`/distributors/${id}`, distributorData);
        return response.data;
    },

    deleteDistributor: async (id: number | string): Promise<void> => {
        const response = await api.delete<void>(`/distributors/${id}`);
        return response.data;
    },

    toggleActiveStatus: async (id: number | string): Promise<DistributorDTO> => {
        const response = await api.patch<DistributorDTO>(`/distributors/${id}/toggle-status`);
        return response.data;
    },
};

export default distributorService;
