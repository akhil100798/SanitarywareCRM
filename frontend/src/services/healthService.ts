import api from './api';
import type { HealthResponseDTO } from '../types/dto';

const checkDatabaseHealth = async (): Promise<boolean> => {
    const response = await api.get<HealthResponseDTO>('/health');
    return response.data?.database === 'UP' && response.data?.status === 'UP';
};

export default checkDatabaseHealth;
