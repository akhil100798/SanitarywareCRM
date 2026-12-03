import api from './api';
import type { DashboardDTO } from '../types/dto';

const dashboardService = {
    getStats: () => api.get<DashboardDTO>('/dashboard/stats'),
};

export default dashboardService;
