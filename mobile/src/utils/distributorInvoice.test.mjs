import assert from 'node:assert/strict';
import test from 'node:test';
import {
  buildDistributorInvoiceConfirmPayload,
  buildProductCatalogFilterParams,
  calculateDistributorStockDeltas,
  computeCombinedStoreDiscount,
  computeNetUnitCost,
  formatDashboardSalesTrend,
  recalculateInvoicePreviewItems
} from './distributorInvoice.js';

test('computeCombinedStoreDiscount calculates stacked store trade + cash discounts accurately', () => {
  assert.equal(computeCombinedStoreDiscount(25, 0), 25);
  assert.equal(computeCombinedStoreDiscount(25, 5), 28.75);
  assert.equal(computeCombinedStoreDiscount(30, 10), 37);
  assert.equal(computeCombinedStoreDiscount(-5, 0), 0);
  assert.equal(computeCombinedStoreDiscount(120, 0), 100);
});

test('computeNetUnitCost applies store purchase discount without modifying customer rates', () => {
  assert.equal(computeNetUnitCost(2500, 28.75), 1781.25);
  assert.equal(computeNetUnitCost(9000, 20), 7200);
});

test('recalculateInvoicePreviewItems excludes unflagged unmatched rows and totals active stock additions', () => {
  const result = recalculateInvoicePreviewItems([
    {
      productId: 101,
      matched: true,
      sku: 'T9830A1',
      productName: 'Extension Nipple',
      quantity: 10,
      unitRate: 2500,
      storeDiscountPercentage: 25,
      secondaryDiscountPercentage: 5
    },
    {
      productId: null,
      matched: false,
      sku: 'NEW-01',
      productName: 'Skipped Row',
      quantity: 3,
      unitRate: 1000,
      storeDiscountPercentage: 10,
      createIfMissing: false
    },
    {
      productId: null,
      matched: false,
      sku: 'NEW-02',
      productName: 'Opted-In New Dealt SKU',
      quantity: 2,
      unitRate: 1500,
      storeDiscountPercentage: 20,
      createIfMissing: true
    }
  ]);

  assert.equal(result.matchedCount, 1);
  assert.equal(result.unmatchedCount, 2);
  assert.equal(result.selectedForStockCount, 2);
  assert.equal(result.totalUnits, 12);
  assert.equal(result.items[0].netUnitCost, 1781.25);
  assert.equal(result.items[2].netUnitCost, 1200);
  assert.equal(result.netTotal, 20212.5);
});

test('buildDistributorInvoiceConfirmPayload includes matched and opted-in unmatched lines only', () => {
  const payload = buildDistributorInvoiceConfirmPayload({
    preview: {
      brandId: 10,
      distributorId: 30,
      fileName: 'inv-109.pdf',
      fileSha256: 'sha256hex'
    },
    header: {
      brandId: 10,
      invoiceNumber: 'INV-109',
      storeDiscountPercentage: '28.75'
    },
    items: [
      { productId: 101, matched: true, sku: 'T9830A1', hsnCode: '7307', productName: 'Nipple', quantity: 5, unitRate: 2500 },
      { productId: null, matched: false, sku: 'SKIP', productName: 'Unwanted', quantity: 1, unitRate: 100, createIfMissing: false },
      { productId: null, matched: false, sku: 'ADDME', hsnCode: '6910', productName: 'Closet', quantity: 2, unitRate: 5000, createIfMissing: true }
    ]
  });

  assert.equal(payload.brandId, 10);
  assert.equal(payload.invoiceNumber, 'INV-109');
  assert.equal(payload.items.length, 2);
  assert.equal(payload.items[0].productId, 101);
  assert.equal(payload.items[0].createIfMissing, false);
  assert.equal(payload.items[1].productId, null);
  assert.equal(payload.items[1].createIfMissing, true);
});

test('buildProductCatalogFilterParams hides non-dealt brand catalogue SKUs by default', () => {
  const defaultParams = buildProductCatalogFilterParams({ stockFilter: 'DEALT', brandId: 5 });
  assert.equal(defaultParams.isDealt, true);
  assert.equal(defaultParams.brandId, 5);

  const inStockParams = buildProductCatalogFilterParams({ stockFilter: 'IN_STOCK' });
  assert.equal(inStockParams.isDealt, true);
  assert.equal(inStockParams.inStock, true);

  const catalogParams = buildProductCatalogFilterParams({ stockFilter: 'CATALOG' });
  assert.equal(catalogParams.isDealt, false);
});

test('calculateDistributorStockDeltas computes exact stock deltas and invoice total', () => {
  const result = calculateDistributorStockDeltas([
    { productId: 1, sku: 'WC-01', productName: 'Wall Closet', currentStock: 5, receivedQuantity: '12', unitCost: 4200 },
    { productId: 2, sku: 'BM-02', productName: 'Basin Mixer', currentStock: 0, receivedQuantity: 8, unitCost: 1500 }
  ]);

  assert.equal(result.isValid, true);
  assert.equal(result.errors.length, 0);
  assert.equal(result.lineCount, 2);
  assert.equal(result.totalUnitsReceived, 20);
  assert.equal(result.totalInvoiceAmount, 62400);
  assert.equal(result.lines[0].newStock, 17);
  assert.equal(result.lines[1].newStock, 8);
});

test('calculateDistributorStockDeltas rejects zero, negative, or non-integer quantities', () => {
  const invalid = calculateDistributorStockDeltas([
    { productId: 1, sku: 'WC-01', productName: 'Wall Closet', currentStock: 5, receivedQuantity: '0', unitCost: 100 },
    { productId: 2, sku: 'BM-02', productName: 'Basin Mixer', currentStock: 3, receivedQuantity: '2.5', unitCost: 100 }
  ]);

  assert.equal(invalid.isValid, false);
  assert.equal(invalid.errors.length, 2);
  assert.equal(invalid.lineCount, 0);
});

test('formatDashboardSalesTrend aggregates 7-day non-cancelled orders and today totals', () => {
  const ref = new Date(2026, 11, 1); // 2026-12-01
  const orders = [
    { id: 1, orderDate: '2026-12-01', total: 12000, status: 'CONFIRMED' },
    { id: 2, orderDate: '2026-12-01', total: 8000, status: 'PAID' },
    { id: 3, orderDate: '2026-12-01', total: 99999, status: 'CANCELLED' },
    { id: 4, orderDate: '2026-11-30', total: 15000, status: 'CONFIRMED' },
    { id: 5, orderDate: '2026-11-20', total: 50000, status: 'CONFIRMED' } // outside 7-day window
  ];

  const trend = formatDashboardSalesTrend(orders, ref, 7);
  assert.equal(trend.days.length, 7);
  assert.equal(trend.todaySales, 20000);
  assert.equal(trend.todayOrderCount, 2);
  assert.equal(trend.maxAmount, 20000);
  assert.equal(trend.days[5].amount, 15000);
  assert.equal(trend.days[6].date, '2026-12-01');
});
