import api from './api';
import type {
    ReminderBatchExecutionResultDTO,
    ReminderLogItemDTO,
    ReminderPreviewResponseDTO,
} from '../types/dto';

const reminderAutomationService = {
    getPreview: () => api.get<ReminderPreviewResponseDTO>('/automation/reminders/preview'),
    triggerQuotationReminders: () =>
        api.post<ReminderBatchExecutionResultDTO>('/automation/reminders/quotations/trigger'),
    triggerPaymentReminders: () =>
        api.post<ReminderBatchExecutionResultDTO>('/automation/reminders/payments/trigger'),
    triggerAllReminders: () =>
        api.post<ReminderBatchExecutionResultDTO>('/automation/reminders/trigger-all'),
    getHistory: () => api.get<ReminderLogItemDTO[]>('/automation/reminders/history'),
};

export default reminderAutomationService;
