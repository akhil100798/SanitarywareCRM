import AsyncStorage from '@react-native-async-storage/async-storage';
import { mapQuickSalePaymentMethod, normalizeIndianWhatsAppDigits } from './quickSale.js';

export const OFFLINE_STORAGE_KEYS = {
  PRODUCTS: '@crm_offline_products',
  CUSTOMERS: '@crm_offline_customers',
  QUEUE: '@crm_offline_quotations_queue',
  LAST_SYNC: '@crm_offline_last_sync',
  FORCED_OFFLINE: '@crm_offline_forced'
};

export const createOfflineSyncManager = (storage = AsyncStorage) => {
  const listeners = new Set();

  const notify = () => {
    listeners.forEach((listener) => {
      try {
        listener();
      } catch (err) {
        if (typeof console !== 'undefined' && console.error) {
          console.error('Error notifying sync listener', err);
        }
      }
    });
  };

  const safeJsonParse = (str, fallback) => {
    if (!str) return fallback;
    try {
      return JSON.parse(str);
    } catch {
      return fallback;
    }
  };

  return {
    async cacheMasterData({ products = [], customers = [] }) {
      const timestamp = new Date().toISOString();
      await Promise.all([
        storage.setItem(OFFLINE_STORAGE_KEYS.PRODUCTS, JSON.stringify(products)),
        storage.setItem(OFFLINE_STORAGE_KEYS.CUSTOMERS, JSON.stringify(customers)),
        storage.setItem(OFFLINE_STORAGE_KEYS.LAST_SYNC, timestamp)
      ]);
      notify();
      return {
        productCount: products.length,
        customerCount: customers.length,
        syncedAt: timestamp
      };
    },

    async getCachedProducts() {
      const data = await storage.getItem(OFFLINE_STORAGE_KEYS.PRODUCTS);
      return safeJsonParse(data, []);
    },

    async getCachedCustomers() {
      const data = await storage.getItem(OFFLINE_STORAGE_KEYS.CUSTOMERS);
      return safeJsonParse(data, []);
    },

    async getLastSyncTime() {
      return (await storage.getItem(OFFLINE_STORAGE_KEYS.LAST_SYNC)) || null;
    },

    async isForcedOffline() {
      const flag = await storage.getItem(OFFLINE_STORAGE_KEYS.FORCED_OFFLINE);
      return flag === 'true';
    },

    async setForcedOffline(forced) {
      if (forced) {
        await storage.setItem(OFFLINE_STORAGE_KEYS.FORCED_OFFLINE, 'true');
      } else {
        await storage.removeItem(OFFLINE_STORAGE_KEYS.FORCED_OFFLINE);
      }
      notify();
    },

    async getQueue() {
      const data = await storage.getItem(OFFLINE_STORAGE_KEYS.QUEUE);
      return safeJsonParse(data, []);
    },

    async getPendingCount() {
      const queue = await this.getQueue();
      return queue.filter(
        (item) =>
          item.syncStatus === 'PENDING_SYNC'
          || item.syncStatus === 'SYNC_ERROR'
          || item.syncStatus === 'MAX_RETRIES_EXCEEDED'
      ).length;
    },

    async enqueueQuickSale(form, extraInfo = {}) {
      return this.enqueueQuotation(
        {
          ...form,
          entryType: 'QUICK_SALE'
        },
        extraInfo
      );
    },

    async enqueueQuotation(form, extraInfo = {}) {
      const queue = await this.getQueue();
      const isQuickSale = form.entryType === 'QUICK_SALE'
        || String(form.notes || '').startsWith('POS Quick Sale');
      const localId = `${isQuickSale ? 'offline-sale' : 'offline-quo'}-${Date.now()}-${Math.random().toString(36).substring(2, 8)}`;
      const now = new Date().toISOString();

      const items = (form.items || []).map((item) => ({
        productId: item.productId,
        productName: item.productName || 'Unknown Product',
        productSku: item.productSku || '',
        quantity: Number(item.quantity) || 1,
        unitPrice: Number(item.unitPrice) || 0,
        discountPercentage: Number(item.discountPercentage) || 0,
        lineTotal: Number(item.lineTotal) || 0,
        notes: item.notes || ''
      }));

      const newRecord = {
        localId,
        entryType: isQuickSale ? 'QUICK_SALE' : 'QUOTATION',
        customerMode: form.customerMode || (form.customerId ? 'EXISTING' : 'WALK_IN'),
        customerId: form.customerId ?? null,
        customerName: form.customerName || extraInfo.customerName || 'Selected Customer',
        customerPhone: form.customerPhone || extraInfo.customerPhone || '',
        paymentMethod: form.paymentMethod || null,
        settlementType: form.settlementType || (form.paymentMethod === 'CREDIT' ? 'CREDIT' : 'FULL'),
        paidAmount: form.paidAmount !== undefined && form.paidAmount !== null
          ? Number(form.paidAmount) || 0
          : (form.paymentMethod === 'CREDIT' ? 0 : (Number(form.total) || 0)),
        quotationDate: form.quotationDate || now.substring(0, 10),
        validUntil: form.validUntil || now.substring(0, 10),
        taxPercentage: Number(form.taxPercentage) || 0,
        discount: Number(form.discount) || 0,
        subtotal: Number(form.subtotal) || 0,
        taxAmount: Number(form.taxAmount) || 0,
        total: Number(form.total) || 0,
        notes: form.notes || '',
        termsAndConditions: form.termsAndConditions || '',
        items,
        syncStatus: 'PENDING_SYNC',
        syncError: null,
        retryCount: 0,
        createdAt: now,
        syncedAt: null,
        remoteQuotationId: null,
        remoteQuotationNumber: null,
        remoteOrderId: null,
        remoteOrderNumber: null
      };

      queue.unshift(newRecord);
      await storage.setItem(OFFLINE_STORAGE_KEYS.QUEUE, JSON.stringify(queue));
      notify();
      return newRecord;
    },

    async removeQueueItem(localId) {
      const queue = await this.getQueue();
      const filtered = queue.filter((item) => item.localId !== localId);
      await storage.setItem(OFFLINE_STORAGE_KEYS.QUEUE, JSON.stringify(filtered));
      notify();
      return filtered;
    },

    async resetQueueItem(localId) {
      const queue = await this.getQueue();
      const item = queue.find((i) => i.localId === localId);
      if (item) {
        item.syncStatus = 'PENDING_SYNC';
        item.retryCount = 0;
        item.syncError = null;
        await storage.setItem(OFFLINE_STORAGE_KEYS.QUEUE, JSON.stringify(queue));
        notify();
      }
      return item;
    },

    async clearSyncedItems() {
      const queue = await this.getQueue();
      const pendingOnly = queue.filter((item) => item.syncStatus !== 'SYNCED');
      await storage.setItem(OFFLINE_STORAGE_KEYS.QUEUE, JSON.stringify(pendingOnly));
      notify();
      return pendingOnly;
    },

    async clearQueue() {
      await storage.removeItem(OFFLINE_STORAGE_KEYS.QUEUE);
      notify();
    },

    async syncQueue(apiOrServices, options = {}) {
      const services = typeof apiOrServices?.create === 'function'
        ? { quotationService: apiOrServices }
        : (apiOrServices || {});
      if (this._syncInFlight) {
        return this._syncInFlight;
      }

      const runSync = async () => {
      const {
        quotationService,
        customerService,
        orderService,
        paymentService
      } = services;
      const includeMaxRetries = Boolean(options?.includeMaxRetries);

      if (
        (!quotationService || typeof quotationService.create !== 'function')
        && (!orderService || typeof orderService.create !== 'function')
      ) {
        throw new Error('Valid quotationApiService with create method is required for sync.');
      }

      const isSyncable = (item) =>
        item.syncStatus === 'PENDING_SYNC'
        || item.syncStatus === 'SYNC_ERROR'
        || (includeMaxRetries && item.syncStatus === 'MAX_RETRIES_EXCEEDED');

      const queue = await this.getQueue();
      const pendingItems = queue.filter(isSyncable);

      if (pendingItems.length === 0) {
        return {
          total: 0,
          synced: 0,
          failed: 0,
          results: []
        };
      }

      let syncedCount = 0;
      let failedCount = 0;
      const results = [];
      const todayDate = new Date().toISOString().substring(0, 10);

      const resolveCustomerId = async (item) => {
        if (item.customerId) {
          return item.customerId;
        }
        const rawDigits = String(item.customerPhone || '').replace(/\D/g, '');
        const phone10 = rawDigits.length >= 10 ? rawDigits.slice(-10) : '';
        if (!phone10 || !customerService) {
          throw new Error('Customer account or 10-digit WhatsApp mobile is required to sync this draft.');
        }

        const findByPhone = async () => {
          const candidates = typeof customerService.search === 'function'
            ? await customerService.search(phone10, { size: 20 })
            : (typeof customerService.getActive === 'function' ? await customerService.getActive() : []);
          const list = Array.isArray(candidates) ? candidates : [];
          return list.find((c) => {
            const digits = normalizeIndianWhatsAppDigits(c?.phoneNumber || c?.phone || '');
            return digits.endsWith(phone10);
          });
        };

        const existing = await findByPhone();
        if (existing?.id) {
          return existing.id;
        }

        if (typeof customerService.create === 'function') {
          try {
            const created = await customerService.create({
              name: item.customerName || 'Walk-in Customer',
              phoneNumber: phone10,
              customerType: 'RETAIL',
              isActive: true
            });
            if (created?.id) {
              return created.id;
            }
          } catch (custErr) {
            if (custErr?.response?.status === 409) {
              const conflictMatch = await findByPhone();
              if (conflictMatch?.id) {
                return conflictMatch.id;
              }
            }
            throw custErr;
          }
        }

        throw new Error('Could not resolve customer record for offline draft.');
      };

      const inferQuickSalePaymentMode = (item) => {
        if (item.paymentMethod) {
          return item.paymentMethod;
        }
        const match = String(item.notes || '').match(/POS Quick Sale \(([^)]+)\)/i);
        return match ? match[1] : null;
      };

      for (let i = 0; i < queue.length; i++) {
        const item = queue[i];
        if (!isSyncable(item)) {
          continue;
        }

        item.syncStatus = 'SYNCING';
        item.syncError = null;

        const isQuickSale = item.entryType === 'QUICK_SALE'
          || String(item.notes || '').startsWith('POS Quick Sale');

        try {
          const resolvedCustomerId = await resolveCustomerId(item);
          item.customerId = resolvedCustomerId;

          if (isQuickSale && orderService && typeof orderService.create === 'function') {
            const salePaymentMode = inferQuickSalePaymentMode(item);
            const orderPayload = {
              customerId: resolvedCustomerId,
              orderDate: todayDate,
              deliveryDate: todayDate,
              status: 'CONFIRMED',
              taxPercentage: item.taxPercentage,
              discount: item.discount,
              shippingCharge: 0,
              notes: item.notes
                ? (item.notes.includes('[Offline Sync]') ? item.notes : `${item.notes}\n[Offline Sync: POS Quick Sale]`)
                : 'Quick Sale POS [Offline Sync]',
              items: (item.items || []).map((line) => ({
                productId: line.productId,
                quantity: Number(line.quantity) || 1,
                unitPrice: Number(line.unitPrice) || 0,
                discountPercentage: Number(line.discountPercentage) || 0
              }))
            };

            const orderKey = `offline-ord-${item.localId}`;
            const createdOrder = await orderService.create(orderPayload, orderKey);
            if (createdOrder?.id) {
              item.remoteOrderId = createdOrder.id;
              item.remoteOrderNumber = createdOrder.orderNumber;
              await storage.setItem(OFFLINE_STORAGE_KEYS.QUEUE, JSON.stringify(queue));
            }
            const apiPaymentMethod = mapQuickSalePaymentMethod(salePaymentMode);
            if (apiPaymentMethod && createdOrder?.id && paymentService && typeof paymentService.create === 'function') {
              const balanceCap = Number(createdOrder.balanceAmount ?? createdOrder.total ?? item.total ?? 0);
              const requestedPay = item.settlementType === 'PARTIAL' && Number(item.paidAmount) > 0
                ? Math.min(Number(item.paidAmount), balanceCap)
                : balanceCap;
              const payAmount = Math.round(requestedPay * 100) / 100;
              if (payAmount > 0) {
                await paymentService.create(
                  {
                    orderId: createdOrder.id,
                    paymentDate: todayDate,
                    amount: payAmount,
                    paymentMethod: apiPaymentMethod,
                    notes: item.settlementType === 'PARTIAL'
                      ? 'Counter Quick Sale partial offline sync settlement'
                      : 'Counter Quick Sale offline sync settlement'
                  },
                  `offline-pay-${item.localId}`
                );
              }
            }

            item.syncStatus = 'SYNCED';
            item.remoteOrderId = createdOrder.id;
            item.remoteOrderNumber = createdOrder.orderNumber;
            item.remoteQuotationNumber = createdOrder.orderNumber;
            item.syncedAt = new Date().toISOString();
            item.syncError = null;
            syncedCount++;
            results.push({ localId: item.localId, success: true, remoteId: createdOrder.id, type: 'ORDER' });
          } else {
            if (!quotationService || typeof quotationService.create !== 'function') {
              throw new Error('Quotation service is unavailable for syncing quotation draft.');
            }
            const safeValidUntil = item.validUntil && item.validUntil >= todayDate ? item.validUntil : todayDate;
            const payload = {
              customerId: resolvedCustomerId,
              quotationDate: item.quotationDate,
              validUntil: safeValidUntil,
              taxPercentage: item.taxPercentage,
              discount: item.discount,
              notes: item.notes
                ? (item.notes.includes('[Offline Sync]') ? item.notes : `${item.notes}\n[Offline Sync: Created in field outbox]`)
                : '[Offline Sync: Created in field outbox]',
              termsAndConditions: item.termsAndConditions,
              items: (item.items || []).map((line) => ({
                productId: line.productId,
                quantity: line.quantity,
                unitPrice: line.unitPrice,
                discountPercentage: line.discountPercentage,
                notes: line.notes || ''
              }))
            };

            const quotationKey = `offline-qtn-${item.localId}`;
            const created = await quotationService.create(payload, quotationKey);
            item.syncStatus = 'SYNCED';
            item.remoteQuotationId = created.id;
            item.remoteQuotationNumber = created.quotationNumber;
            item.syncedAt = new Date().toISOString();
            item.syncError = null;
            syncedCount++;
            results.push({ localId: item.localId, success: true, remoteId: created.id, type: 'QUOTATION' });
          }
        } catch (err) {
          const status = err?.response?.status;
          const message = err?.response?.data?.message || err?.message || 'Sync failed due to network or server error';
          if (status === 401) {
            item.syncStatus = 'PENDING_SYNC';
            item.syncError = 'Session expired. Sign in again to resume sync.';
            failedCount++;
            results.push({ localId: item.localId, success: false, error: item.syncError, status: 'AUTH_REQUIRED' });
            break;
          }
          const isConflict = status === 409;
          item.retryCount = (item.retryCount || 0) + 1;
          if (isConflict) {
            item.syncStatus = 'CONFLICT';
          } else if (item.retryCount >= 5) {
            item.syncStatus = 'MAX_RETRIES_EXCEEDED';
          } else {
            item.syncStatus = 'SYNC_ERROR';
          }
          item.syncError = message;
          failedCount++;
          results.push({ localId: item.localId, success: false, error: message, status: item.syncStatus });
        }
      }

      await storage.setItem(OFFLINE_STORAGE_KEYS.QUEUE, JSON.stringify(queue));
      if (syncedCount > 0) {
        await storage.setItem(OFFLINE_STORAGE_KEYS.LAST_SYNC, new Date().toISOString());
      }
      notify();

      return {
        total: pendingItems.length,
        synced: syncedCount,
        failed: failedCount,
        results
      };
      };

      this._syncInFlight = runSync().finally(() => {
        this._syncInFlight = null;
      });
      return this._syncInFlight;
    },

    subscribe(listener) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    }
  };
};

export const hasSyncedQueueItems = (queue = []) =>
  Array.isArray(queue) && queue.some((item) => (item?.syncStatus || item?.status) === 'SYNCED');

export const getOfflineQueueItemDisplay = (item = {}) => {
  const syncStatus = item.syncStatus || item.status || 'PENDING_SYNC';
  const createdAt = item.createdAt || item.enqueuedAt || null;
  const items = Array.isArray(item.items)
    ? item.items
    : (Array.isArray(item.payload?.items) ? item.payload.items : []);
  const total = item.total ?? item.payload?.total ?? 0;
  const syncError = item.syncError || item.error || null;
  const isQuickSale = item.entryType === 'QUICK_SALE'
    || String(item.notes || '').startsWith('POS Quick Sale');

  return {
    customerName: item.customerName || 'Offline Estimate',
    createdAt,
    syncStatus,
    total,
    syncError,
    itemCount: items.length,
    entryLabel: isQuickSale ? 'Quick Sale Bill' : 'Quotation',
    remoteRef: item.remoteOrderNumber || item.remoteQuotationNumber || null
  };
};

export const offlineSyncManager = createOfflineSyncManager(AsyncStorage);
