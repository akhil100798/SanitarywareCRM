import React, { useEffect, useMemo, useState } from 'react';
import {
  ActivityIndicator,
  Alert,
  Modal,
  ScrollView,
  StyleSheet,
  Switch,
  Text,
  TextInput,
  TouchableOpacity,
  View
} from 'react-native';
import { RotateCcw, X } from 'lucide-react-native';
import { getErrorMessage } from '../api/client';
import { orderService } from '../api/services';
import { colors } from '../theme/colors';
import { formatMoney } from '../utils/formatters';

const REFUND_METHODS = [
  { label: 'Cash', value: 'CASH' },
  { label: 'UPI', value: 'UPI' },
  { label: 'Bank Transfer', value: 'BANK_TRANSFER' },
  { label: 'Card', value: 'CREDIT_CARD' },
  { label: 'Cheque', value: 'CHEQUE' }
];

const round2 = (n) => Math.round((Number(n) || 0) * 100) / 100;

const OrderReturnModal = ({ visible, order, onClose, onSuccess }) => {
  const [returnQtyMap, setReturnQtyMap] = useState({});
  const [reason, setReason] = useState('');
  const [refundMethod, setRefundMethod] = useState('CASH');
  const [restock, setRestock] = useState(true);
  const [notes, setNotes] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const returnableItems = useMemo(
    () => (order?.items || []).filter((item) => Number(item.quantity) > 0),
    [order]
  );

  const canRestock = order?.status && !['PENDING', 'CANCELLED'].includes(String(order.status).toUpperCase());

  useEffect(() => {
    if (visible) {
      const initial = {};
      returnableItems.forEach((item) => {
        initial[item.id] = 0;
      });
      setReturnQtyMap(initial);
      setReason('');
      setRefundMethod('CASH');
      setRestock(true);
      setNotes('');
    }
  }, [visible, order?.id]);

  const preview = useMemo(() => {
    if (!order) {
      return { selectedCount: 0, returnedTotal: 0, newTotal: 0, newBalance: 0, refundAmount: 0 };
    }
    const oldSubtotal = Number(order.subtotal) || 0;
    const oldDiscount = Number(order.discount) || 0;
    const taxPct = Number(order.taxPercentage) || 0;
    const shipping = Number(order.shippingCharge) || 0;
    const paid = Number(order.paidAmount) || 0;

    let selectedCount = 0;
    let remainingSubtotal = 0;

    (order.items || []).forEach((item) => {
      const activeQty = Number(item.quantity) || 0;
      const retQty = Math.min(activeQty, Math.max(0, Number(returnQtyMap[item.id]) || 0));
      selectedCount += retQty;
      const keptQty = Math.max(0, activeQty - retQty);
      const unitPrice = Number(item.unitPrice) || 0;
      const discPct = Number(item.discountPercentage) || 0;
      const keptLine = round2(unitPrice * keptQty * (1 - discPct / 100));
      remainingSubtotal += keptLine;
    });

    remainingSubtotal = round2(remainingSubtotal);
    const adjustedDiscount = oldSubtotal > 0 && remainingSubtotal > 0
      ? round2((oldDiscount * remainingSubtotal) / oldSubtotal)
      : 0;
    const newTax = round2((remainingSubtotal * taxPct) / 100);
    const newTotal = round2(Math.max(0, remainingSubtotal + newTax + shipping - adjustedDiscount));
    const returnedTotal = round2(Math.max(0, (Number(order.total) || 0) - newTotal));
    const refundAmount = round2(Math.max(0, paid - newTotal));
    const netPaid = round2(Math.max(0, paid - refundAmount));
    const newBalance = round2(Math.max(0, newTotal - netPaid));

    return {
      selectedCount,
      returnedTotal,
      newTotal,
      newBalance,
      refundAmount
    };
  }, [order, returnQtyMap]);

  const setItemQty = (itemId, maxQty, nextQty) => {
    const clamped = Math.min(maxQty, Math.max(0, Math.floor(Number(nextQty) || 0)));
    setReturnQtyMap((prev) => ({ ...prev, [itemId]: clamped }));
  };

  const handleSubmit = async () => {
    const selectedItems = Object.entries(returnQtyMap)
      .filter(([, qty]) => Number(qty) > 0)
      .map(([orderItemId, quantity]) => ({
        orderItemId: Number(orderItemId),
        quantity: Number(quantity)
      }));

    if (selectedItems.length === 0) {
      Alert.alert('Select Items', 'Choose a return quantity of at least 1 item.');
      return;
    }

    try {
      setSubmitting(true);
      const result = await orderService.processReturn(order.id, {
        items: selectedItems,
        reason: reason.trim() || undefined,
        refundMethod: preview.refundAmount > 0 ? refundMethod : undefined,
        restock: canRestock ? restock : false,
        notes: notes.trim() || undefined
      });
      onSuccess?.(result);
      onClose?.();
    } catch (err) {
      Alert.alert('Return Failed', getErrorMessage(err));
    } finally {
      setSubmitting(false);
    }
  };

  if (!order) return null;

  return (
    <Modal visible={visible} animationType="slide" onRequestClose={onClose}>
      <View style={styles.container}>
        <View style={styles.header}>
          <View>
            <Text style={styles.title}>Customer Item Return</Text>
            <Text style={styles.subtitle}>
              {order.orderNumber || `Order #${order.id}`} • {order.customerName}
            </Text>
          </View>
          <TouchableOpacity onPress={onClose} style={styles.closeBtn}>
            <X size={20} color={colors.text} />
          </TouchableOpacity>
        </View>

        <ScrollView contentContainerStyle={styles.body}>
          <Text style={styles.sectionLabel}>Select Items to Return</Text>
          {returnableItems.length === 0 ? (
            <Text style={styles.emptyText}>No remaining returnable items on this bill.</Text>
          ) : (
            returnableItems.map((item) => {
              const qty = Number(returnQtyMap[item.id]) || 0;
              const maxQty = Number(item.quantity) || 0;
              return (
                <View key={item.id} style={styles.itemCard}>
                  <View style={{ flex: 1, marginRight: 10 }}>
                    <Text style={styles.itemName}>{item.productName}</Text>
                    <Text style={styles.itemMeta}>
                      Billed Qty: {maxQty} • {formatMoney(item.unitPrice)}
                      {Number(item.discountPercentage) > 0 ? ` (${item.discountPercentage}% off)` : ''}
                    </Text>
                  </View>
                  <View style={styles.qtyBox}>
                    <TouchableOpacity
                      onPress={() => setItemQty(item.id, maxQty, qty - 1)}
                      style={styles.qtyBtn}
                    >
                      <Text style={styles.qtyBtnText}>-</Text>
                    </TouchableOpacity>
                    <TextInput
                      value={String(qty)}
                      onChangeText={(txt) => setItemQty(item.id, maxQty, txt)}
                      keyboardType="numeric"
                      style={styles.qtyInput}
                    />
                    <TouchableOpacity
                      onPress={() => setItemQty(item.id, maxQty, qty + 1)}
                      style={styles.qtyBtn}
                    >
                      <Text style={styles.qtyBtnText}>+</Text>
                    </TouchableOpacity>
                  </View>
                </View>
              );
            })
          )}

          <Text style={styles.sectionLabel}>Return Reason</Text>
          <TextInput
            value={reason}
            onChangeText={setReason}
            placeholder="e.g. Size mismatch, damaged box, unused extra tiles"
            placeholderTextColor={colors.muted}
            style={styles.textInput}
          />

          {canRestock && (
            <View style={styles.switchRow}>
              <View style={{ flex: 1 }}>
                <Text style={styles.switchLabel}>Restore Returned Qty to Stock</Text>
                <Text style={styles.switchSub}>Automatically increments warehouse inventory</Text>
              </View>
              <Switch value={restock} onValueChange={setRestock} trackColor={{ true: colors.primary }} />
            </View>
          )}

          {preview.refundAmount > 0 && (
            <>
              <Text style={styles.sectionLabel}>Refund Payout Method</Text>
              <View style={styles.chipsRow}>
                {REFUND_METHODS.map((rm) => {
                  const active = refundMethod === rm.value;
                  return (
                    <TouchableOpacity
                      key={rm.value}
                      onPress={() => setRefundMethod(rm.value)}
                      style={[styles.chip, active && styles.chipActive]}
                    >
                      <Text style={[styles.chipText, active && styles.chipTextActive]}>{rm.label}</Text>
                    </TouchableOpacity>
                  );
                })}
              </View>
            </>
          )}

          <Text style={styles.sectionLabel}>Notes (Optional)</Text>
          <TextInput
            value={notes}
            onChangeText={setNotes}
            placeholder="Credit note or inspection remarks..."
            placeholderTextColor={colors.muted}
            multiline
            style={[styles.textInput, { minHeight: 56 }]}
          />

          <View style={styles.previewCard}>
            <Text style={styles.previewTitle}>Billing Adjustment Preview</Text>
            <View style={styles.previewRow}>
              <Text style={styles.previewLabel}>Return Value (incl. GST)</Text>
              <Text style={[styles.previewVal, { color: colors.danger }]}>- {formatMoney(preview.returnedTotal)}</Text>
            </View>
            <View style={styles.previewRow}>
              <Text style={styles.previewLabel}>Adjusted Bill Total</Text>
              <Text style={styles.previewVal}>{formatMoney(preview.newTotal)}</Text>
            </View>
            {preview.refundAmount > 0 ? (
              <View style={styles.previewRow}>
                <Text style={[styles.previewLabel, { color: colors.primary, fontWeight: '800' }]}>Refund to Customer</Text>
                <Text style={[styles.previewVal, { color: colors.primary }]}>{formatMoney(preview.refundAmount)}</Text>
              </View>
            ) : (
              <View style={styles.previewRow}>
                <Text style={styles.previewLabel}>New Balance Due</Text>
                <Text style={styles.previewVal}>{formatMoney(preview.newBalance)}</Text>
              </View>
            )}
          </View>
        </ScrollView>

        <View style={styles.footer}>
          <TouchableOpacity
            onPress={handleSubmit}
            disabled={submitting || preview.selectedCount === 0}
            style={[
              styles.submitBtn,
              (submitting || preview.selectedCount === 0) && { opacity: 0.5 }
            ]}
          >
            {submitting ? (
              <ActivityIndicator color="#FFFFFF" />
            ) : (
              <>
                <RotateCcw size={17} color="#FFFFFF" />
                <Text style={styles.submitText}>
                  Confirm Return ({preview.selectedCount} {preview.selectedCount === 1 ? 'unit' : 'units'})
                </Text>
              </>
            )}
          </TouchableOpacity>
        </View>
      </View>
    </Modal>
  );
};

const styles = StyleSheet.create({
  container: { flex: 1, backgroundColor: colors.background },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    padding: 16,
    backgroundColor: colors.surface,
    borderBottomWidth: 1,
    borderBottomColor: colors.border
  },
  title: { fontSize: 17, fontWeight: '900', color: colors.text },
  subtitle: { fontSize: 12, color: colors.muted, marginTop: 2 },
  closeBtn: { padding: 6 },
  body: { padding: 14, paddingBottom: 32 },
  sectionLabel: {
    fontSize: 11,
    fontWeight: '800',
    color: colors.muted,
    textTransform: 'uppercase',
    letterSpacing: 0.4,
    marginTop: 14,
    marginBottom: 8
  },
  emptyText: { color: colors.muted, fontSize: 13, paddingVertical: 10 },
  itemCard: {
    flexDirection: 'row',
    alignItems: 'center',
    backgroundColor: colors.surface,
    borderColor: colors.border,
    borderWidth: 1,
    borderRadius: 10,
    padding: 12,
    marginBottom: 8
  },
  itemName: { fontSize: 13, fontWeight: '800', color: colors.text },
  itemMeta: { fontSize: 11, color: colors.muted, marginTop: 2 },
  qtyBox: { flexDirection: 'row', alignItems: 'center', gap: 6 },
  qtyBtn: {
    width: 30,
    height: 30,
    borderRadius: 8,
    backgroundColor: colors.background,
    borderColor: colors.border,
    borderWidth: 1,
    alignItems: 'center',
    justifyContent: 'center'
  },
  qtyBtnText: { fontSize: 16, fontWeight: '800', color: colors.text },
  qtyInput: {
    width: 40,
    height: 30,
    borderRadius: 8,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: colors.surface,
    textAlign: 'center',
    fontSize: 13,
    fontWeight: '800',
    color: colors.text,
    paddingVertical: 0
  },
  textInput: {
    backgroundColor: colors.surface,
    borderColor: colors.border,
    borderWidth: 1,
    borderRadius: 10,
    paddingHorizontal: 12,
    paddingVertical: 9,
    fontSize: 13,
    color: colors.text
  },
  switchRow: {
    flexDirection: 'row',
    alignItems: 'center',
    backgroundColor: colors.surface,
    borderColor: colors.border,
    borderWidth: 1,
    borderRadius: 10,
    padding: 12,
    marginTop: 14
  },
  switchLabel: { fontSize: 13, fontWeight: '800', color: colors.text },
  switchSub: { fontSize: 11, color: colors.muted, marginTop: 2 },
  chipsRow: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  chip: {
    backgroundColor: colors.surface,
    borderColor: colors.border,
    borderWidth: 1,
    borderRadius: 8,
    paddingHorizontal: 12,
    paddingVertical: 7
  },
  chipActive: { backgroundColor: colors.primarySubtle, borderColor: colors.primary },
  chipText: { fontSize: 12, fontWeight: '700', color: colors.muted },
  chipTextActive: { color: colors.primary, fontWeight: '800' },
  previewCard: {
    backgroundColor: colors.surface,
    borderColor: colors.infoBorder,
    borderWidth: 1,
    borderRadius: 12,
    padding: 14,
    marginTop: 16
  },
  previewTitle: { fontSize: 13, fontWeight: '900', color: colors.text, marginBottom: 8 },
  previewRow: { flexDirection: 'row', justifyContent: 'space-between', paddingVertical: 4 },
  previewLabel: { fontSize: 12, color: colors.muted, fontWeight: '600' },
  previewVal: { fontSize: 13, fontWeight: '900', color: colors.text },
  footer: {
    padding: 14,
    backgroundColor: colors.surface,
    borderTopWidth: 1,
    borderTopColor: colors.border
  },
  submitBtn: {
    backgroundColor: colors.primary,
    borderRadius: 10,
    paddingVertical: 13,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 8
  },
  submitText: { color: '#FFFFFF', fontSize: 14, fontWeight: '900' }
});

export default OrderReturnModal;
