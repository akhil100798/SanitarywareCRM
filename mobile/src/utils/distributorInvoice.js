/**
 * Distributor Invoice PDF parsing/confirm, Stock-In & Home 7-day sales chart helpers.
 */

import { computeNewStock, validateStockReceiveQuantity } from './opsValidation.js';

const round2 = (n) => Math.round((Number(n) || 0) * 100) / 100;

export const clampPercent = (value) => {
  const num = Number(value);
  if (!Number.isFinite(num) || num <= 0) return 0;
  if (num >= 100) return 100;
  return round2(num);
};

/**
 * Combines stacked store discounts (e.g. Trade 25% + Cash 5% -> 28.75%).
 */
export const computeCombinedStoreDiscount = (primaryPct, secondaryPct = 0) => {
  const d1 = clampPercent(primaryPct);
  const d2 = clampPercent(secondaryPct);
  if (d2 === 0) return d1;
  const effective = (1 - (1 - d1 / 100) * (1 - d2 / 100)) * 100;
  return clampPercent(effective);
};

/**
 * Computes net store purchase cost per unit from gross rate/MRP and store discount %.
 */
export const computeNetUnitCost = (unitRate, storeDiscountPct = 0) => {
  const rate = Math.max(0, Number(unitRate) || 0);
  const d = clampPercent(storeDiscountPct);
  return round2(rate * (1 - d / 100));
};

/**
 * Recalculates preview invoice line net costs, line totals, and overall store discount summary.
 */
export const recalculateInvoicePreviewItems = (items = [], invoiceDiscountOverride = null) => {
  const safe = Array.isArray(items) ? items : [];
  let totalUnits = 0;
  let grossTotal = 0;
  let netTotal = 0;
  let matchedCount = 0;
  let unmatchedCount = 0;
  let selectedForStockCount = 0;

  const normalized = safe.map((item) => {
    const qty = Math.max(1, Math.floor(Number(item.quantity) || 0));
    const unitRate = Math.max(0, Number(item.unitRate ?? item.mrp ?? 0) || 0);
    const hasLineDisc = item.storeDiscountPercentage !== null
      && item.storeDiscountPercentage !== undefined
      && item.storeDiscountPercentage !== '';
    const effectiveDisc = hasLineDisc
      ? computeCombinedStoreDiscount(item.storeDiscountPercentage, item.secondaryDiscountPercentage)
      : (invoiceDiscountOverride !== null && invoiceDiscountOverride !== undefined && invoiceDiscountOverride !== ''
        ? clampPercent(invoiceDiscountOverride)
        : 0);

    const netUnitCost = item._customNetUnitCost !== undefined && item._customNetUnitCost !== null && item._customNetUnitCost !== ''
      ? Math.max(0, Number(item._customNetUnitCost) || 0)
      : (unitRate > 0 ? computeNetUnitCost(unitRate, effectiveDisc) : Math.max(0, Number(item.netUnitCost) || 0));

    const lineTotal = round2(qty * netUnitCost);
    const lineGross = unitRate > 0 ? round2(qty * unitRate) : lineTotal;

    const matched = Boolean(item.matched && item.productId);
    const activeForStock = matched || Boolean(item.createIfMissing);

    if (matched) matchedCount += 1;
    else unmatchedCount += 1;
    if (activeForStock) {
      selectedForStockCount += 1;
      totalUnits += qty;
      grossTotal = round2(grossTotal + lineGross);
      netTotal = round2(netTotal + lineTotal);
    }

    return {
      ...item,
      quantity: qty,
      unitRate,
      storeDiscountPercentage: effectiveDisc,
      netUnitCost: round2(netUnitCost),
      lineTotal,
      activeForStock
    };
  });

  const discountAmount = grossTotal > netTotal ? round2(grossTotal - netTotal) : 0;
  const effectiveDiscountPct = grossTotal > 0 && discountAmount > 0
    ? round2((discountAmount / grossTotal) * 100)
    : clampPercent(invoiceDiscountOverride ?? 0);

  return {
    items: normalized,
    totalUnits,
    grossTotal,
    discountAmount,
    netTotal,
    effectiveDiscountPct,
    matchedCount,
    unmatchedCount,
    selectedForStockCount
  };
};

/**
 * Builds payload matching backend DistributorInvoiceConfirmRequest.
 */
export const buildDistributorInvoiceConfirmPayload = ({ preview, header = {}, items = [] }) => {
  const recalculated = recalculateInvoicePreviewItems(items, header.storeDiscountPercentage);
  const included = recalculated.items.filter((item) => item.productId || item.createIfMissing);

  return {
    brandId: header.brandId ?? preview?.brandId,
    distributorId: header.distributorId ?? preview?.distributorId ?? null,
    supplierName: (header.supplierName ?? preview?.supplierName ?? '').trim() || null,
    invoiceNumber: (header.invoiceNumber ?? preview?.invoiceNumber ?? '').trim() || null,
    invoiceDate: (header.invoiceDate ?? preview?.invoiceDate) || null,
    fileName: preview?.fileName || 'distributor-invoice.pdf',
    fileSha256: preview?.fileSha256 || null,
    storeDiscountPercentage: header.storeDiscountPercentage !== undefined && header.storeDiscountPercentage !== ''
      ? clampPercent(header.storeDiscountPercentage)
      : recalculated.effectiveDiscountPct,
    notes: (header.notes || '').trim() || null,
    items: included.map((item) => ({
      productId: item.productId ?? null,
      sku: item.sku || null,
      hsnCode: item.hsnCode || null,
      productName: item.productName || item.matchedProductName || item.sku || 'Item',
      quantity: item.quantity,
      unitRate: item.unitRate,
      storeDiscountPercentage: item.storeDiscountPercentage,
      secondaryDiscountPercentage: item.secondaryDiscountPercentage ?? null,
      netUnitCost: item.netUnitCost,
      gstRate: item.gstRate ?? 18,
      lineTotal: item.lineTotal,
      createIfMissing: Boolean(!item.productId && item.createIfMissing)
    }))
  };
};

/**
 * Builds query params for the mobile Products tab so non-dealt Brand Catalogue items remain hidden by default.
 */
export const buildProductCatalogFilterParams = ({
  stockFilter = 'DEALT',
  brandId = null,
  categoryId = null,
  size = 80
} = {}) => ({
  size,
  ...(brandId ? { brandId } : {}),
  ...(categoryId ? { categoryId } : {}),
  ...(stockFilter === 'CATALOG' ? { isDealt: false } : { isDealt: true }),
  ...(stockFilter === 'IN_STOCK' ? { inStock: true } : {}),
  ...(stockFilter === 'LOW' ? { lowStock: true } : {})
});

export const calculateDistributorStockDeltas = (lines = []) => {
  const safeLines = Array.isArray(lines) ? lines : [];
  const validLines = [];
  const errors = [];
  let totalUnitsReceived = 0;
  let totalInvoiceAmount = 0;

  for (const line of safeLines) {
    const qtyResult = validateStockReceiveQuantity(line.receivedQuantity);
    if (!qtyResult.isValid) {
      errors.push(`${line.productName || line.sku || 'Item'}: ${qtyResult.error}`);
      continue;
    }
    const unitCost = Math.max(0, Number(line.unitCost ?? line.purchasePrice ?? 0) || 0);
    const currentStock = Number(line.currentStock ?? line.stockQuantity) || 0;
    const receivedQuantity = qtyResult.quantity;
    const newStock = computeNewStock(currentStock, receivedQuantity);
    const lineTotal = Math.round(receivedQuantity * unitCost * 100) / 100;

    totalUnitsReceived += receivedQuantity;
    totalInvoiceAmount = Math.round((totalInvoiceAmount + lineTotal) * 100) / 100;

    validLines.push({
      productId: line.productId,
      sku: line.sku || '',
      productName: line.productName || 'Product',
      currentStock,
      receivedQuantity,
      newStock,
      unitCost,
      lineTotal
    });
  }

  return {
    isValid: errors.length === 0 && validLines.length > 0,
    errors,
    lines: validLines,
    lineCount: validLines.length,
    totalUnitsReceived,
    totalInvoiceAmount
  };
};

const toLocalIsoDate = (date) => {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, '0');
  const d = String(date.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
};

const DAY_LABELS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];

/**
 * Computes a real 7-day sales bar dataset and today's sales summary from backend order records.
 */
export const formatDashboardSalesTrend = (orders = [], referenceDate = new Date(), days = 7) => {
  const safeOrders = Array.isArray(orders) ? orders : [];
  const buckets = [];
  const bucketMap = new Map();

  for (let offset = days - 1; offset >= 0; offset--) {
    const d = new Date(referenceDate.getFullYear(), referenceDate.getMonth(), referenceDate.getDate() - offset);
    const iso = toLocalIsoDate(d);
    const bucket = {
      date: iso,
      label: DAY_LABELS[d.getDay()],
      amount: 0,
      orderCount: 0
    };
    buckets.push(bucket);
    bucketMap.set(iso, bucket);
  }

  for (const order of safeOrders) {
    if (!order || String(order.status || '').toUpperCase() === 'CANCELLED') continue;
    const dateKey = String(order.orderDate || order.createdAt || '').slice(0, 10);
    const bucket = bucketMap.get(dateKey);
    if (bucket) {
      bucket.amount = Math.round((bucket.amount + (Number(order.total) || 0)) * 100) / 100;
      bucket.orderCount += 1;
    }
  }

  const maxAmount = Math.max(...buckets.map((b) => b.amount), 0);
  const todayBucket = buckets[buckets.length - 1] || { amount: 0, orderCount: 0 };

  return {
    days: buckets,
    maxAmount,
    todaySales: todayBucket.amount,
    todayOrderCount: todayBucket.orderCount
  };
};
