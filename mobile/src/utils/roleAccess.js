/**
 * Role-based UI gating helpers aligned with backend Spring Security RBAC rules.
 */

export const normalizeRole = (role) =>
  typeof role === 'string' ? role.trim().toUpperCase() : '';

/**
 * Checks whether a role can see the '+' creation action on ListScreen.
 * - customers: ADMIN, MANAGER, SALES (WAREHOUSE is read-only)
 * - orders: ADMIN, MANAGER, SALES (WAREHOUSE updates fulfillment status only)
 * - brands: ADMIN, MANAGER (SALES is read-only, WAREHOUSE is denied)
 */
export const canCreateListResource = (role, resource) => {
  const normalized = normalizeRole(role);
  if (resource === 'customers' || resource === 'orders') {
    return ['ADMIN', 'MANAGER', 'SALES'].includes(normalized);
  }
  if (resource === 'brands') {
    return ['ADMIN', 'MANAGER'].includes(normalized);
  }
  return false;
};

/**
 * Checks whether a role can attach or update brand PDF catalogs.
 * Aligned with BrandController POST /api/brands/{id}/catalog: ADMIN, MANAGER.
 */
export const canManageBrandCatalog = (role) =>
  ['ADMIN', 'MANAGER'].includes(normalizeRole(role));

/**
 * Checks whether a role can view financial analytics & report endpoints.
 * Aligned with ReportController: ADMIN, MANAGER.
 */
export const canViewFinancialReports = (role) =>
  ['ADMIN', 'MANAGER'].includes(normalizeRole(role));

/**
 * Checks whether a role can view/record customer payments in PaymentLedger.
 * Aligned with PaymentController: ADMIN, MANAGER, SALES.
 */
export const canAccessPaymentLedger = (role) =>
  ['ADMIN', 'MANAGER', 'SALES'].includes(normalizeRole(role));

/**
 * Checks whether a role can download order tax invoices.
 * WAREHOUSE does not access financial invoice documents.
 */
export const canDownloadOrderInvoice = (role) =>
  ['ADMIN', 'MANAGER', 'SALES'].includes(normalizeRole(role));

/**
 * Checks whether a role can add products to quotations.
 * WAREHOUSE is denied access to quotations.
 */
export const canAddToQuotation = (role) =>
  ['ADMIN', 'MANAGER', 'SALES'].includes(normalizeRole(role));

/**
 * Checks whether a role can access Quick Sale retail POS & bill generation.
 * Aligned with OrderController POST /api/orders & PaymentController: ADMIN, MANAGER, SALES.
 */
export const canAccessQuickSale = (role) =>
  ['ADMIN', 'MANAGER', 'SALES'].includes(normalizeRole(role));

/**
 * Checks whether a role can record Distributor Invoice Stock-In receipts.
 * Aligned with ProductController PATCH /api/products/{id}/stock: ADMIN, MANAGER, WAREHOUSE.
 */
export const canAddDistributorInvoice = (role) =>
  ['ADMIN', 'MANAGER', 'WAREHOUSE'].includes(normalizeRole(role));
