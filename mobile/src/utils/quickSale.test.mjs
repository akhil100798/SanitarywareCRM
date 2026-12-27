import assert from 'node:assert/strict';
import test from 'node:test';
import {
  buildWhatsAppBillUrl,
  calculateQuickSaleLine,
  calculateQuickSaleTotals,
  createQuickSaleCartStore,
  createQuickSaleEvents,
  formatSkuCountLabel,
  formatWhatsAppBillMessage,
  isInterStateSale,
  mapQuickSalePaymentMethod,
  reconcileReceiptTotals,
  resolveBillingSettlement
} from './quickSale.js';

test('mapQuickSalePaymentMethod maps POS chips to backend PaymentMethod enum', () => {
  assert.equal(mapQuickSalePaymentMethod('UPI'), 'UPI');
  assert.equal(mapQuickSalePaymentMethod('CASH'), 'CASH');
  assert.equal(mapQuickSalePaymentMethod('CARD'), 'CREDIT_CARD');
  assert.equal(mapQuickSalePaymentMethod('BANK_TRANSFER'), 'BANK_TRANSFER');
  assert.equal(mapQuickSalePaymentMethod('CREDIT'), null);
  assert.equal(mapQuickSalePaymentMethod('unknown'), null);
});

test('calculateQuickSaleLine and calculateQuickSaleTotals compute GST breakdown and retail discount', () => {
  const items = [
    { id: 1, name: 'Wall Hung Closet', unitPrice: 10000, quantity: 2, gstRate: 18 },
    { id: 2, name: 'Basin Mixer', unitPrice: 5000, quantity: 1, gstRate: 12 }
  ];

  const line1 = calculateQuickSaleLine(items[0]);
  assert.equal(line1.taxableAmount, 20000);
  assert.equal(line1.taxAmount, 3600);
  assert.equal(line1.lineTotal, 23600);

  const noDiscount = calculateQuickSaleTotals(items, 0);
  assert.equal(noDiscount.itemCount, 3);
  assert.equal(noDiscount.subtotal, 25000);
  assert.equal(noDiscount.totalTax, 4200); // 3600 + 600
  assert.equal(noDiscount.cgstAmount, 2100);
  assert.equal(noDiscount.sgstAmount, 2100);
  assert.equal(noDiscount.grandTotal, 29200);

  // Document-level retail discount matches Order.calculateTotal() & calculateDocumentTotals():
  // GST is calculated on line subtotals before subtracting the flat document discount.
  const withDiscount = calculateQuickSaleTotals(items, 2500);
  assert.equal(withDiscount.discountAmount, 2500);
  assert.equal(withDiscount.taxableAmount, 22500);
  assert.equal(withDiscount.totalTax, 4200);
  assert.equal(withDiscount.cgstAmount, 2100);
  assert.equal(withDiscount.sgstAmount, 2100);
  assert.equal(withDiscount.effectiveTaxPercentage, 16.8);
  assert.equal(withDiscount.grandTotal, 26700);

  // QA regression case: INR 824 @ 18% GST - INR 24 retail discount == INR 948.32 (0.00 delta vs backend)
  const qaTotals = calculateQuickSaleTotals(
    [{ id: 9, name: 'QA Fixture', unitPrice: 824, quantity: 1, gstRate: 18 }],
    24
  );
  assert.equal(qaTotals.subtotal, 824);
  assert.equal(qaTotals.totalTax, 148.32);
  assert.equal(qaTotals.discountAmount, 24);
  assert.equal(qaTotals.grandTotal, 948.32);

  // Authoritative server order values reconcile receipt breakdown cleanly
  const reconciled = reconcileReceiptTotals(qaTotals, {
    subtotal: 824,
    taxAmount: 148.32,
    discount: 24,
    taxPercentage: 18,
    total: 948.32
  });
  assert.equal(reconciled.grandTotal, 948.32);
  assert.equal(reconciled.totalTax, 148.32);
  assert.equal(reconciled.cgstAmount, 74.16);
  assert.equal(reconciled.sgstAmount, 74.16);
});

test('formatWhatsAppBillMessage and buildWhatsAppBillUrl produce valid encoded WhatsApp payload', () => {
  const items = [{ id: 1, name: 'Concealed Cistern', unitPrice: 4000, quantity: 2, gstRate: 18 }];
  const totals = calculateQuickSaleTotals(items, 0);
  const message = formatWhatsAppBillMessage({
    orderNumber: 'ORD-2026-0099',
    customerName: 'Aarav Contractors',
    items,
    totals,
    paymentMethod: 'UPI'
  });

  assert.match(message, /ORD-2026-0099/);
  assert.match(message, /Aarav Contractors/);
  assert.match(message, /CGST: INR 720\.00 \| SGST: INR 720\.00/);
  assert.match(message, /Grand Total: INR 9440\.00/);
  assert.match(message, /PAID via UPI/);

  const url = buildWhatsAppBillUrl('9876543210', message);
  assert.ok(url.startsWith('https://wa.me/919876543210?text='));
  assert.ok(url.includes(encodeURIComponent('ORD-2026-0099')));
});

test('createQuickSaleCartStore adds, increments, decrements, and clears items cleanly', () => {
  const store = createQuickSaleCartStore();
  let latestCount = 0;
  const unsub = store.subscribe(() => {
    latestCount = store.getItemCount();
  });

  store.addProduct({ id: 10, name: 'Tile Trim', sku: 'TT-10', sellingPrice: 500, gstRate: 18 }, 2);
  store.addProduct({ id: 10, name: 'Tile Trim', sku: 'TT-10', sellingPrice: 500, gstRate: 18 }, 1);
  assert.equal(store.getItems().length, 1);
  assert.equal(store.getItemCount(), 3);
  assert.equal(latestCount, 3);

  store.updateQuantity(10, -2);
  assert.equal(store.getItemCount(), 1);
  store.updateQuantity(10, -1);
  assert.equal(store.getItems().length, 0);

  store.addProduct({ id: 11, name: 'Shower Head', sku: 'SH-11', sellingPrice: 1200 }, 2);
  store.clear();
  assert.equal(store.getItemCount(), 0);
  unsub();
});

test('resolveBillingSettlement handles FULL, PARTIAL, CREDIT and invalid partial amounts', () => {
  const full = resolveBillingSettlement({
    paymentMethod: 'UPI',
    settlementType: 'FULL',
    grandTotal: 5000
  });
  assert.equal(full.valid, true);
  assert.equal(full.payNow, 5000);
  assert.equal(full.balanceDue, 0);
  assert.equal(full.paymentStatus, 'PAID');

  const partial = resolveBillingSettlement({
    paymentMethod: 'CASH',
    settlementType: 'PARTIAL',
    partialAmountInput: '1500.50',
    grandTotal: 5000
  });
  assert.equal(partial.valid, true);
  assert.equal(partial.settlementType, 'PARTIAL');
  assert.equal(partial.payNow, 1500.5);
  assert.equal(partial.balanceDue, 3499.5);
  assert.equal(partial.paymentStatus, 'PARTIAL');

  const credit = resolveBillingSettlement({
    paymentMethod: 'CREDIT',
    settlementType: 'PARTIAL',
    partialAmountInput: '100',
    grandTotal: 5000
  });
  assert.equal(credit.valid, true);
  assert.equal(credit.payNow, 0);
  assert.equal(credit.balanceDue, 5000);
  assert.equal(credit.paymentStatus, 'UNPAID');

  const zeroPartial = resolveBillingSettlement({
    paymentMethod: 'UPI',
    settlementType: 'PARTIAL',
    partialAmountInput: '0',
    grandTotal: 5000
  });
  assert.equal(zeroPartial.valid, false);

  const overPartial = resolveBillingSettlement({
    paymentMethod: 'UPI',
    settlementType: 'PARTIAL',
    partialAmountInput: '5500',
    grandTotal: 5000
  });
  assert.equal(overPartial.valid, false);
});

test('formatWhatsAppBillMessage renders PARTIAL paid and balance breakdown', () => {
  const items = [{ id: 1, name: 'Concealed Cistern', unitPrice: 4000, quantity: 2, gstRate: 18 }];
  const totals = calculateQuickSaleTotals(items, 0);
  const message = formatWhatsAppBillMessage({
    orderNumber: 'ORD-2026-0100',
    customerName: 'Ramesh Traders',
    items,
    totals,
    paymentMethod: 'UPI',
    paidAmount: 2500,
    balanceAmount: 6940
  });

  assert.match(message, /PARTIAL via UPI \(Paid: INR 2500\.00 \| Balance Due: INR 6940\.00\)/);
});

test('isInterStateSale, IGST totals, WhatsApp IGST formatting, SKU plural, and sale events', () => {
  assert.equal(
    isInterStateSale({ gstNumber: '36AABCM1111A1Z5', state: 'Telangana' }, { gstNumber: '27AAACM1111A1Z5', state: 'Maharashtra' }),
    true
  );
  assert.equal(
    isInterStateSale({ gstNumber: '36AABCM1111A1Z5', state: 'Telangana' }, { gstNumber: '36AAACI1111A1Z5', state: 'Telangana' }),
    false
  );
  assert.equal(isInterStateSale({ state: 'Telangana' }, { state: 'Karnataka' }), true);
  assert.equal(isInterStateSale({ state: 'Telangana' }, null), false);

  const items = [{ id: 1, name: 'Basin', unitPrice: 1000, quantity: 1, gstRate: 18 }];
  const igstTotals = calculateQuickSaleTotals(items, 0, { isInterState: true });
  assert.equal(igstTotals.isInterState, true);
  assert.equal(igstTotals.igstAmount, 180);
  assert.equal(igstTotals.cgstAmount, 0);
  assert.equal(igstTotals.sgstAmount, 0);

  const reconciled = reconcileReceiptTotals(igstTotals, {
    subtotal: 1000,
    taxAmount: 180,
    discount: 0,
    taxPercentage: 18,
    total: 1180
  });
  assert.equal(reconciled.isInterState, true);
  assert.equal(reconciled.igstAmount, 180);
  assert.equal(reconciled.cgstAmount, 0);
  assert.equal(reconciled.sgstAmount, 0);

  const msg = formatWhatsAppBillMessage({
    orderNumber: 'ORD-IGST-1',
    customerName: 'Mumbai Buyer',
    items,
    totals: igstTotals,
    paymentMethod: 'UPI'
  });
  assert.match(msg, /IGST: INR 180\.00/);
  assert.doesNotMatch(msg, /CGST:/);

  assert.equal(formatSkuCountLabel(0), '0 SKUs');
  assert.equal(formatSkuCountLabel(1), '1 SKU');
  assert.equal(formatSkuCountLabel(2), '2 SKUs');

  const events = createQuickSaleEvents();
  let notified = 0;
  const unsub = events.onSaleCompleted(() => { notified++; });
  events.notifySaleCompleted({ id: 1 });
  unsub();
  events.notifySaleCompleted({ id: 2 });
  assert.equal(notified, 1);
});
