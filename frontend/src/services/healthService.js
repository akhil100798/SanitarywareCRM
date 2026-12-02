import api from './api';

const checkDatabaseHealth = async () => {
    const response = await api.get('/health');
    return response.data?.database === 'UP' && response.data?.status === 'UP';
};

export default checkDatabaseHealth;
