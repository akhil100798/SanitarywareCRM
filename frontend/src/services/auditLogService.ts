import api from './api';
import type { AuditLogDTO, ListQueryParams, PageResponse } from '../types/dto';

export const auditLogService = {
    getAuditLogs: async (params: ListQueryParams = {}): Promise<PageResponse<AuditLogDTO>> => {
        const cleanParams = Object.fromEntries(
            Object.entries(params).filter(([_k, v]) => v !== undefined && v !== null && v !== '')
        );
        const response = await api.get<PageResponse<AuditLogDTO>>('/audit-logs', { params: cleanParams });
        return response.data;
    },
};

export default auditLogService;
