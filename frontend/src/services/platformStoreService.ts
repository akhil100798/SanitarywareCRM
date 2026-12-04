import api from './api';
import type {
    CreatePlatformStoreRequestDTO,
    CreateStoreOwnerRequestDTO,
    PlatformStoreDTO,
    UpdatePlatformStoreRequestDTO,
    UserAdminDTO,
} from '../types/dto';

export const platformStoreService = {
    list: async (): Promise<PlatformStoreDTO[]> =>
        (await api.get<PlatformStoreDTO[]>('/platform/stores')).data,

    create: async (payload: CreatePlatformStoreRequestDTO): Promise<PlatformStoreDTO> =>
        (await api.post<PlatformStoreDTO>('/platform/stores', payload)).data,

    update: async (id: number | string, payload: UpdatePlatformStoreRequestDTO): Promise<PlatformStoreDTO> =>
        (await api.put<PlatformStoreDTO>(`/platform/stores/${id}`, payload)).data,

    updateStatus: async (id: number | string, active: boolean): Promise<PlatformStoreDTO> =>
        (await api.patch<PlatformStoreDTO>(`/platform/stores/${id}/status`, { active })).data,

    addOwner: async (id: number | string, payload: CreateStoreOwnerRequestDTO): Promise<UserAdminDTO> =>
        (await api.post<UserAdminDTO>(`/platform/stores/${id}/owners`, payload)).data,
};
