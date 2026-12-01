import test from 'node:test';
import assert from 'node:assert/strict';
import {
  normalizeBrandMarginReport,
  normalizeDeadStockReport,
  normalizePaymentAgingReport
} from './reportMappers.js';

test('normalizePaymentAgingReport maps backend PaymentAgingReport DTO fields accurately', () => {
  const dtoPayload = {
    totalOutstanding: 125000,
    totalCustomers: 2,
    bucket0To30: 50000,
    bucket31To60: 30000,
    bucket61To90: 20000,
    bucket90Plus: 25000,
    items: [
      {
        customerId: 10,
        customerName: 'Apex Sanitary Contractors',
        customerType: 'CONTRACTOR',
        totalOutstanding: 85000,
        bucket0To30: 35000,
        bucket31To60: 25000,
        bucket61To90: 10000,
        bucket90Plus: 15000
      }
    ]
  };

  const normalized = normalizePaymentAgingReport(dtoPayload);
  assert.equal(normalized.totalOutstanding, 125000);
  assert.equal(normalized.bucket0To30, 50000);
  assert.equal(normalized.bucket90Plus, 25000);
  assert.equal(normalized.items.length, 1);
  assert.equal(normalized.items[0].totalOutstanding, 85000);
  assert.equal(normalized.items[0].bucket0To30, 35000);
  assert.equal(normalized.items[0].bucket31To60, 25000);
  assert.equal(normalized.items[0].bucket61To90, 10000);
  assert.equal(normalized.items[0].bucket90Plus, 15000);
});

test('normalizeDeadStockReport maps backend DeadStockReport DTO fields accurately', () => {
  const dtoPayload = {
    totalDormantProducts: 3,
    totalDormantStock: 42,
    totalDormantValue: 96000,
    items: [
      {
        productId: 201,
        productName: 'Concealed Cistern Tank',
        sku: 'CIS-201',
        brandName: 'Jaquar',
        currentStock: 12,
        stockValue: 36000,
        daysDormant: 95
      }
    ]
  };

  const normalized = normalizeDeadStockReport(dtoPayload);
  assert.equal(normalized.totalDormantProducts, 3);
  assert.equal(normalized.totalDormantValue, 96000);
  assert.equal(normalized.items.length, 1);
  assert.equal(normalized.items[0].currentStock, 12);
  assert.equal(normalized.items[0].stockValue, 36000);
  assert.equal(normalized.items[0].daysDormant, 95);
});

test('normalizeBrandMarginReport maps backend BrandMarginReport DTO fields accurately', () => {
  const dtoPayload = {
    totalRevenue: 500000,
    totalCost: 375000,
    totalGrossMargin: 125000,
    overallMarginPercentage: 25.0,
    items: [
      {
        brandId: 4,
        brandName: 'Kohler',
        unitsSold: 85,
        revenue: 320000,
        costOfGoodsSold: 224000,
        grossMargin: 96000,
        marginPercentage: 30.0
      }
    ]
  };

  const normalized = normalizeBrandMarginReport(dtoPayload);
  assert.equal(normalized.overallMarginPercentage, 25.0);
  assert.equal(normalized.items.length, 1);
  assert.equal(normalized.items[0].unitsSold, 85);
  assert.equal(normalized.items[0].revenue, 320000);
  assert.equal(normalized.items[0].marginPercentage, 30.0);
});
