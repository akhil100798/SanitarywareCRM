import api from './api';
import type { SystemSettingsDTO } from '../types/dto';

export const settingsService = {
    get: () => api.get<SystemSettingsDTO>('/settings'),
    update: (data: SystemSettingsDTO) => api.put<SystemSettingsDTO>('/settings', data),
};
