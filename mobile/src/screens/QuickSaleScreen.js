import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  ActivityIndicator,
  Alert,
  FlatList,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  TouchableOpacity,
  View
} from 'react-native';
import { useFocusEffect } from '@react-navigation/native';
import {
  AlertTriangle,
  Barcode,
  Check,
  Minus,
  Plus,
  Receipt,
  Search,
  Trash2,
  User,
  UserPlus,
  X,
  Zap
} from 'lucide-react-native';
import { api, getErrorMessage } from '../api/client';
import { customerService, discountRuleService, orderService, paymentService, productService } from '../api/services';
import { AnimatedBottomSheet, ScalePressable, StaggeredFadeSlide } from '../components/AnimatedPrimitives';
import AppHeader from '../components/AppHeader';
import GstInvoiceModal from '../components/GstInvoiceModal';
import OfflineSyncBanner from '../components/OfflineSyncBanner';
import Screen from '../components/Screen';
import { EmptyView } from '../components/StateViews';
import StatusPill from '../components/StatusPill';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';
import { typography } from '../theme/tokens';
import { formatMoney, todayIso } from '../utils/formatters';
import { offlineSyncManager } from '../utils/offlineSyncManager';
import {
  calculateQuickSaleLine,
  calculateQuickSaleTotals,
  formatSkuCountLabel,
  isInterStateSale,
  mapQuickSalePaymentMethod,
  QUICK_SALE_PAYMENT_METHODS,
  quickSaleCart,
  quickSaleEvents,
  reconcileReceiptTotals,
  resolveBillingSettlement
} from '../utils/quickSale';
import { canAccessQuickSale } from '../utils/roleAccess';

const QuickSaleScreen = ({ navigation }) => {
  const { user } = useAuth();
  const { colors } = useTheme();
  const isAuthorized = canAccessQuickSale(user?.role);

  const [cartItems, setCartItems] = useState(() => quickSaleCart.getItems());
  const [products, setProducts] = useState([]);
  const [remoteSearchProducts, setRemoteSearchProducts] = useState(null);
  const [customers, setCustomers] = useState([]);
  const [searchQuery, setSearchQuery] = useState('');
  const [barcodeInput, setBarcodeInput] = useState('');
  const [lookingUpBarcode, setLookingUpBarcode] = useState(false);

  const [customerMode, setCustomerMode] = useState('WALK_IN'); // 'WALK_IN' | 'EXISTING'
  const [walkInName, setWalkInName] = useState('Walk-in Customer');
  const [walkInPhone, setWalkInPhone] = useState('');
  const [selectedCustomer, setSelectedCustomer] = useState(null);
  const [showCustomerModal, setShowCustomerModal] = useState(false);
  const [customerSearch, setCustomerSearch] = useState('');
  const [remoteSearchCustomers, setRemoteSearchCustomers] = useState(null);
  const [loadingCustomers, setLoadingCustomers] = useState(false);

  const [retailDiscount, setRetailDiscount] = useState('0');
  const [paymentMethod, setPaymentMethod] = useState('UPI');
  const [settlementType, setSettlementType] = useState('FULL');
  const [partialAmount, setPartialAmount] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const submittingRef = useRef(false);
  const [storeSettings, setStoreSettings] = useState(null);
  const [receipt, setReceipt] = useState(null);
  const [showReceipt, setShowReceipt] = useState(false);

  useEffect(() => {
    const unsub = quickSaleCart.subscribe((next) => setCartItems([...next]));
    return () => unsub();
  }, []);

  const loadCatalogAndCustomers = useCallback(async () => {
    if (!isAuthorized) return;
    try {
      setLoadingCustomers(true);
      const [prods, custs, settingsRes] = await Promise.all([
        productService.getProducts({ size: 80, isDealt: true }),
        customerService.getActive(),
        api.get('/settings').catch(() => null)
      ]);
      const prodList = Array.isArray(prods) ? prods : [];
      const custList = Array.isArray(custs) ? custs : [];
      setProducts(prodList);
      setCustomers(custList);
      if (settingsRes?.data) {
        setStoreSettings(settingsRes.data);
      }
      offlineSyncManager.cacheMasterData({ products: prodList, customers: custList }).catch(() => {});
    } catch {
      const [cachedProds, cachedCusts] = await Promise.all([
        offlineSyncManager.getCachedProducts(),
        offlineSyncManager.getCachedCustomers()
      ]);
      if (cachedProds?.length) setProducts(cachedProds);
      if (cachedCusts?.length) setCustomers(cachedCusts);
    } finally {
      setLoadingCustomers(false);
    }
  }, [isAuthorized]);

  useFocusEffect(
    useCallback(() => {
      loadCatalogAndCustomers();
    }, [loadCatalogAndCustomers])
  );

  const isInterState = useMemo(
    () => (customerMode === 'EXISTING' ? isInterStateSale(storeSettings, selectedCustomer) : false),
    [customerMode, storeSettings, selectedCustomer]
  );

  const totals = useMemo(
    () => calculateQuickSaleTotals(cartItems, retailDiscount, { isInterState }),
    [cartItems, retailDiscount, isInterState]
  );

  const settlementPreview = useMemo(
    () => resolveBillingSettlement({
      paymentMethod,
      settlementType,
      partialAmountInput: partialAmount,
      grandTotal: totals.grandTotal
    }),
    [paymentMethod, settlementType, partialAmount, totals.grandTotal]
  );

  const addProductWithDiscount = async (product) => {
    quickSaleCart.addProduct(product, 1);
    const activeCustomerId = customerMode === 'EXISTING' ? selectedCustomer?.id : undefined;
    try {
      const rule = await discountRuleService.resolve(product.id, activeCustomerId);
      quickSaleCart.updateDiscount(product.id, rule.discountPercent ?? 0, rule.maxDiscountPercent, rule.matchedScope);
    } catch { /* Keep a zero discount when offline; the backend remains authoritative. */ }
  };

  const refreshCartDiscounts = async (customerId) => {
    await Promise.all(cartItems.map(async (item) => {
      try {
        const rule = await discountRuleService.resolve(item.id, customerId);
        quickSaleCart.updateDiscount(item.id, rule.discountPercent ?? 0, rule.maxDiscountPercent, rule.matchedScope);
      } catch { /* Keep the last resolved values when offline. */ }
    }));
  };

  useEffect(() => {
    if (!isAuthorized) return undefined;
    const trimmed = searchQuery.trim();
    if (!trimmed) {
      setRemoteSearchProducts(null);
      return undefined;
    }

    let cancelled = false;
    const timer = setTimeout(async () => {
      try {
        const res = await productService.searchProducts(trimmed, { isActive: true, isDealt: true, size: 25 });
        if (!cancelled && Array.isArray(res)) {
          setRemoteSearchProducts(res);
        }
      } catch {
        if (!cancelled) {
          setRemoteSearchProducts(null);
        }
      }
    }, 300);

    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [isAuthorized, searchQuery]);

  const matchingProducts = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    if (!q) return products.slice(0, 8);
    if (Array.isArray(remoteSearchProducts)) {
      return remoteSearchProducts.slice(0, 15);
    }
    return products
      .filter((p) => {
        const name = String(p.name || '').toLowerCase();
        const sku = String(p.sku || '').toLowerCase();
        const barcode = String(p.barcode || '').toLowerCase();
        const brand = String(p.brandName || '').toLowerCase();
        return name.includes(q) || sku.includes(q) || barcode.includes(q) || brand.includes(q);
      })
      .slice(0, 10);
  }, [products, remoteSearchProducts, searchQuery]);

  useEffect(() => {
    if (!isAuthorized || !showCustomerModal) return undefined;
    const trimmed = customerSearch.trim();
    if (!trimmed) {
      setRemoteSearchCustomers(null);
      return undefined;
    }

    let cancelled = false;
    const timer = setTimeout(async () => {
      try {
        setLoadingCustomers(true);
        const res = await customerService.search(trimmed, { size: 30 });
        if (!cancelled && Array.isArray(res)) {
          setRemoteSearchCustomers(res);
        }
      } catch {
        if (!cancelled) {
          setRemoteSearchCustomers(null);
        }
      } finally {
        if (!cancelled) {
          setLoadingCustomers(false);
        }
      }
    }, 300);

    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [customerSearch, isAuthorized, showCustomerModal]);

  const filteredCustomers = useMemo(() => {
    const q = customerSearch.trim().toLowerCase();
    if (!q) return customers;
    if (Array.isArray(remoteSearchCustomers)) {
      return remoteSearchCustomers;
    }
    return customers.filter(
      (c) =>
        String(c.name || '').toLowerCase().includes(q) ||
        String(c.phoneNumber || '').includes(q) ||
        String(c.company || '').toLowerCase().includes(q)
    );
  }, [customers, customerSearch, remoteSearchCustomers]);

  const handleBarcodeQuickAdd = async () => {
    const code = barcodeInput.trim();
    if (!code || lookingUpBarcode) return;

    const normalizedCode = code.toLowerCase();
    const localMatch = products.find(
      (p) =>
        String(p.barcode || '').toLowerCase() === normalizedCode ||
        String(p.sku || '').toLowerCase() === normalizedCode
    );
    if (localMatch) {
      addProductWithDiscount(localMatch);
      setBarcodeInput('');
      return;
    }

    try {
      setLookingUpBarcode(true);
      let found = null;
      try {
        found = await productService.getByBarcode(code);
      } catch {
        found = null;
      }
      if (!found?.id) {
        const searchMatches = await productService.searchProducts(code, { isActive: true, size: 15 });
        const list = Array.isArray(searchMatches) ? searchMatches : [];
        found =
          list.find(
            (p) =>
              String(p.sku || '').toLowerCase() === normalizedCode ||
              String(p.barcode || '').toLowerCase() === normalizedCode
          ) || (list.length === 1 ? list[0] : null);
      }
      if (found?.id) {
        addProductWithDiscount(found);
        setBarcodeInput('');
      } else {
        Alert.alert('Not Found', `No product matches barcode or SKU "${code}".`);
      }
    } catch {
      Alert.alert('Not Found', `No product matches barcode or SKU "${code}".`);
    } finally {
      setLookingUpBarcode(false);
    }
  };

  const validateCustomerInput = () => {
    if (customerMode === 'EXISTING') {
      if (!selectedCustomer?.id) {
        throw new Error('Please choose an existing customer or switch to Walk-in.');
      }
      return;
    }
    const cleanPhone = walkInPhone.replace(/\D/g, '');
    if (cleanPhone.length < 10) {
      throw new Error('Enter a valid 10-digit WhatsApp mobile number for the Walk-in customer.');
    }
  };

  const resolveCustomerForSale = async () => {
    if (customerMode === 'EXISTING') {
      if (!selectedCustomer?.id) {
        throw new Error('Please choose an existing customer or switch to Walk-in.');
      }
      return {
        customerId: selectedCustomer.id,
        customerName: selectedCustomer.name,
        customerPhone: selectedCustomer.phoneNumber || ''
      };
    }

    const cleanName = walkInName.trim() || 'Walk-in Customer';
    const cleanPhone = walkInPhone.replace(/\D/g, '');
    if (cleanPhone.length < 10) {
      throw new Error('Enter a valid 10-digit WhatsApp mobile number for the Walk-in customer.');
    }
    const phone10 = cleanPhone.slice(-10);

    const existingLocal = customers.find((c) => String(c.phoneNumber || '').replace(/\D/g, '').endsWith(phone10));
    if (existingLocal) {
      return {
        customerId: existingLocal.id,
        customerName: existingLocal.name,
        customerPhone: existingLocal.phoneNumber
      };
    }

    const findRemoteCustomer = async () => {
      try {
        const searched = await customerService.search(phone10, { size: 15 });
        return (Array.isArray(searched) ? searched : []).find((c) =>
          String(c.phoneNumber || '').replace(/\D/g, '').endsWith(phone10)
        );
      } catch {
        return null;
      }
    };

    const remoteMatch = await findRemoteCustomer();
    if (remoteMatch?.id) {
      return {
        customerId: remoteMatch.id,
        customerName: remoteMatch.name,
        customerPhone: remoteMatch.phoneNumber || phone10
      };
    }

    try {
      const created = await customerService.create({
        name: cleanName,
        phoneNumber: phone10,
        customerType: 'RETAIL',
        isActive: true
      });
      return {
        customerId: created.id,
        customerName: created.name,
        customerPhone: created.phoneNumber
      };
    } catch (custErr) {
      if (custErr?.response?.status === 409) {
        const conflictCustomer = await findRemoteCustomer();
        if (conflictCustomer?.id) {
          return {
            customerId: conflictCustomer.id,
            customerName: conflictCustomer.name,
            customerPhone: conflictCustomer.phoneNumber || phone10
          };
        }
      }
      throw custErr;
    }
  };

  const handleCompleteSale = async () => {
    if (submittingRef.current) return;
    if (!cartItems.length) {
      Alert.alert('Empty Cart', 'Add at least one product before completing the sale.');
      return;
    }

    try {
      validateCustomerInput();
    } catch (validationErr) {
      Alert.alert('Customer Required', validationErr.message);
      return;
    }

    if (paymentMethod !== 'CREDIT' && settlementType === 'PARTIAL' && !settlementPreview.valid) {
      Alert.alert('Invalid Partial Payment', settlementPreview.error);
      return;
    }

    submittingRef.current = true;
    try {
      setSubmitting(true);
      const snapshotItems = [...cartItems];
      const snapshotTotals = { ...totals };
      const snapshotSettlement = resolveBillingSettlement({
        paymentMethod,
        settlementType,
        partialAmountInput: partialAmount,
        grandTotal: snapshotTotals.grandTotal
      });
      const forcedOffline = await offlineSyncManager.isForcedOffline();

      const customerPhoneDisplay =
        customerMode === 'EXISTING' ? (selectedCustomer?.phoneNumber || '') : walkInPhone.replace(/\D/g, '').slice(-10);
      const customerNameDisplay =
        customerMode === 'EXISTING' ? selectedCustomer?.name : walkInName.trim() || 'Walk-in Customer';
      const activeCustomerId = customerMode === 'EXISTING' ? (selectedCustomer?.id || null) : null;
      const activeStoreName = user?.storeName || 'Sanitaryware CRM';

      const enqueueOfflineSaleDraft = async () => {
        await offlineSyncManager.enqueueQuickSale({
          customerMode,
          customerId: activeCustomerId,
          customerName: customerNameDisplay,
          customerPhone: customerPhoneDisplay,
          paymentMethod,
          settlementType: snapshotSettlement.settlementType,
          paidAmount: snapshotSettlement.payNow,
          taxPercentage: snapshotTotals.effectiveTaxPercentage,
          discount: snapshotTotals.discountAmount,
          subtotal: snapshotTotals.subtotal,
          taxAmount: snapshotTotals.totalTax,
          total: snapshotTotals.grandTotal,
          notes: `POS Quick Sale (${paymentMethod})`,
          items: snapshotItems.map((item) => ({
            productId: item.id,
            productName: item.name,
            productSku: item.sku,
            quantity: item.quantity,
            unitPrice: item.unitPrice,
            discountPercentage: item.discountPercentage || 0,
            lineTotal: calculateQuickSaleLine(item).lineTotal
          }))
        });
        quickSaleCart.clear();
        setRetailDiscount('0');
        setSettlementType('FULL');
        setPartialAmount('');
        setReceipt({
          order: { orderNumber: `POS-OFFLINE-${Date.now().toString().slice(-5)}` },
          items: snapshotItems,
          totals: snapshotTotals,
          customerName: customerNameDisplay,
          customerPhone: customerPhoneDisplay,
          paymentMethod,
          paidAmount: snapshotSettlement.payNow,
          balanceAmount: snapshotSettlement.balanceDue,
          storeName: activeStoreName,
          isOfflineDraft: true
        });
        setShowReceipt(true);
      };

      if (forcedOffline) {
        await enqueueOfflineSaleDraft();
        return;
      }

      let resolvedCustomer;
      let createdOrder;
      try {
        resolvedCustomer = await resolveCustomerForSale();

        const orderPayload = {
          customerId: resolvedCustomer.customerId,
          orderDate: todayIso(),
          deliveryDate: todayIso(),
          status: 'CONFIRMED',
          taxPercentage: snapshotTotals.effectiveTaxPercentage,
          discount: snapshotTotals.discountAmount,
          shippingCharge: 0,
          notes: `Quick Sale POS (${paymentMethod})`,
          items: snapshotItems.map((item) => ({
            productId: item.id,
            quantity: Number(item.quantity) || 1,
            unitPrice: Number(item.unitPrice) || 0,
            discountPercentage: Number(item.discountPercentage) || 0
          }))
        };

        const orderKey = `pos-ord-${resolvedCustomer.customerId}-${Date.now()}`;
        createdOrder = await orderService.create(orderPayload, orderKey);
      } catch (onlineErr) {
        const isTransportError = Boolean(onlineErr?.isAxiosError || onlineErr?.request)
          && (!onlineErr?.response
            || onlineErr?.code === 'ECONNABORTED'
            || onlineErr?.code === 'ETIMEDOUT'
            || /network\s*error|timeout/i.test(String(onlineErr?.message || '')));
        if (isTransportError) {
          await enqueueOfflineSaleDraft();
          Alert.alert(
            'Saved to Offline Outbox',
            'Network connection was lost during checkout. Your bill has been queued cleanly in the Offline Outbox.'
          );
          return;
        }
        throw onlineErr;
      }

      const authoritativeTotals = reconcileReceiptTotals(snapshotTotals, createdOrder);
      const authoritativeSettlement = resolveBillingSettlement({
        paymentMethod,
        settlementType: snapshotSettlement.settlementType,
        partialAmountInput: partialAmount,
        grandTotal: authoritativeTotals.grandTotal
      });
      const apiPaymentMethod = mapQuickSalePaymentMethod(paymentMethod);
      let paymentWarning = '';
      let actualPaidAmount = Number(createdOrder?.paidAmount || 0);
      let actualBalanceAmount = Number(createdOrder?.balanceAmount ?? authoritativeTotals.grandTotal);

      if (apiPaymentMethod && createdOrder?.id) {
        const payAmount = authoritativeSettlement.settlementType === 'PARTIAL'
          ? Math.min(authoritativeSettlement.payNow, Number(createdOrder.balanceAmount ?? createdOrder.total ?? authoritativeTotals.grandTotal))
          : Number(createdOrder.balanceAmount ?? createdOrder.total ?? authoritativeTotals.grandTotal);
        if (payAmount > 0) {
          try {
            await paymentService.create(
              {
                orderId: createdOrder.id,
                paymentDate: todayIso(),
                amount: payAmount,
                paymentMethod: apiPaymentMethod,
                notes: authoritativeSettlement.settlementType === 'PARTIAL'
                  ? 'Counter Quick Sale partial payment settlement'
                  : 'Counter Quick Sale immediate settlement'
              },
              `pos-${createdOrder.id}-${Date.now()}`
            );
            actualPaidAmount = Math.round((actualPaidAmount + payAmount) * 100) / 100;
            actualBalanceAmount = Math.max(0, Math.round((authoritativeTotals.grandTotal - actualPaidAmount) * 100) / 100);
          } catch (payErr) {
            paymentWarning = getErrorMessage(payErr);
          }
        }
      }

      quickSaleCart.clear();
      setRetailDiscount('0');
      setSettlementType('FULL');
      setPartialAmount('');
      loadCatalogAndCustomers().catch(() => {});
      quickSaleEvents.notifySaleCompleted(createdOrder);

      setReceipt({
        order: {
          ...createdOrder,
          paidAmount: actualPaidAmount,
          balanceAmount: actualBalanceAmount
        },
        items: snapshotItems,
        totals: authoritativeTotals,
        customerName: resolvedCustomer.customerName,
        customerPhone: resolvedCustomer.customerPhone,
        paymentMethod,
        paidAmount: actualPaidAmount,
        balanceAmount: actualBalanceAmount,
        storeName: activeStoreName,
        isOfflineDraft: false
      });
      setShowReceipt(true);
      if (paymentWarning) {
        Alert.alert(
          'Order Saved (Payment Pending)',
          `Bill ${createdOrder.orderNumber || `#${createdOrder.id}`} was saved, but payment recording failed: ${paymentWarning}. You can record payment from Orders.`
        );
      }
    } catch (err) {
      Alert.alert('Checkout Failed', getErrorMessage(err));
    } finally {
      submittingRef.current = false;
      setSubmitting(false);
    }
  };

  if (!isAuthorized) {
    return (
      <Screen padded={false}>
        <AppHeader title="Quick Sale POS" subtitle="Counter Billing" />
        <EmptyView
          icon={AlertTriangle}
          title="Access Restricted"
          message="Retail billing and POS checkout are restricted to SUPER_ADMIN, ADMIN, MANAGER, and SALES roles."
        />
      </Screen>
    );
  }

  return (
    <Screen padded={false}>
      <AppHeader
        title="Quick Sale"
        subtitle="Counter POS & GST Billing"
        showThemeToggle
        rightAction={
          cartItems.length > 0 ? (
            <TouchableOpacity
              onPress={() => quickSaleCart.clear()}
              style={styles.clearAction}
              accessibilityLabel="Clear cart"
            >
              <Trash2 size={16} color="#FFFFFF" />
            </TouchableOpacity>
          ) : null
        }
      />
      <OfflineSyncBanner navigation={navigation} />

      <ScrollView
        style={{ flex: 1 }}
        contentContainerStyle={styles.scrollContent}
        showsVerticalScrollIndicator={false}
      >
        {/* Barcode / SKU Quick Add + Search */}
        <StaggeredFadeSlide index={0}>
          <View style={[styles.card, { backgroundColor: colors.surface, borderColor: colors.border }]}>
            <View style={styles.barcodeRow}>
              <View style={[styles.inputBox, { backgroundColor: colors.background, borderColor: colors.border, flex: 1 }]}>
                <Barcode size={16} color={colors.primary} />
                <TextInput
                  placeholder="Scan or type Barcode / SKU..."
                  placeholderTextColor={colors.muted}
                  value={barcodeInput}
                  onChangeText={setBarcodeInput}
                  onSubmitEditing={handleBarcodeQuickAdd}
                  autoCapitalize="characters"
                  style={[styles.inputField, typography.mono, { color: colors.text }]}
                />
              </View>
              <ScalePressable
                onPress={handleBarcodeQuickAdd}
                disabled={lookingUpBarcode}
                style={[styles.quickAddBtn, { backgroundColor: colors.primary }]}
              >
                {lookingUpBarcode ? (
                  <ActivityIndicator size="small" color="#FFFFFF" />
                ) : (
                  <>
                    <Plus size={15} color="#FFFFFF" />
                    <Text style={styles.quickAddBtnText}>Add</Text>
                  </>
                )}
              </ScalePressable>
            </View>

            <View style={[styles.inputBox, { backgroundColor: colors.background, borderColor: colors.border, marginTop: 8 }]}>
              <Search size={15} color={colors.muted} />
              <TextInput
                placeholder="Search catalog fixtures by name, SKU, brand..."
                placeholderTextColor={colors.muted}
                value={searchQuery}
                onChangeText={setSearchQuery}
                style={[styles.inputField, { color: colors.text }]}
              />
            </View>

            {/* Quick Pick Horizontal Catalog Strip */}
            <ScrollView horizontal showsHorizontalScrollIndicator={false} style={styles.catalogStrip}>
              {matchingProducts.map((prod) => (
                <ScalePressable
                  key={prod.id}
                  onPress={() => addProductWithDiscount(prod)}
                  style={[
                    styles.catalogChip,
                    { backgroundColor: colors.background, borderColor: colors.border }
                  ]}
                >
                  <Text style={[styles.catalogChipName, { color: colors.text }]} numberOfLines={1}>
                    {prod.name}
                  </Text>
                  <Text style={[styles.catalogChipMeta, typography.mono, { color: colors.primary }]}>
                    {formatMoney(prod.sellingPrice)}
                  </Text>
                  <Text style={[styles.catalogChipStock, { color: colors.muted }]}>
                    {prod.sku} • Stock {prod.stockQuantity ?? 0}
                  </Text>
                </ScalePressable>
              ))}
            </ScrollView>
          </View>
        </StaggeredFadeSlide>

        {/* Cart Items */}
        <StaggeredFadeSlide index={1}>
          <View style={[styles.card, { backgroundColor: colors.surface, borderColor: colors.border }]}>
            <View style={styles.cardHeaderRow}>
              <View style={styles.titleIconRow}>
                <Zap size={16} color={colors.primary} />
                <Text style={[styles.cardTitle, { color: colors.text }]}>
                  Billing Cart ({totals.itemCount})
                </Text>
              </View>
              <StatusPill label={formatSkuCountLabel(cartItems.length)} type="info" size="sm" />
            </View>

            {cartItems.length === 0 ? (
              <View style={styles.emptyCart}>
                <Text style={[styles.emptyCartText, { color: colors.muted }]}>
                  Tap any product above or enter a SKU/barcode to start billing.
                </Text>
              </View>
            ) : (
              cartItems.map((item) => {
                const line = calculateQuickSaleLine(item);
                return (
                  <View key={item.id} style={[styles.cartRow, { borderTopColor: colors.borderLight }]}>
                    <View style={{ flex: 1, marginRight: 8 }}>
                      <Text style={[styles.cartItemName, { color: colors.text }]} numberOfLines={1}>
                        {item.name}
                      </Text>
                      <Text style={[styles.cartItemMeta, typography.mono, { color: colors.muted }]}>
                        {item.sku} • {formatMoney(item.unitPrice)} + {line.gstRate}% GST
                      </Text>
                      {item.maxDiscountPercent != null && <Text style={{ color: colors.muted, fontSize: 11 }}>Suggested {item.discountPercentage}% · max {item.maxDiscountPercent}%</Text>}
                    </View>

                    <View style={[styles.stepper, { backgroundColor: colors.background, borderColor: colors.border }]}>
                      <TouchableOpacity
                        onPress={() => quickSaleCart.updateQuantity(item.id, -1)}
                        style={styles.stepBtn}
                        accessibilityLabel="Decrease quantity"
                      >
                        <Minus size={14} color={colors.text} />
                      </TouchableOpacity>
                      <Text style={[styles.stepVal, typography.tabularNumber, { color: colors.text }]}>
                        {item.quantity}
                      </Text>
                      <TouchableOpacity
                        onPress={() => quickSaleCart.updateQuantity(item.id, 1)}
                        style={styles.stepBtn}
                        accessibilityLabel="Increase quantity"
                      >
                        <Plus size={14} color={colors.primary} />
                      </TouchableOpacity>
                    </View>

                    <Text style={[styles.cartLineTotal, typography.tabularNumber, { color: colors.text }]}>
                      {formatMoney(line.lineTotal)}
                    </Text>
                  </View>
                );
              })
            )}
          </View>
        </StaggeredFadeSlide>

        {/* Customer & Payment Selector */}
        <StaggeredFadeSlide index={2}>
          <View style={[styles.card, { backgroundColor: colors.surface, borderColor: colors.border }]}>
            <Text style={[styles.cardTitle, { color: colors.text, marginBottom: 10 }]}>Customer & Billing</Text>

            <View style={styles.segmentRow}>
              <TouchableOpacity
                onPress={() => setCustomerMode('WALK_IN')}
                style={[
                  styles.segmentBtn,
                  {
                    backgroundColor: customerMode === 'WALK_IN' ? colors.primary : colors.background,
                    borderColor: customerMode === 'WALK_IN' ? colors.primary : colors.border
                  }
                ]}
              >
                <UserPlus size={14} color={customerMode === 'WALK_IN' ? '#FFFFFF' : colors.text} />
                <Text style={[styles.segmentText, { color: customerMode === 'WALK_IN' ? '#FFFFFF' : colors.text }]}>
                  Walk-in Customer
                </Text>
              </TouchableOpacity>

              <TouchableOpacity
                onPress={() => {
                  setCustomerMode('EXISTING');
                  setShowCustomerModal(true);
                  if (customers.length === 0) {
                    loadCatalogAndCustomers();
                  }
                }}
                style={[
                  styles.segmentBtn,
                  {
                    backgroundColor: customerMode === 'EXISTING' ? colors.primary : colors.background,
                    borderColor: customerMode === 'EXISTING' ? colors.primary : colors.border
                  }
                ]}
              >
                <User size={14} color={customerMode === 'EXISTING' ? '#FFFFFF' : colors.text} />
                <Text style={[styles.segmentText, { color: customerMode === 'EXISTING' ? '#FFFFFF' : colors.text }]}>
                  Existing Account
                </Text>
              </TouchableOpacity>
            </View>

            {customerMode === 'WALK_IN' ? (
              <View style={styles.walkInGrid}>
                <TextInput
                  placeholder="Customer Name"
                  placeholderTextColor={colors.muted}
                  value={walkInName}
                  onChangeText={setWalkInName}
                  style={[styles.smallInput, { backgroundColor: colors.background, borderColor: colors.border, color: colors.text }]}
                />
                <TextInput
                  placeholder="10-digit WhatsApp Mobile *"
                  placeholderTextColor={colors.muted}
                  keyboardType="phone-pad"
                  maxLength={13}
                  value={walkInPhone}
                  onChangeText={setWalkInPhone}
                  style={[styles.smallInput, typography.mono, { backgroundColor: colors.background, borderColor: colors.border, color: colors.text }]}
                />
              </View>
            ) : (
              <TouchableOpacity
                onPress={() => setShowCustomerModal(true)}
                style={[styles.selectedCustBox, { backgroundColor: colors.background, borderColor: colors.border }]}
              >
                <View style={{ flex: 1 }}>
                  <Text style={[styles.selectedCustName, { color: colors.text }]}>
                    {selectedCustomer?.name || 'Tap to choose customer'}
                  </Text>
                  <Text style={[styles.selectedCustMeta, typography.mono, { color: colors.muted }]}>
                    {selectedCustomer?.phoneNumber || 'Search CRM customers'}
                  </Text>
                </View>
                <Text style={[styles.changeLink, { color: colors.primary }]}>Change</Text>
              </TouchableOpacity>
            )}

            <Text style={[styles.fieldLabel, { color: colors.muted, marginTop: 12 }]}>Payment Mode</Text>
            <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={styles.payChipsRow}>
              {QUICK_SALE_PAYMENT_METHODS.map((pm) => {
                const active = paymentMethod === pm.key;
                return (
                  <TouchableOpacity
                    key={pm.key}
                    onPress={() => {
                      setPaymentMethod(pm.key);
                      if (pm.key === 'CREDIT') {
                        setSettlementType('FULL');
                        setPartialAmount('');
                      }
                    }}
                    style={[
                      styles.payChip,
                      {
                        backgroundColor: active ? colors.primarySubtle : colors.background,
                        borderColor: active ? colors.primary : colors.border
                      }
                    ]}
                  >
                    <Text style={[styles.payChipText, { color: active ? colors.primary : colors.textSecondary }]}>
                      {pm.label}
                    </Text>
                  </TouchableOpacity>
                );
              })}
            </ScrollView>

            {paymentMethod !== 'CREDIT' && (
              <View style={styles.settlementSection}>
                <Text style={[styles.fieldLabel, { color: colors.muted, marginTop: 10 }]}>Settlement Option</Text>
                <View style={styles.settlementRow}>
                  {[
                    { key: 'FULL', label: 'Full Payment' },
                    { key: 'PARTIAL', label: 'Partial Payment' }
                  ].map((opt) => {
                    const active = settlementType === opt.key;
                    return (
                      <TouchableOpacity
                        key={opt.key}
                        onPress={() => {
                          setSettlementType(opt.key);
                          if (opt.key === 'PARTIAL' && !partialAmount && totals.grandTotal > 0) {
                            setPartialAmount(String(Math.round(totals.grandTotal * 0.5)));
                          }
                        }}
                        style={[
                          styles.settlementChip,
                          {
                            backgroundColor: active ? colors.primarySubtle : colors.background,
                            borderColor: active ? colors.primary : colors.border
                          }
                        ]}
                      >
                        <Text style={[styles.payChipText, { color: active ? colors.primary : colors.textSecondary }]}>
                          {opt.label}
                        </Text>
                      </TouchableOpacity>
                    );
                  })}
                </View>

                {settlementType === 'PARTIAL' && (
                  <View style={[styles.partialBox, { backgroundColor: colors.background, borderColor: colors.border }]}>
                    <View style={styles.partialHeaderRow}>
                      <Text style={[styles.fieldLabel, { color: colors.muted }]}>Amount Paying Now (INR)</Text>
                      <View style={styles.presetChipsRow}>
                        {[25, 50, 75].map((pct) => (
                          <TouchableOpacity
                            key={pct}
                            onPress={() => setPartialAmount(String(Math.round((totals.grandTotal * pct) / 100)))}
                            style={[styles.presetChip, { borderColor: colors.border, backgroundColor: colors.surface }]}
                          >
                            <Text style={[styles.presetChipText, { color: colors.primary }]}>{pct}%</Text>
                          </TouchableOpacity>
                        ))}
                      </View>
                    </View>
                    <View style={styles.partialInputRow}>
                      <TextInput
                        value={partialAmount}
                        onChangeText={setPartialAmount}
                        keyboardType="numeric"
                        placeholder="Enter amount paid now"
                        placeholderTextColor={colors.muted}
                        style={[
                          styles.partialInput,
                          typography.mono,
                          { backgroundColor: colors.surface, borderColor: colors.border, color: colors.text }
                        ]}
                      />
                      <View style={styles.partialBalanceCol}>
                        <Text style={[styles.fieldLabel, { color: colors.muted }]}>Balance Due</Text>
                        <Text style={[styles.partialBalanceVal, typography.tabularNumber, { color: colors.danger }]}>
                          {formatMoney(settlementPreview.balanceDue)}
                        </Text>
                      </View>
                    </View>
                  </View>
                )}
              </View>
            )}

            <View style={[styles.discountRow, { borderTopColor: colors.borderLight }]}>
              <Text style={[styles.fieldLabel, { color: colors.muted }]}>Retail Discount (INR)</Text>
              <TextInput
                value={retailDiscount}
                onChangeText={setRetailDiscount}
                keyboardType="numeric"
                style={[
                  styles.discountInput,
                  typography.mono,
                  { backgroundColor: colors.background, borderColor: colors.border, color: colors.text }
                ]}
              />
            </View>
          </View>
        </StaggeredFadeSlide>

        {/* GST Summary + Complete Sale CTA */}
        <StaggeredFadeSlide index={3}>
          <View style={[styles.card, { backgroundColor: colors.surface, borderColor: colors.border }]}>
            <View style={styles.summaryLine}>
              <Text style={[styles.summaryLabel, { color: colors.muted }]}>Taxable Subtotal</Text>
              <Text style={[styles.summaryVal, typography.tabularNumber, { color: colors.text }]}>
                {formatMoney(totals.subtotal)}
              </Text>
            </View>
            <View style={styles.summaryLine}>
              <Text style={[styles.summaryLabel, { color: colors.muted }]}>
                {totals.isInterState ? 'IGST' : 'CGST + SGST'}
              </Text>
              <Text style={[styles.summaryVal, typography.tabularNumber, { color: colors.text }]}>
                {formatMoney(totals.totalTax)}
              </Text>
            </View>
            <View style={[styles.grandTotalLine, { borderTopColor: colors.border }]}>
              <Text style={[styles.grandLabel, { color: colors.text }]}>Net Payable</Text>
              <Text style={[styles.grandVal, typography.tabularNumber, { color: colors.primary }]}>
                {formatMoney(totals.grandTotal)}
              </Text>
            </View>
            {(settlementPreview.settlementType === 'PARTIAL' || paymentMethod === 'CREDIT') && totals.grandTotal > 0 && (
              <View style={{ marginTop: 6 }}>
                <View style={styles.summaryLine}>
                  <Text style={[styles.summaryLabel, { color: colors.muted }]}>Paying Now</Text>
                  <Text style={[styles.summaryVal, typography.tabularNumber, { color: colors.success }]}>
                    {formatMoney(settlementPreview.payNow)}
                  </Text>
                </View>
                <View style={styles.summaryLine}>
                  <Text style={[styles.summaryLabel, { color: colors.muted }]}>Balance Due</Text>
                  <Text style={[styles.summaryVal, typography.tabularNumber, { color: colors.danger }]}>
                    {formatMoney(settlementPreview.balanceDue)}
                  </Text>
                </View>
              </View>
            )}

            <ScalePressable
              onPress={handleCompleteSale}
              disabled={submitting || cartItems.length === 0}
              style={[
                styles.checkoutBtn,
                {
                  backgroundColor: colors.primary,
                  opacity: submitting || cartItems.length === 0 ? 0.55 : 1
                }
              ]}
            >
              {submitting ? (
                <ActivityIndicator size="small" color="#FFFFFF" />
              ) : (
                <>
                  <Receipt size={18} color="#FFFFFF" />
                  <Text style={styles.checkoutBtnText}>Complete Sale & Generate Bill</Text>
                </>
              )}
            </ScalePressable>
          </View>
        </StaggeredFadeSlide>
      </ScrollView>

      {/* Customer Picker Bottom Sheet */}
      <AnimatedBottomSheet visible={showCustomerModal} onClose={() => setShowCustomerModal(false)} maxHeight="80%">
        <View style={[styles.modalHeader, { borderBottomColor: colors.border }]}>
          <View style={styles.modalTitleRow}>
            <Text style={[styles.modalTitle, { color: colors.text }]}>Select Customer</Text>
            <TouchableOpacity onPress={() => setShowCustomerModal(false)} accessibilityLabel="Close customer picker">
              <X size={18} color={colors.muted} />
            </TouchableOpacity>
          </View>
          <View style={[styles.inputBox, { backgroundColor: colors.background, borderColor: colors.border, marginTop: 8 }]}>
            <Search size={15} color={colors.muted} />
            <TextInput
              placeholder="Search name, phone, company..."
              placeholderTextColor={colors.muted}
              value={customerSearch}
              onChangeText={setCustomerSearch}
              style={[styles.inputField, { color: colors.text }]}
            />
          </View>
        </View>
        {loadingCustomers && filteredCustomers.length === 0 ? (
          <View style={{ padding: 28, alignItems: 'center', gap: 8 }}>
            <ActivityIndicator size="small" color={colors.primary} />
            <Text style={{ color: colors.muted, fontSize: 12 }}>Loading customers...</Text>
          </View>
        ) : (
          <FlatList
            data={filteredCustomers}
            keyExtractor={(c) => String(c.id)}
            contentContainerStyle={{ padding: 12 }}
            ListEmptyComponent={
              <View style={{ padding: 24, alignItems: 'center', gap: 10 }}>
                <Text style={{ color: colors.muted, fontSize: 13, textAlign: 'center' }}>
                  No matching customers found.
                </Text>
                <TouchableOpacity
                  onPress={loadCatalogAndCustomers}
                  style={[styles.quickAddBtn, { backgroundColor: colors.primary }]}
                >
                  <Text style={styles.quickAddBtnText}>Refresh Customers</Text>
                </TouchableOpacity>
              </View>
            }
            renderItem={({ item }) => {
              const isPicked = selectedCustomer?.id === item.id;
              return (
                <TouchableOpacity
                  onPress={() => {
                    setSelectedCustomer(item);
                    refreshCartDiscounts(item.id);
                    setShowCustomerModal(false);
                  }}
                  style={[
                    styles.custPickRow,
                    { borderColor: isPicked ? colors.primary : colors.border, backgroundColor: colors.background }
                  ]}
                >
                  <View style={{ flex: 1 }}>
                    <Text style={[styles.custPickName, { color: colors.text }]}>{item.name}</Text>
                    <Text style={[styles.custPickSub, typography.mono, { color: colors.muted }]}>
                      {item.phoneNumber} {item.city ? `• ${item.city}` : ''}
                    </Text>
                  </View>
                  {isPicked ? <Check size={16} color={colors.primary} /> : null}
                </TouchableOpacity>
              );
            }}
          />
        )}
      </AnimatedBottomSheet>

      <GstInvoiceModal
        visible={showReceipt}
        receipt={receipt}
        onClose={() => {
          setShowReceipt(false);
          setReceipt(null);
          navigation?.setParams?.({});
        }}
      />
    </Screen>
  );
};

const styles = StyleSheet.create({
  scrollContent: {
    padding: 12,
    paddingBottom: 32,
    gap: 10
  },
  clearAction: {
    padding: 6
  },
  card: {
    borderRadius: 12,
    borderWidth: 1,
    padding: 12
  },
  barcodeRow: {
    flexDirection: 'row',
    gap: 8,
    alignItems: 'center'
  },
  inputBox: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
    borderWidth: 1,
    borderRadius: 8,
    paddingHorizontal: 10,
    paddingVertical: 7
  },
  inputField: {
    flex: 1,
    fontSize: 13,
    paddingVertical: 2
  },
  quickAddBtn: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 4,
    borderRadius: 8,
    paddingHorizontal: 12,
    paddingVertical: 10
  },
  quickAddBtnText: {
    color: '#FFFFFF',
    fontSize: 12,
    fontWeight: '800'
  },
  catalogStrip: {
    marginTop: 10
  },
  catalogChip: {
    borderWidth: 1,
    borderRadius: 10,
    padding: 10,
    marginRight: 8,
    width: 158
  },
  catalogChipName: {
    fontSize: 12,
    fontWeight: '800'
  },
  catalogChipMeta: {
    fontSize: 13,
    fontWeight: '900',
    marginTop: 4
  },
  catalogChipStock: {
    fontSize: 10,
    marginTop: 2
  },
  cardHeaderRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    marginBottom: 6
  },
  titleIconRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6
  },
  cardTitle: {
    fontSize: 14,
    fontWeight: '900'
  },
  emptyCart: {
    paddingVertical: 18,
    alignItems: 'center'
  },
  emptyCartText: {
    fontSize: 12,
    textAlign: 'center'
  },
  cartRow: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingVertical: 10,
    borderTopWidth: 1,
    gap: 8
  },
  cartItemName: {
    fontSize: 13,
    fontWeight: '700'
  },
  cartItemMeta: {
    fontSize: 11,
    marginTop: 2
  },
  stepper: {
    flexDirection: 'row',
    alignItems: 'center',
    borderWidth: 1,
    borderRadius: 8
  },
  stepBtn: {
    paddingHorizontal: 8,
    paddingVertical: 6
  },
  stepVal: {
    fontSize: 13,
    fontWeight: '800',
    minWidth: 22,
    textAlign: 'center'
  },
  cartLineTotal: {
    fontSize: 13,
    fontWeight: '800',
    minWidth: 74,
    textAlign: 'right'
  },
  segmentRow: {
    flexDirection: 'row',
    gap: 8
  },
  segmentBtn: {
    flex: 1,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 6,
    borderWidth: 1,
    borderRadius: 8,
    paddingVertical: 9
  },
  segmentText: {
    fontSize: 12,
    fontWeight: '800'
  },
  walkInGrid: {
    gap: 8,
    marginTop: 10
  },
  smallInput: {
    borderWidth: 1,
    borderRadius: 8,
    paddingHorizontal: 10,
    paddingVertical: 8,
    fontSize: 13
  },
  selectedCustBox: {
    marginTop: 10,
    borderWidth: 1,
    borderRadius: 8,
    padding: 10,
    flexDirection: 'row',
    alignItems: 'center'
  },
  selectedCustName: {
    fontSize: 13,
    fontWeight: '800'
  },
  selectedCustMeta: {
    fontSize: 11,
    marginTop: 2
  },
  changeLink: {
    fontSize: 12,
    fontWeight: '800'
  },
  fieldLabel: {
    fontSize: 11,
    fontWeight: '800',
    textTransform: 'uppercase',
    letterSpacing: 0.4
  },
  payChipsRow: {
    gap: 8,
    marginTop: 8
  },
  payChip: {
    borderWidth: 1,
    borderRadius: 999,
    paddingHorizontal: 12,
    paddingVertical: 6
  },
  payChipText: {
    fontSize: 12,
    fontWeight: '800'
  },
  settlementSection: {
    marginTop: 4
  },
  settlementRow: {
    flexDirection: 'row',
    gap: 8,
    marginTop: 8
  },
  settlementChip: {
    flex: 1,
    borderWidth: 1,
    borderRadius: 10,
    paddingVertical: 8,
    alignItems: 'center'
  },
  partialBox: {
    marginTop: 10,
    borderWidth: 1,
    borderRadius: 10,
    padding: 10
  },
  partialHeaderRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    marginBottom: 8
  },
  presetChipsRow: {
    flexDirection: 'row',
    gap: 6
  },
  presetChip: {
    borderWidth: 1,
    borderRadius: 6,
    paddingHorizontal: 8,
    paddingVertical: 3
  },
  presetChipText: {
    fontSize: 11,
    fontWeight: '800'
  },
  partialInputRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: 12
  },
  partialInput: {
    flex: 1,
    borderWidth: 1,
    borderRadius: 8,
    paddingHorizontal: 10,
    paddingVertical: 7,
    fontSize: 14,
    fontWeight: '800'
  },
  partialBalanceCol: {
    alignItems: 'flex-end'
  },
  partialBalanceVal: {
    fontSize: 15,
    fontWeight: '900',
    marginTop: 2
  },
  discountRow: {
    marginTop: 12,
    paddingTop: 10,
    borderTopWidth: 1,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between'
  },
  discountInput: {
    borderWidth: 1,
    borderRadius: 8,
    paddingHorizontal: 10,
    paddingVertical: 5,
    width: 110,
    textAlign: 'right',
    fontSize: 13,
    fontWeight: '700'
  },
  summaryLine: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    marginBottom: 4
  },
  summaryLabel: {
    fontSize: 12,
    fontWeight: '600'
  },
  summaryVal: {
    fontSize: 13,
    fontWeight: '700'
  },
  grandTotalLine: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    marginTop: 8,
    paddingTop: 10,
    borderTopWidth: 1
  },
  grandLabel: {
    fontSize: 15,
    fontWeight: '900'
  },
  grandVal: {
    fontSize: 22,
    fontWeight: '900'
  },
  checkoutBtn: {
    marginTop: 12,
    borderRadius: 10,
    paddingVertical: 13,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 8
  },
  checkoutBtnText: {
    color: '#FFFFFF',
    fontSize: 14,
    fontWeight: '900'
  },
  modalHeader: {
    padding: 14,
    borderBottomWidth: 1
  },
  modalTitleRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between'
  },
  modalTitle: {
    fontSize: 16,
    fontWeight: '900'
  },
  custPickRow: {
    flexDirection: 'row',
    alignItems: 'center',
    padding: 12,
    borderWidth: 1,
    borderRadius: 10,
    marginBottom: 8
  },
  custPickName: {
    fontSize: 14,
    fontWeight: '800'
  },
  custPickSub: {
    fontSize: 11,
    marginTop: 2
  }
});

export default QuickSaleScreen;
