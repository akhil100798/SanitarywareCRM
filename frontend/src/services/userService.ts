import api from './api';
import type {
    CreateManagedUserRequestDTO,
    UpdateUserAccessRequestDTO,
    UserAdminDTO,
} from '../types/dto';

export const userService = {
    list: async (): Promise<UserAdminDTO[]> => (await api.get<UserAdminDTO[]>('/users')).data,
    create: async (user: CreateManagedUserRequestDTO): Promise<UserAdminDTO> =>
        (await api.post<UserAdminDTO>('/users', user)).data,
    updateAccess: async (id: number | string, access: UpdateUserAccessRequestDTO): Promise<UserAdminDTO> =>
        (await api.patch<UserAdminDTO>(`/users/${id}/access`, access)).data,
};
