import api from './api';
import type {
    DeadStockItemDTO,
    InventoryHealthSummaryDTO,
    LowStockAlertDTO,
    ReorderSuggestionDTO,
} from '../types/dto';

const inventoryAnalyticsService = {
    getAlerts: () => api.get<LowStockAlertDTO[]>('/inventory-analytics/alerts'),
    getReorderSuggestions: () => api.get<ReorderSuggestionDTO[]>('/inventory-analytics/reorder-suggestions'),
    getDeadStock: () => api.get<DeadStockItemDTO[]>('/inventory-analytics/dead-stock'),
    getSummary: () => api.get<InventoryHealthSummaryDTO>('/inventory-analytics/summary'),
};

export default inventoryAnalyticsService;
