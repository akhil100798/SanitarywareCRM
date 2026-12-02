/**
 * Distributor Invoice Stock-In & Home 7-day sales chart helpers.
 */

import { computeNewStock, validateStockReceiveQuantity } from './opsValidation.js';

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
