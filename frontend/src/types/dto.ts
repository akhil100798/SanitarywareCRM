import type { components, paths } from './openapi.generated';

export type ApiPaths = paths;
export type ApiSchemas = components['schemas'];

// Shared OpenAPI-derived DTOs (compile-time guarded against backend schema drift)
export type AuditLogDTO = ApiSchemas['AuditLog'];
export type BackToBackItemDTO = ApiSchemas['BackToBackItemDTO'];
export type BackToBackPoPreviewDTO = ApiSchemas['BackToBackPoPreviewDTO'];
export type BoqImportResponseDTO = ApiSchemas['BoqImportResponseDTO'];
export type BrandDTO = ApiSchemas['BrandDTO'];
export type BrandMarginReportDTO = ApiSchemas['BrandMarginReport'];
export type BulkUploadResponseDTO = ApiSchemas['BulkUploadResponse'];
export type CatalogImportPreviewResponseDTO = ApiSchemas['CatalogImportPreviewResponse'];
export type CatalogJobProgressDTO = ApiSchemas['CatalogJobProgressDTO'];
export type CatalogVersionDTO = ApiSchemas['CatalogVersionDTO'];
export type CategoryDTO = ApiSchemas['CategoryDTO'];
export type CreateManagedUserRequestDTO = ApiSchemas['CreateManagedUserRequest'];
export type CreatePlatformStoreRequestDTO = ApiSchemas['CreatePlatformStoreRequest'];
export type CreateStoreOwnerRequestDTO = ApiSchemas['CreateStoreOwnerRequest'];
export type CustomerDTO = ApiSchemas['CustomerDTO'];
export type CustomerOutstandingReportDTO = ApiSchemas['CustomerOutstandingReport'];
export type DashboardDTO = ApiSchemas['DashboardDTO'];
export type DiscountResolutionDTO = ApiSchemas['DiscountResolutionDTO'];
export type DeadStockItemDTO = ApiSchemas['DeadStockItemDTO'];
export type DeadStockReportDTO = ApiSchemas['DeadStockReport'];
export type DistributorDTO = ApiSchemas['DistributorDTO'];
export type DistributorOutstandingReportDTO = ApiSchemas['DistributorOutstandingReport'];
export type DistributorPaymentDTO = ApiSchemas['DistributorPaymentDTO'];
export type ForgotPasswordRequestDTO = ApiSchemas['ForgotPasswordRequest'];
export type GenerateBackToBackPoRequestDTO = ApiSchemas['GenerateBackToBackPoRequestDTO'];
export type GstTaxSummaryReportDTO = ApiSchemas['GstTaxSummaryReport'];
export type InventoryHealthSummaryDTO = ApiSchemas['InventoryHealthSummaryDTO'];
export type InventorySummaryReportDTO = ApiSchemas['InventorySummaryReport'];
export type LoginRequestDTO = ApiSchemas['LoginRequest'];
export type LowStockAlertDTO = ApiSchemas['LowStockAlertDTO'];
export type MessageResponseDTO = ApiSchemas['MessageResponse'];
export type NotificationDispatchLogDTO = ApiSchemas['NotificationDispatchLog'];
export type OrderDTO = ApiSchemas['OrderDTO'];
export type OrderItemDTO = ApiSchemas['OrderItemDTO'];
export type PaymentAgingReportDTO = ApiSchemas['PaymentAgingReport'];
export type PaymentDTO = ApiSchemas['PaymentDTO'];
export type PaymentSummaryReportDTO = ApiSchemas['PaymentSummaryReport'];
export type PlatformStoreDTO = ApiSchemas['PlatformStoreDTO'];
export type ProductDTO = ApiSchemas['ProductDTO'];
export type ProductImageDTO = ApiSchemas['ProductImageDTO'];
export type PurchaseOrderDTO = ApiSchemas['PurchaseOrderDTO'];
export type PurchaseOrderItemDTO = ApiSchemas['PurchaseOrderItemDTO'];
export type PurchaseSummaryReportDTO = ApiSchemas['PurchaseSummaryReport'];
export type QuotationDTO = ApiSchemas['QuotationDTO'];
export type QuotationItemDTO = ApiSchemas['QuotationItemDTO'];
export type RegisterRequestDTO = ApiSchemas['RegisterRequest'];
export type ReminderBatchExecutionResultDTO = ApiSchemas['ReminderBatchExecutionResultDTO'];
export type ReminderLogItemDTO = ApiSchemas['ReminderLogItemDTO'];
export type ReminderPreviewResponseDTO = ApiSchemas['ReminderPreviewResponseDTO'];
export type ReorderSuggestionDTO = ApiSchemas['ReorderSuggestionDTO'];
export type ResetPasswordRequestDTO = ApiSchemas['ResetPasswordRequest'];
export type SalesSummaryReportDTO = ApiSchemas['SalesSummaryReport'];
export type SystemSettingsDTO = ApiSchemas['SystemSettingsDTO'];
export type StoreDiscountRuleDTO = ApiSchemas['StoreDiscountRuleDTO'];
export type TotpCodeRequestDTO = ApiSchemas['TotpCodeRequest'];
export type TotpSetupResponseDTO = ApiSchemas['TotpSetupResponse'];
export type UpdatePlatformStoreRequestDTO = ApiSchemas['UpdatePlatformStoreRequest'];
export type UpdateProfileRequestDTO = ApiSchemas['UpdateProfileRequest'];
export type UpdateStoreStatusRequestDTO = ApiSchemas['UpdateStoreStatusRequest'];
export type UpdateUserAccessRequestDTO = ApiSchemas['UpdateUserAccessRequest'];
export type UserAdminDTO = ApiSchemas['UserAdminDTO'];
export type WhatsAppMessageRequestDTO = ApiSchemas['WhatsAppMessageRequest'];
export type WhatsAppMessageResponseDTO = ApiSchemas['WhatsAppMessageResponse'];

export type PageResponse<T> = {
    content: T[];
    totalPages: number;
    totalElements: number;
    number: number;
    size?: number;
    first?: boolean;
    last?: boolean;
    empty?: boolean;
};

export interface ListQueryParams {
    page?: number;
    size?: number;
    sort?: string;
    [key: string]: string | number | boolean | undefined;
}

export type UserRole = 'SUPER_ADMIN' | 'ADMIN' | 'MANAGER' | 'SALES' | 'WAREHOUSE';

export interface AuthUserSession {
    id?: number;
    username: string;
    fullName?: string;
    name?: string;
    email?: string;
    phoneNumber?: string;
    role: UserRole | string;
    storeId?: number | null;
    storeName?: string | null;
    twoFactorEnabled?: boolean;
    requiresTwoFactor?: boolean;
    challengeToken?: string;
    token?: string;
    refreshToken?: string;
}

export interface TwoFactorChallengeResponse {
    requiresTwoFactor: boolean;
    challengeToken: string;
}

export interface HealthResponseDTO {
    status: string;
    database?: string;
    [key: string]: unknown;
}

export interface FileUploadResponseDTO {
    fileName?: string;
    url?: string;
    message?: string;
    [key: string]: unknown;
}
