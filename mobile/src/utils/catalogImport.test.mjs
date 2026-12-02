import test from 'node:test';
import assert from 'node:assert/strict';
import { isCatalogPdfImportDisabled } from './catalogImport.js';

test('isCatalogPdfImportDisabled returns true when creates and updates sum to zero', () => {
  assert.equal(
    isCatalogPdfImportDisabled({
      createCount: 0,
      updateCount: 0,
      conflictCount: 493,
      importAllowed: false
    }),
    true
  );
  assert.equal(isCatalogPdfImportDisabled({ createCount: 0, updateCount: 0 }), true);
});

test('isCatalogPdfImportDisabled returns true when importAllowed is explicitly false', () => {
  assert.equal(
    isCatalogPdfImportDisabled({
      createCount: 5,
      updateCount: 0,
      importAllowed: false
    }),
    true
  );
});

test('isCatalogPdfImportDisabled returns false when creates or updates exist and importAllowed is not false', () => {
  assert.equal(
    isCatalogPdfImportDisabled({
      createCount: 10,
      updateCount: 0,
      importAllowed: true
    }),
    false
  );
  assert.equal(
    isCatalogPdfImportDisabled({
      createCount: 0,
      updateCount: 4,
      importAllowed: true
    }),
    false
  );
  assert.equal(isCatalogPdfImportDisabled(null), false);
});
