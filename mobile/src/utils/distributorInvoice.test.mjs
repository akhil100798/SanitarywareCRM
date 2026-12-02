import assert from 'node:assert/strict';
import test from 'node:test';
import {
  calculateDistributorStockDeltas,
  formatDashboardSalesTrend
} from './distributorInvoice.js';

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
