import assert from 'node:assert/strict';
import test from 'node:test';
import {
  createOfflineSyncManager,
  getOfflineQueueItemDisplay,
  hasSyncedQueueItems
} from './offlineSyncManager.js';

const createMockStorage = () => {
  const store = new Map();
  return {
    async getItem(key) {
      return store.get(key) ?? null;
    },
    async setItem(key, value) {
      store.set(key, String(value));
    },
    async removeItem(key) {
      store.delete(key);
    },
    async clear() {
      store.clear();
    }
  };
};

test('caching master catalog persists products and customers with timestamp', async () => {
  const storage = createMockStorage();
  const manager = createOfflineSyncManager(storage);

  const sampleProducts = [
    { id: 101, name: 'Wall Hung Closet', sku: 'WHC-101', sellingPrice: 8500 },
    { id: 102, name: 'Brass Basin Mixer', sku: 'BBM-202', sellingPrice: 2800 }
  ];
  const sampleCustomers = [
    { id: 1, name: 'Vikram Mehta', phone: '9876543210', city: 'Mumbai' }
  ];

  let notified = false;
  manager.subscribe(() => { notified = true; });

  const result = await manager.cacheMasterData({ products: sampleProducts, customers: sampleCustomers });

  assert.equal(result.productCount, 2);
  assert.equal(result.customerCount, 1);
  assert.ok(result.syncedAt);
  assert.equal(notified, true);

  const cachedProducts = await manager.getCachedProducts();
  const cachedCustomers = await manager.getCachedCustomers();
  const lastSyncTime = await manager.getLastSyncTime();

  assert.equal(cachedProducts.length, 2);
  assert.equal(cachedProducts[0].name, 'Wall Hung Closet');
  assert.equal(cachedCustomers.length, 1);
  assert.equal(cachedCustomers[0].name, 'Vikram Mehta');
  assert.equal(lastSyncTime, result.syncedAt);
});

test('enqueueing quotations creates queue item with PENDING_SYNC status and line items', async () => {
  const storage = createMockStorage();
  const manager = createOfflineSyncManager(storage);

  const quoteForm = {
    customerId: 5,
    customerName: 'Aarav Sharma',
    customerPhone: '9123456789',
    quotationDate: '2026-11-18',
    validUntil: '2026-11-25',
    taxPercentage: 18,
    discount: 500,
    subtotal: 10000,
    taxAmount: 1710,
    total: 11210,
    notes: 'Basement bathroom fixture bundle',
    termsAndConditions: 'Standard 7 days validity',
    items: [
      {
        productId: 101,
        productName: 'Wall Hung Closet',
        productSku: 'WHC-101',
        quantity: 2,
        unitPrice: 5000,
        discountPercentage: 0,
        lineTotal: 10000
      }
    ]
  };

  const enqueued = await manager.enqueueQuotation(quoteForm);

  assert.ok(enqueued.localId.startsWith('offline-quo-'));
  assert.equal(enqueued.syncStatus, 'PENDING_SYNC');
  assert.equal(enqueued.items.length, 1);
  assert.equal(enqueued.total, 11210);

  const pendingCount = await manager.getPendingCount();
  assert.equal(pendingCount, 1);

  const queue = await manager.getQueue();
  assert.equal(queue.length, 1);
  assert.equal(queue[0].customerName, 'Aarav Sharma');
});

test('syncQueue uploads pending items and updates status to SYNCED with remote ID', async () => {
  const storage = createMockStorage();
  const manager = createOfflineSyncManager(storage);

  await manager.enqueueQuotation({
    customerId: 12,
    customerName: 'Priya Patel',
    subtotal: 5000,
    total: 5900,
    items: [{ productId: 201, productName: 'Sensor Tap', quantity: 1, unitPrice: 5000 }]
  });

  const mockQuotationService = {
    create: async (payload) => {
      assert.equal(payload.customerId, 12);
      assert.equal(payload.items.length, 1);
      assert.ok(payload.notes && payload.notes.includes('Offline Sync'));
      return {
        id: 777,
        quotationNumber: 'QUO-2026-0777'
      };
    }
  };

  const syncResult = await manager.syncQueue(mockQuotationService);

  assert.equal(syncResult.total, 1);
  assert.equal(syncResult.synced, 1);
  assert.equal(syncResult.failed, 0);

  const pendingCount = await manager.getPendingCount();
  assert.equal(pendingCount, 0);

  const queue = await manager.getQueue();
  assert.equal(queue[0].syncStatus, 'SYNCED');
  assert.equal(queue[0].remoteQuotationId, 777);
  assert.equal(queue[0].remoteQuotationNumber, 'QUO-2026-0777');
  assert.ok(queue[0].syncedAt);
});

test('syncQueue handles network failure and marks item as SYNC_ERROR with retry count', async () => {
  const storage = createMockStorage();
  const manager = createOfflineSyncManager(storage);

  await manager.enqueueQuotation({
    customerId: 99,
    customerName: 'Offline Builder',
    items: [{ productId: 301, quantity: 1, unitPrice: 2000 }]
  });

  const failingService = {
    create: async () => {
      const err = new Error('Network Connection Refused');
      err.response = { data: { message: 'Customer account inactive' } };
      throw err;
    }
  };

  const syncResult = await manager.syncQueue(failingService);

  assert.equal(syncResult.total, 1);
  assert.equal(syncResult.synced, 0);
  assert.equal(syncResult.failed, 1);

  const queue = await manager.getQueue();
  assert.equal(queue[0].syncStatus, 'SYNC_ERROR');
  assert.equal(queue[0].syncError, 'Customer account inactive');
  assert.equal(queue[0].retryCount, 1);
});

test('clearSyncedItems removes synced quotations while keeping pending/error items', async () => {
  const storage = createMockStorage();
  const manager = createOfflineSyncManager(storage);

  const item1 = await manager.enqueueQuotation({ customerId: 1, customerName: 'Item 1' });
  await manager.enqueueQuotation({ customerId: 2, customerName: 'Item 2' });

  // Manually mock one as synced
  const queue = await manager.getQueue();
  queue.find((i) => i.localId === item1.localId).syncStatus = 'SYNCED';
  await storage.setItem('@crm_offline_quotations_queue', JSON.stringify(queue));

  const remaining = await manager.clearSyncedItems();
  assert.equal(remaining.length, 1);
  assert.equal(remaining[0].customerName, 'Item 2');
});

test('forced offline mode toggles and persists state', async () => {
  const storage = createMockStorage();
  const manager = createOfflineSyncManager(storage);

  assert.equal(await manager.isForcedOffline(), false);

  await manager.setForcedOffline(true);
  assert.equal(await manager.isForcedOffline(), true);

  await manager.setForcedOffline(false);
  assert.equal(await manager.isForcedOffline(), false);
});

test('syncQueue flags HTTP 409 error as CONFLICT status without infinite loop', async () => {
  const storage = createMockStorage();
  const manager = createOfflineSyncManager(storage);

  const enqueued = await manager.enqueueQuotation({
    customerId: 44,
    customerName: 'Conflict Customer',
    items: [{ productId: 501, quantity: 2, unitPrice: 3000 }]
  });

  const conflictService = {
    create: async () => {
      const err = new Error('Quotation version conflict');
      err.response = { status: 409, data: { message: 'Customer already has an active quotation with duplicate SKU' } };
      throw err;
    }
  };

  const syncResult = await manager.syncQueue(conflictService);
  assert.equal(syncResult.failed, 1);
  assert.equal(syncResult.results[0].status, 'CONFLICT');

  const queue = await manager.getQueue();
  assert.equal(queue[0].syncStatus, 'CONFLICT');
  assert.equal(queue[0].syncError, 'Customer already has an active quotation with duplicate SKU');
  assert.equal(queue[0].retryCount, 1);

  // Subsequent syncQueue should skip CONFLICT items to avoid spamming server
  const secondSync = await manager.syncQueue(conflictService);
  assert.equal(secondSync.total, 0);

  // Resetting the item allows it to be retried
  await manager.resetQueueItem(enqueued.localId);
  const resetQueue = await manager.getQueue();
  assert.equal(resetQueue[0].syncStatus, 'PENDING_SYNC');
  assert.equal(resetQueue[0].retryCount, 0);
  assert.equal(resetQueue[0].syncError, null);
});

test('syncQueue marks items reaching max retry threshold as MAX_RETRIES_EXCEEDED', async () => {
  const storage = createMockStorage();
  const manager = createOfflineSyncManager(storage);

  await manager.enqueueQuotation({
    customerId: 55,
    customerName: 'Persistent Failing Item',
    items: [{ productId: 502, quantity: 1, unitPrice: 1000 }]
  });

  const failingService = {
    create: async () => {
      throw new Error('Continuous network failure');
    }
  };

  // Perform 4 retries (1..4 should remain SYNC_ERROR)
  for (let r = 1; r <= 4; r++) {
    const res = await manager.syncQueue(failingService);
    assert.equal(res.failed, 1);
    const q = await manager.getQueue();
    assert.equal(q[0].syncStatus, 'SYNC_ERROR');
    assert.equal(q[0].retryCount, r);
  }

  // 5th retry hits MAX_RETRIES_EXCEEDED
  const finalRes = await manager.syncQueue(failingService);
  assert.equal(finalRes.failed, 1);
  assert.equal(finalRes.results[0].status, 'MAX_RETRIES_EXCEEDED');

  const finalQueue = await manager.getQueue();
  assert.equal(finalQueue[0].syncStatus, 'MAX_RETRIES_EXCEEDED');
  assert.equal(finalQueue[0].retryCount, 5);

  // Subsequent syncQueue should skip items that exceeded max retries
  const subsequentSync = await manager.syncQueue(failingService);
  assert.equal(subsequentSync.total, 0);
});

test('getOfflineQueueItemDisplay and hasSyncedQueueItems read offlineSyncManager queue contract', async () => {
  const storage = createMockStorage();
  const manager = createOfflineSyncManager(storage);

  const enqueued = await manager.enqueueQuotation({
    customerId: 77,
    customerName: 'Metro Sanitary Builders',
    total: 24500,
    items: [
      { productId: 1, productName: 'Basin', quantity: 2, unitPrice: 5000 },
      { productId: 2, productName: 'Mixer', quantity: 1, unitPrice: 14500 }
    ]
  });

  const pendingDisplay = getOfflineQueueItemDisplay({
    ...enqueued,
    syncStatus: 'SYNC_ERROR',
    syncError: 'Gateway timeout'
  });

  assert.equal(pendingDisplay.customerName, 'Metro Sanitary Builders');
  assert.equal(pendingDisplay.createdAt, enqueued.createdAt);
  assert.equal(pendingDisplay.syncStatus, 'SYNC_ERROR');
  assert.equal(pendingDisplay.total, 24500);
  assert.equal(pendingDisplay.syncError, 'Gateway timeout');
  assert.equal(pendingDisplay.itemCount, 2);

  assert.equal(hasSyncedQueueItems([enqueued]), false);
  assert.equal(hasSyncedQueueItems([{ ...enqueued, syncStatus: 'SYNCED' }]), true);
  assert.equal(hasSyncedQueueItems([]), false);
});

test('syncQueue resolves Walk-in customer by phone/create and syncs Quick Sale bills via orderService + paymentService', async () => {
  const storage = createMockStorage();
  const manager = createOfflineSyncManager(storage);

  await manager.enqueueQuotation({
    customerId: null,
    customerName: 'Walk-in Buyer',
    customerPhone: '9876543210',
    taxPercentage: 18,
    discount: 0,
    subtotal: 1000,
    taxAmount: 180,
    total: 1180,
    notes: 'POS Quick Sale (UPI)',
    items: [{ productId: 10, productName: 'Closet', quantity: 1, unitPrice: 1000 }]
  });

  let createdCustPayload = null;
  let createdOrderPayload = null;
  let createdOrderKey = null;
  let createdPaymentPayload = null;

  const mockServices = {
    quotationService: { create: async () => { throw new Error('Should not create quotation for POS Quick Sale'); } },
    customerService: {
      search: async () => [],
      create: async (payload) => {
        createdCustPayload = payload;
        return { id: 404, ...payload };
      }
    },
    orderService: {
      create: async (payload, key) => {
        createdOrderPayload = payload;
        createdOrderKey = key;
        return { id: 888, orderNumber: 'ORD-2026-0888', total: 1180, balanceAmount: 1180 };
      }
    },
    paymentService: {
      create: async (payload) => {
        createdPaymentPayload = payload;
        return { id: 999 };
      }
    }
  };

  const result = await manager.syncQueue(mockServices, { includeMaxRetries: true });
  assert.equal(result.synced, 1);
  assert.equal(result.failed, 0);
  assert.equal(createdCustPayload.phoneNumber, '9876543210');
  assert.equal(createdOrderPayload.customerId, 404);
  assert.equal(createdOrderPayload.status, 'CONFIRMED');
  assert.ok(createdOrderKey.startsWith('offline-ord-'));
  assert.equal(createdPaymentPayload.orderId, 888);
  assert.equal(createdPaymentPayload.paymentMethod, 'UPI');
  assert.equal(createdPaymentPayload.amount, 1180);

  const queue = await manager.getQueue();
  assert.equal(queue[0].syncStatus, 'SYNCED');
  assert.equal(queue[0].remoteOrderId, 888);
  assert.equal(queue[0].remoteOrderNumber, 'ORD-2026-0888');
  assert.equal(getOfflineQueueItemDisplay(queue[0]).entryLabel, 'Quick Sale Bill');
});

test('syncQueue includeMaxRetries retries previously stuck MAX_RETRIES_EXCEEDED items and reuses 409 conflict phone customer', async () => {
  const storage = createMockStorage();
  const manager = createOfflineSyncManager(storage);

  const item = await manager.enqueueQuickSale({
    customerId: null,
    customerName: 'Repeat Walk-in',
    customerPhone: '+91 91234 56789',
    paymentMethod: 'CASH',
    subtotal: 500,
    taxAmount: 90,
    total: 590,
    notes: 'POS Quick Sale (CASH)',
    items: [{ productId: 11, productName: 'Trap', quantity: 1, unitPrice: 500 }]
  });

  // Simulate item previously stuck in MAX_RETRIES_EXCEEDED
  const rawQueue = await manager.getQueue();
  rawQueue[0].syncStatus = 'MAX_RETRIES_EXCEEDED';
  rawQueue[0].retryCount = 5;
  await storage.setItem('@crm_offline_quotations_queue', JSON.stringify(rawQueue));
  assert.equal(await manager.getPendingCount(), 1);

  let searchCalls = 0;
  const mockServices = {
    customerService: {
      search: async () => {
        searchCalls += 1;
        return searchCalls > 1 ? [{ id: 505, phoneNumber: '9123456789' }] : [];
      },
      create: async () => {
        const err = new Error('Conflict');
        err.response = { status: 409, data: { message: 'Phone number already exists' } };
        throw err;
      }
    },
    orderService: {
      create: async (payload) => {
        assert.equal(payload.customerId, 505);
        return { id: 707, orderNumber: 'ORD-707', total: 590, balanceAmount: 590 };
      }
    },
    paymentService: {
      create: async (payload) => {
        assert.equal(payload.paymentMethod, 'CASH');
        return { id: 1 };
      }
    }
  };

  const res = await manager.syncQueue(mockServices, { includeMaxRetries: true });
  assert.equal(res.synced, 1);
  assert.equal(res.results[0].remoteId, 707);
  const updated = await manager.getQueue();
  assert.equal(updated[0].localId, item.localId);
  assert.equal(updated[0].syncStatus, 'SYNCED');
});

test('syncQueue honors PARTIAL settlement amount when syncing offline quick sale', async () => {
  const storage = createMockStorage();
  const manager = createOfflineSyncManager(storage);

  await manager.enqueueQuickSale({
    customerMode: 'EXISTING',
    customerId: 42,
    customerName: 'Partial Customer',
    customerPhone: '9876500001',
    paymentMethod: 'UPI',
    settlementType: 'PARTIAL',
    paidAmount: 450,
    subtotal: 1000,
    taxAmount: 180,
    total: 1180,
    items: [{ productId: 101, productName: 'Wash Basin', quantity: 1, unitPrice: 1000 }]
  });

  let recordedPayment = null;
  const mockServices = {
    orderService: {
      create: async () => ({ id: 912, orderNumber: 'ORD-912', total: 1180, balanceAmount: 1180 })
    },
    paymentService: {
      create: async (payload) => {
        recordedPayment = payload;
        return { id: 33 };
      }
    }
  };

  const res = await manager.syncQueue(mockServices);
  assert.equal(res.synced, 1);
  assert.equal(recordedPayment.orderId, 912);
  assert.equal(recordedPayment.amount, 450);
  assert.equal(recordedPayment.paymentMethod, 'UPI');
});
