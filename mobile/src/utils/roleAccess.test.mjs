import test from 'node:test';
import assert from 'node:assert/strict';
import {
  canAccessPaymentLedger,
  canAccessQuickSale,
  canAddDistributorInvoice,
  canAddToQuotation,
  canCreateListResource,
  canDownloadOrderInvoice,
  canManageBrandCatalog,
  canViewFinancialReports
} from './roleAccess.js';

test('canCreateListResource gates ListScreen + button per role and resource', () => {
  // customers & orders: ADMIN, MANAGER, SALES allowed; WAREHOUSE denied
  for (const resource of ['customers', 'orders']) {
    assert.equal(canCreateListResource('ADMIN', resource), true);
    assert.equal(canCreateListResource('SUPER_ADMIN', resource), true);
    assert.equal(canCreateListResource('MANAGER', resource), true);
    assert.equal(canCreateListResource('SALES', resource), true);
    assert.equal(canCreateListResource(' sales ', resource), true);
    assert.equal(canCreateListResource('WAREHOUSE', resource), false);
    assert.equal(canCreateListResource(null, resource), false);
  }

  // brands: ADMIN, MANAGER allowed; SALES and WAREHOUSE denied
  assert.equal(canCreateListResource('ADMIN', 'brands'), true);
  assert.equal(canCreateListResource('SUPER_ADMIN', 'brands'), true);
  assert.equal(canCreateListResource('MANAGER', 'brands'), true);
  assert.equal(canCreateListResource('SALES', 'brands'), false);
  assert.equal(canCreateListResource('WAREHOUSE', 'brands'), false);

  // read-only / non-creatable resources
  assert.equal(canCreateListResource('ADMIN', 'payments'), false);
  assert.equal(canCreateListResource('ADMIN', 'products'), false);
});

test('canManageBrandCatalog and canViewFinancialReports allow only ADMIN and MANAGER', () => {
  for (const fn of [canManageBrandCatalog, canViewFinancialReports]) {
    assert.equal(fn('ADMIN'), true);
    assert.equal(fn('SUPER_ADMIN'), true);
    assert.equal(fn('MANAGER'), true);
    assert.equal(fn('SALES'), false);
    assert.equal(fn('WAREHOUSE'), false);
    assert.equal(fn(undefined), false);
  }
});

test('payment ledger, invoice download, quotation add, and Quick Sale allow ADMIN, MANAGER, SALES and deny WAREHOUSE', () => {
  for (const fn of [canAccessPaymentLedger, canDownloadOrderInvoice, canAddToQuotation, canAccessQuickSale]) {
    assert.equal(fn('ADMIN'), true);
    assert.equal(fn('SUPER_ADMIN'), true);
    assert.equal(fn('MANAGER'), true);
    assert.equal(fn('SALES'), true);
    assert.equal(fn('WAREHOUSE'), false);
    assert.equal(fn('warehouse'), false);
    assert.equal(fn(''), false);
  }
});

test('canAddDistributorInvoice allows ADMIN, MANAGER, WAREHOUSE and denies SALES', () => {
  assert.equal(canAddDistributorInvoice('ADMIN'), true);
  assert.equal(canAddDistributorInvoice('SUPER_ADMIN'), true);
  assert.equal(canAddDistributorInvoice('MANAGER'), true);
  assert.equal(canAddDistributorInvoice('WAREHOUSE'), true);
  assert.equal(canAddDistributorInvoice('SALES'), false);
  assert.equal(canAddDistributorInvoice(null), false);
});
