/**
 * Normalizers aligning mobile ReportsScreen payloads with backend ReportDTO contracts.
 */

export const normalizePaymentAgingReport = (data) => {
  if (!data || typeof data !== 'object') return null;
  const rawItems = Array.isArray(data.items)
    ? data.items
    : (Array.isArray(data.customers) ? data.customers : []);

  return {
    totalOutstanding: data.totalOutstanding ?? 0,
    totalCustomers: data.totalCustomers ?? rawItems.length,
    bucket0To30: data.bucket0To30 ?? data.currentBucket ?? 0,
    bucket31To60: data.bucket31To60 ?? 0,
    bucket61To90: data.bucket61To90 ?? 0,
    bucket90Plus: data.bucket90Plus ?? data.over90Days ?? 0,
    items: rawItems.map((item) => ({
      customerId: item.customerId,
      customerName: item.customerName,
      phoneNumber: item.phoneNumber,
      customerType: item.customerType,
      totalOutstanding: item.totalOutstanding ?? item.totalDue ?? 0,
      bucket0To30: item.bucket0To30 ?? item.bucket0to30 ?? 0,
      bucket31To60: item.bucket31To60 ?? item.bucket31to60 ?? 0,
      bucket61To90: item.bucket61To90 ?? item.bucket61to90 ?? 0,
      bucket90Plus: item.bucket90Plus ?? item.bucketOver90 ?? 0,
      oldestUnpaidInvoiceDate: item.oldestUnpaidInvoiceDate || null
    }))
  };
};

export const normalizeDeadStockReport = (data) => {
  if (!data || typeof data !== 'object') return null;
  const rawItems = Array.isArray(data.items) ? data.items : [];

  return {
    totalDormantProducts: data.totalDormantProducts ?? data.totalDeadStockItems ?? rawItems.length,
    totalDormantStock: data.totalDormantStock ?? 0,
    totalDormantValue: data.totalDormantValue ?? data.totalBlockedCapital ?? 0,
    items: rawItems.map((item) => ({
      productId: item.productId,
      productName: item.productName,
      sku: item.sku,
      brandName: item.brandName,
      categoryName: item.categoryName,
      currentStock: item.currentStock ?? item.stockQuantity ?? 0,
      unit: item.unit || 'pcs',
      unitPrice: item.unitPrice ?? 0,
      stockValue: item.stockValue ?? item.blockedValue ?? 0,
      lastSaleDate: item.lastSaleDate || null,
      daysDormant: item.daysDormant ?? item.dormantDays ?? 0
    }))
  };
};

export const normalizeBrandMarginReport = (data) => {
  if (!data || typeof data !== 'object') return null;
  const rawItems = Array.isArray(data.items)
    ? data.items
    : (Array.isArray(data.brandMargins) ? data.brandMargins : []);

  return {
    totalRevenue: data.totalRevenue ?? 0,
    totalCost: data.totalCost ?? 0,
    totalGrossMargin: data.totalGrossMargin ?? 0,
    overallMarginPercentage: data.overallMarginPercentage ?? data.averageMarginPercentage ?? 0,
    items: rawItems.map((item) => ({
      brandId: item.brandId,
      brandName: item.brandName,
      unitsSold: item.unitsSold ?? item.totalProducts ?? 0,
      revenue: item.revenue ?? item.totalRevenue ?? 0,
      costOfGoodsSold: item.costOfGoodsSold ?? 0,
      grossMargin: item.grossMargin ?? 0,
      marginPercentage: item.marginPercentage ?? item.grossMarginPercentage ?? 0
    }))
  };
};
