import api from './api';
import type {
    BrandMarginReportDTO,
    CustomerOutstandingReportDTO,
    DeadStockReportDTO,
    DistributorOutstandingReportDTO,
    GstTaxSummaryReportDTO,
    InventorySummaryReportDTO,
    ListQueryParams,
    PaymentAgingReportDTO,
    PaymentSummaryReportDTO,
    PurchaseSummaryReportDTO,
    SalesSummaryReportDTO,
} from '../types/dto';

export const reportService = {
    getSalesSummary: (params?: ListQueryParams) =>
        api.get<SalesSummaryReportDTO>('/reports/sales-summary', { params }),
    getCustomerOutstanding: (params?: ListQueryParams) =>
        api.get<CustomerOutstandingReportDTO>('/reports/customer-outstanding', { params }),
    getDistributorOutstanding: (params?: ListQueryParams) =>
        api.get<DistributorOutstandingReportDTO>('/reports/distributor-outstanding', { params }),
    getPaymentSummary: (params?: ListQueryParams) =>
        api.get<PaymentSummaryReportDTO>('/reports/payment-summary', { params }),
    getPurchaseSummary: (params?: ListQueryParams) =>
        api.get<PurchaseSummaryReportDTO>('/reports/purchase-summary', { params }),
    getInventorySummary: (params?: ListQueryParams) =>
        api.get<InventorySummaryReportDTO>('/reports/inventory-summary', { params }),

    getGstTaxSummary: (params?: ListQueryParams) =>
        api.get<GstTaxSummaryReportDTO>('/reports/gst-summary', { params }),
    exportGstTaxSummary: (params?: ListQueryParams, format = 'xlsx') =>
        api.get<Blob>('/reports/gst-summary/export', { params: { ...params, format }, responseType: 'blob' }),

    getPaymentAging: (params?: ListQueryParams) =>
        api.get<PaymentAgingReportDTO>('/reports/payment-aging', { params }),
    exportPaymentAging: (params?: ListQueryParams, format = 'xlsx') =>
        api.get<Blob>('/reports/payment-aging/export', { params: { ...params, format }, responseType: 'blob' }),

    getDeadStock: (params?: ListQueryParams) =>
        api.get<DeadStockReportDTO>('/reports/dead-stock', { params }),
    getBrandMargins: (params?: ListQueryParams) =>
        api.get<BrandMarginReportDTO>('/reports/brand-margins', { params }),
};

export default reportService;
