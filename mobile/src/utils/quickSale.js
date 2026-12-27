/**
 * Quick Sale POS calculation, WhatsApp GST bill formatting, and in-memory cart store.
 */

export const QUICK_SALE_PAYMENT_METHODS = [
  { key: 'UPI', label: 'UPI', apiMethod: 'UPI' },
  { key: 'CASH', label: 'Cash', apiMethod: 'CASH' },
  { key: 'CARD', label: 'Card', apiMethod: 'CREDIT_CARD' },
  { key: 'BANK_TRANSFER', label: 'Bank', apiMethod: 'BANK_TRANSFER' },
  { key: 'CREDIT', label: 'Credit', apiMethod: null }
];

export const mapQuickSalePaymentMethod = (chipKey) => {
  const normalized = String(chipKey || '').trim().toUpperCase();
  const match = QUICK_SALE_PAYMENT_METHODS.find((m) => m.key === normalized);
  return match ? match.apiMethod : null;
};

const round2 = (n) => Math.round((Number(n) || 0) * 100) / 100;

export const calculateQuickSaleLine = (item) => {
  const quantity = Math.max(0, Number(item?.quantity) || 0);
  const unitPrice = Math.max(0, Number(item?.unitPrice ?? item?.sellingPrice) || 0);
  const gstRate = Math.min(100, Math.max(0, Number(item?.gstRate ?? 18) || 0));
  const discountPercentage = Math.min(100, Math.max(0, Number(item?.discountPercentage) || 0));

  const gross = quantity * unitPrice;
  const discAmount = gross * (discountPercentage / 100);
  const taxableAmount = round2(gross - discAmount);
  const taxAmount = round2(taxableAmount * (gstRate / 100));
  const lineTotal = round2(taxableAmount + taxAmount);

  return {
    taxableAmount,
    taxAmount,
    gstRate,
    lineTotal
  };
};

const extractGstStateCode = (gstNumber) => {
  const cleaned = String(gstNumber || '').trim().toUpperCase();
  const match = /^(\d{2})/.exec(cleaned);
  return match ? match[1] : '';
};

const normalizeStateName = (state) => String(state || '').trim().toLowerCase();

/**
 * Determines whether a sale is inter-state (IGST) vs intra-state (CGST + SGST)
 * by comparing GSTIN 2-digit state codes first, then normalized state names.
 */
export const isInterStateSale = (storeSettings, customer) => {
  if (!storeSettings || !customer) return false;
  const storeCode = extractGstStateCode(storeSettings.gstNumber || storeSettings.gstin);
  const customerCode = extractGstStateCode(customer.gstNumber || customer.gstin);
  if (storeCode && customerCode) {
    return storeCode !== customerCode;
  }
  const storeState = normalizeStateName(storeSettings.state);
  const customerState = normalizeStateName(customer.state);
  if (storeState && customerState) {
    return storeState !== customerState;
  }
  return false;
};

export const formatSkuCountLabel = (count) => {
  const safe = Math.max(0, Number(count) || 0);
  return `${safe} ${safe === 1 ? 'SKU' : 'SKUs'}`;
};

export const calculateQuickSaleTotals = (items = [], retailDiscount = 0, options = {}) => {
  const safeItems = Array.isArray(items) ? items : [];
  const isInterState = Boolean(options?.isInterState);
  let itemCount = 0;
  let subtotal = 0;
  let lineTaxTotal = 0;

  for (const item of safeItems) {
    const qty = Math.max(0, Number(item?.quantity) || 0);
    if (qty <= 0) continue;
    const line = calculateQuickSaleLine(item);
    itemCount += qty;
    subtotal = round2(subtotal + line.taxableAmount);
    lineTaxTotal = round2(lineTaxTotal + line.taxAmount);
  }

  const discountAmount = Math.min(subtotal, Math.max(0, Number(retailDiscount) || 0));
  const totalTax = round2(lineTaxTotal);
  const igstAmount = isInterState ? totalTax : 0;
  const cgstAmount = isInterState ? 0 : round2(totalTax / 2);
  const sgstAmount = isInterState ? 0 : round2(totalTax - cgstAmount);
  const taxableAfterDiscount = round2(subtotal - discountAmount);
  const grandTotal = round2(Math.max(0, subtotal + totalTax - discountAmount));

  // Weighted effective GST % based on pre-discount subtotal (matches Order.calculateTotal())
  const effectiveTaxPercentage = subtotal > 0
    ? round2((totalTax / subtotal) * 100)
    : 18;

  return {
    itemCount,
    subtotal,
    discountAmount: round2(discountAmount),
    taxableAmount: taxableAfterDiscount,
    totalTax,
    isInterState,
    igstAmount,
    cgstAmount,
    sgstAmount,
    effectiveTaxPercentage,
    grandTotal
  };
};

/**
 * Reconcile displayed/paid receipt totals with authoritative server-returned order totals
 * when available so GstInvoiceModal and payment ledger never drift.
 */
export const reconcileReceiptTotals = (clientTotals = {}, serverOrder = null) => {
  if (!serverOrder || serverOrder.total === undefined || serverOrder.total === null) {
    return clientTotals;
  }
  const subtotal = round2(serverOrder.subtotal ?? clientTotals.subtotal);
  const discountAmount = round2(serverOrder.discount ?? clientTotals.discountAmount);
  const totalTax = round2(serverOrder.taxAmount ?? clientTotals.totalTax);
  const isInterState = Boolean(
    clientTotals.isInterState || Number(serverOrder.igstAmount) > 0
  );
  const igstAmount = isInterState ? round2(serverOrder.igstAmount ?? totalTax) : 0;
  const cgstAmount = isInterState ? 0 : round2(totalTax / 2);
  const sgstAmount = isInterState ? 0 : round2(totalTax - cgstAmount);
  const grandTotal = round2(serverOrder.total);

  return {
    ...clientTotals,
    subtotal,
    discountAmount,
    taxableAmount: round2(Math.max(0, subtotal - discountAmount)),
    totalTax,
    isInterState,
    igstAmount,
    cgstAmount,
    sgstAmount,
    effectiveTaxPercentage: Number(serverOrder.taxPercentage ?? clientTotals.effectiveTaxPercentage ?? 18),
    grandTotal,
    paidAmount: serverOrder.paidAmount !== undefined && serverOrder.paidAmount !== null
      ? round2(serverOrder.paidAmount)
      : clientTotals.paidAmount,
    balanceAmount: serverOrder.balanceAmount !== undefined && serverOrder.balanceAmount !== null
      ? round2(serverOrder.balanceAmount)
      : clientTotals.balanceAmount
  };
};

export const resolveBillingSettlement = ({
  paymentMethod = 'CASH',
  settlementType = 'FULL',
  partialAmountInput = '',
  grandTotal = 0
} = {}) => {
  const total = round2(Math.max(0, Number(grandTotal) || 0));
  if (paymentMethod === 'CREDIT') {
    return {
      mode: 'CREDIT',
      settlementType: 'CREDIT',
      payNow: 0,
      balanceDue: total,
      paymentStatus: 'UNPAID',
      valid: true,
      error: ''
    };
  }
  if (settlementType === 'PARTIAL') {
    const parsed = Number(partialAmountInput);
    if (!Number.isFinite(parsed) || parsed <= 0) {
      return {
        mode: paymentMethod,
        settlementType: 'PARTIAL',
        payNow: 0,
        balanceDue: total,
        paymentStatus: 'UNPAID',
        valid: false,
        error: 'Enter a partial payment amount greater than 0.'
      };
    }
    const payNow = round2(parsed);
    if (total > 0 && payNow > total) {
      return {
        mode: paymentMethod,
        settlementType: 'PARTIAL',
        payNow,
        balanceDue: 0,
        paymentStatus: 'PAID',
        valid: false,
        error: `Partial payment cannot exceed total bill INR ${total.toFixed(2)}.`
      };
    }
    const balanceDue = round2(Math.max(0, total - payNow));
    return {
      mode: paymentMethod,
      settlementType: balanceDue === 0 ? 'FULL' : 'PARTIAL',
      payNow,
      balanceDue,
      paymentStatus: balanceDue === 0 ? 'PAID' : 'PARTIAL',
      valid: true,
      error: ''
    };
  }
  return {
    mode: paymentMethod,
    settlementType: 'FULL',
    payNow: total,
    balanceDue: 0,
    paymentStatus: total > 0 ? 'PAID' : 'UNPAID',
    valid: true,
    error: ''
  };
};

export const normalizeIndianWhatsAppDigits = (phone) => {
  const digits = String(phone || '').replace(/\D/g, '');
  if (!digits) return '';
  if (digits.length === 10) return `91${digits}`;
  if (digits.length === 12 && digits.startsWith('91')) return digits;
  return digits;
};

export const formatWhatsAppBillMessage = ({
  orderNumber,
  customerName,
  items = [],
  totals,
  paymentMethod,
  paidAmount,
  balanceAmount,
  storeName = 'PravahDesk CRM'
}) => {
  const computed = totals || calculateQuickSaleTotals(items, 0);
  const lines = (items || []).map((item, idx) => {
    const line = calculateQuickSaleLine(item);
    return `${idx + 1}. ${item.name || item.productName} (${item.quantity} x INR ${Number(item.unitPrice ?? item.sellingPrice ?? 0).toFixed(2)}, GST ${line.gstRate}%): INR ${line.lineTotal.toFixed(2)}`;
  });

  const paid = paidAmount !== undefined && paidAmount !== null
    ? round2(paidAmount)
    : (paymentMethod === 'CREDIT' ? 0 : computed.grandTotal);
  const balance = balanceAmount !== undefined && balanceAmount !== null
    ? round2(balanceAmount)
    : round2(Math.max(0, computed.grandTotal - paid));

  let payLabel;
  if (paymentMethod === 'CREDIT' || paid <= 0) {
    payLabel = `CREDIT / UNPAID (Balance Due: INR ${balance.toFixed(2)})`;
  } else if (balance > 0) {
    payLabel = `PARTIAL via ${paymentMethod || 'CASH'} (Paid: INR ${paid.toFixed(2)} | Balance Due: INR ${balance.toFixed(2)})`;
  } else {
    payLabel = `PAID via ${paymentMethod || 'CASH'}`;
  }

  const taxLine = computed.isInterState || Number(computed.igstAmount) > 0
    ? `IGST: INR ${round2(computed.igstAmount ?? computed.totalTax).toFixed(2)}`
    : `CGST: INR ${computed.cgstAmount.toFixed(2)} | SGST: INR ${computed.sgstAmount.toFixed(2)}`;

  return [
    `*${storeName} — GST Tax Invoice*`,
    `Bill No: ${orderNumber || 'POS-BILL'}`,
    `Customer: ${customerName || 'Walk-in Customer'}`,
    '',
    '*Items:*',
    ...lines,
    '',
    `Subtotal: INR ${computed.subtotal.toFixed(2)}`,
    computed.discountAmount > 0 ? `Discount: -INR ${computed.discountAmount.toFixed(2)}` : null,
    taxLine,
    `*Grand Total: INR ${computed.grandTotal.toFixed(2)}*`,
    `Payment Status: ${payLabel}`,
    '',
    'Thank you for your business!'
  ]
    .filter((line) => line !== null)
    .join('\n');
};

export const buildWhatsAppBillUrl = (phone, message) => {
  const digits = normalizeIndianWhatsAppDigits(phone);
  const encoded = encodeURIComponent(message || '');
  return digits ? `https://wa.me/${digits}?text=${encoded}` : `https://wa.me/?text=${encoded}`;
};

export const createQuickSaleCartStore = () => {
  let items = [];
  const listeners = new Set();

  const notify = () => {
    listeners.forEach((listener) => {
      try {
        listener(items);
      } catch {
        // ignore listener errors
      }
    });
  };

  return {
    getItems: () => items,
    getItemCount: () => items.reduce((sum, i) => sum + (Number(i.quantity) || 0), 0),
    addProduct(product, qty = 1) {
      if (!product?.id) return items;
      const existingIdx = items.findIndex((i) => i.id === product.id);
      if (existingIdx >= 0) {
        const next = [...items];
        next[existingIdx] = {
          ...next[existingIdx],
          quantity: (Number(next[existingIdx].quantity) || 0) + qty
        };
        items = next;
      } else {
        items = [
          ...items,
          {
            id: product.id,
            sku: product.sku || '',
            name: product.name || 'Product',
            brandName: product.brandName || '',
            unitPrice: Number(product.sellingPrice ?? product.unitPrice ?? 0),
            gstRate: Number(product.gstRate ?? 18),
            hsnCode: product.hsnCode || '',
            stockQuantity: product.stockQuantity,
            unit: product.unit || 'Piece',
            quantity: qty,
            discountPercentage: 0
          }
        ];
      }
      notify();
      return items;
    },
    updateQuantity(productId, delta) {
      items = items
        .map((i) => (i.id === productId ? { ...i, quantity: (Number(i.quantity) || 0) + delta } : i))
        .filter((i) => i.quantity > 0);
      notify();
      return items;
    },
    updateDiscount(productId, discountPercentage, maxDiscountPercent, matchedScope) {
      const idx = items.findIndex((item) => item.id === productId);
      if (idx < 0) return items;
      items = [...items];
      items[idx] = { ...items[idx], discountPercentage, maxDiscountPercent, matchedScope };
      notify();
      return items;
    },
    removeProduct(productId) {
      items = items.filter((i) => i.id !== productId);
      notify();
      return items;
    },
    clear() {
      items = [];
      notify();
      return items;
    },
    subscribe(listener) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    }
  };
};

export const quickSaleCart = createQuickSaleCartStore();

export const createQuickSaleEvents = () => {
  const listeners = new Set();
  return {
    notifySaleCompleted(payload) {
      listeners.forEach((listener) => {
        try {
          listener(payload);
        } catch {
          // ignore listener errors
        }
      });
    },
    onSaleCompleted(listener) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    }
  };
};

export const quickSaleEvents = createQuickSaleEvents();
