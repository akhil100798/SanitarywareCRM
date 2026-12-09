import React, { useCallback, useState } from 'react';
import { useFocusEffect } from '@react-navigation/native';
import {
  ActivityIndicator,
  Alert,
  RefreshControl,
  ScrollView,
  StyleSheet,
  Text,
  TouchableOpacity,
  View
} from 'react-native';
import { Download, FileText, CheckCircle2, MessageSquare, Plus } from 'lucide-react-native';
import { getErrorMessage } from '../api/client';
import { openDownloadedPdf, orderService, paymentService } from '../api/services';
import AppHeader from '../components/AppHeader';
import DetailSection from '../components/DetailSection';
import FieldRow from '../components/FieldRow';
import PrimaryActionBar from '../components/PrimaryActionBar';
import OrderReturnModal from '../components/OrderReturnModal';
import Screen from '../components/Screen';
import StatusPill from '../components/StatusPill';
import { useAuth } from '../context/AuthContext';
import { EmptyView, ErrorView, LoadingView } from '../components/StateViews';
import { colors } from '../theme/colors';
import { formatDate, formatMoney } from '../utils/formatters';
import { canAccessPaymentLedger, canDownloadOrderInvoice, normalizeRole } from '../utils/roleAccess';

const ORDER_STATUS_FLOW = ['CONFIRMED', 'PROCESSING', 'READY_TO_SHIP', 'SHIPPED', 'DELIVERED'];

const getAvailableStatusTransitions = (order, role) => {
  if (!order?.status) return [];
  const current = String(order.status).toUpperCase();
  if (current === 'DELIVERED' || current === 'CANCELLED') return [];

  const normalizedRole = normalizeRole(role);
  const canUpdateFulfillment = ['SUPER_ADMIN', 'ADMIN', 'MANAGER', 'SALES', 'WAREHOUSE'].includes(normalizedRole);
  if (!canUpdateFulfillment) return [];

  const nextStatuses = ORDER_STATUS_FLOW.filter((target) => {
    if (target === current) return false;
    if (current === 'PENDING' && target === 'DELIVERED') return false;
    if (current === 'SHIPPED' && target !== 'DELIVERED') return false;
    return true;
  });

  const canCancel = normalizedRole !== 'WAREHOUSE'
    && String(order.paymentStatus || '').toUpperCase() === 'UNPAID';
  if (canCancel) {
    nextStatuses.push('CANCELLED');
  }
  return nextStatuses;
};

const OrderDetailScreen = ({ route, navigation }) => {
  const { user } = useAuth();
  const canAccessPayments = canAccessPaymentLedger(user?.role);
  const canDownloadInvoice = canDownloadOrderInvoice(user?.role);
  const orderId = route.params?.id;
  const [order, setOrder] = useState(null);
  const [payments, setPayments] = useState([]);
  const [returns, setReturns] = useState([]);
  const [showReturnModal, setShowReturnModal] = useState(false);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [sendingReceiptId, setSendingReceiptId] = useState(null);
  const [downloadingInvoice, setDownloadingInvoice] = useState(false);
  const [sharingInvoicePdf, setSharingInvoicePdf] = useState(false);
  const [updatingStatus, setUpdatingStatus] = useState('');
  const [invoiceDownloaded, setInvoiceDownloaded] = useState(false);
  const [error, setError] = useState('');

  const loadOrder = useCallback(async () => {
    try {
      setError('');
      const [orderData, paymentData, returnData] = await Promise.all([
        orderService.getById(orderId),
        canAccessPayments ? paymentService.getByOrder(orderId) : Promise.resolve([]),
        orderService.getReturns(orderId).catch(() => [])
      ]);
      setOrder(orderData);
      setPayments(paymentData);
      setReturns(returnData);
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, [orderId, canAccessPayments]);

  useFocusEffect(
    useCallback(() => {
      loadOrder();
    }, [loadOrder])
  );

  const handleSendPaymentReceipt = async (paymentId) => {
    try {
      setSendingReceiptId(paymentId);
      const res = await paymentService.sendWhatsApp(paymentId);
      Alert.alert(
        res.status === 'SENT' ? 'Receipt Sent' : 'WhatsApp Notification',
        res.detail || 'Payment receipt dispatched to customer via WhatsApp.'
      );
    } catch (err) {
      Alert.alert('WhatsApp Error', getErrorMessage(err));
    } finally {
      setSendingReceiptId(null);
    }
  };

  const handleDownloadInvoice = async () => {
    try {
      setDownloadingInvoice(true);
      const fileName = `invoice-${order?.orderNumber || orderId}.pdf`;
      const fileInfo = await orderService.downloadInvoice(orderId, fileName);
      setInvoiceDownloaded(true);
      const targetToOpen = fileInfo?.localUri || fileInfo?.uri;
      Alert.alert(
        'Invoice Downloaded',
        `Official tax invoice saved to ${fileInfo?.locationLabel || fileInfo?.fileName || fileName}.`,
        [
          { text: 'OK', style: 'cancel' },
          ...(targetToOpen
            ? [{ text: 'Open PDF', onPress: () => openDownloadedPdf(targetToOpen).catch(() => {}) }]
            : [])
        ]
      );
    } catch (err) {
      Alert.alert('Download Error', getErrorMessage(err));
    } finally {
      setDownloadingInvoice(false);
    }
  };

  const handleShareInvoicePdfWhatsApp = async () => {
    try {
      setSharingInvoicePdf(true);
      const invoiceRef = order?.orderNumber || `ORD-${orderId}`;
      await orderService.shareInvoiceOnWhatsApp(orderId, {
        fileName: `invoice-${invoiceRef}.pdf`,
        phoneNumber: order?.customerPhone || order?.customerMobile || '',
        caption: `GST Tax Invoice ${invoiceRef}${order?.total ? ` (${formatMoney(order.total)})` : ''}`
      });
    } catch (err) {
      Alert.alert('WhatsApp Share Error', getErrorMessage(err));
    } finally {
      setSharingInvoicePdf(false);
    }
  };

  const handleStatusChange = async (targetStatus) => {
    if (!order?.id || updatingStatus) return;
    try {
      setUpdatingStatus(targetStatus);
      const updated = await orderService.updateStatus(order.id, targetStatus);
      setOrder(updated);
      Alert.alert('Status Updated', `Order moved to ${targetStatus}.`);
    } catch (err) {
      Alert.alert('Status Update Error', getErrorMessage(err));
    } finally {
      setUpdatingStatus('');
    }
  };

  if (loading) return <LoadingView label="Loading order..." />;
  if (error) return <ErrorView message={error} onRetry={loadOrder} />;

  return (
    <Screen padded={false}>
      <AppHeader
        title={order.orderNumber || `Order #${order.id}`}
        subtitle={order.customerName}
        onBack={() => navigation.goBack()}
      />

      <ScrollView
        contentContainerStyle={styles.content}
        refreshControl={
          <RefreshControl
            refreshing={refreshing}
            onRefresh={() => {
              setRefreshing(true);
              loadOrder();
            }}
          />
        }
      >
        {/* Order Header Summary Card */}
        <View style={styles.summaryCard}>
          <View style={styles.summaryTop}>
            <View>
              <Text style={styles.orderTitle}>{order.orderNumber || `Order #${order.id}`}</Text>
              <Text style={styles.customerName}>{order.customerName}</Text>
            </View>
            <View style={styles.statusPillsRow}>
              <StatusPill status={order.status} size="sm" />
              <StatusPill status={order.paymentStatus} size="sm" />
            </View>
          </View>
          <View style={styles.totalRow}>
            <View>
              <Text style={styles.totalLabel}>Total Order Amount</Text>
              <Text style={styles.totalAmount}>{formatMoney(order.total)}</Text>
            </View>
            <View style={{ alignItems: 'flex-end' }}>
              <Text style={styles.totalLabel}>Paid / Balance Due</Text>
              <Text style={styles.breakdownVal}>
                {formatMoney(order.paidAmount)} /{' '}
                <Text style={{ color: Number(order.balanceAmount) > 0 ? colors.danger : colors.success }}>
                  {formatMoney(order.balanceAmount)}
                </Text>
              </Text>
              {Number(order.refundedAmount || 0) > 0 ? (
                <Text style={[styles.itemMeta, { color: colors.primary }]}>
                  Refunded: {formatMoney(order.refundedAmount)}
                </Text>
              ) : null}
            </View>
          </View>
        </View>

        {/* Invoice & Billing Documents Card */}
        {canDownloadInvoice && (
          <DetailSection title="Tax Invoice & Documents">
            <View style={styles.invoiceCard}>
              <View style={styles.invoiceHeader}>
                <View style={styles.invoiceIconBox}>
                  <FileText color={colors.primary} size={22} />
                </View>
                <View style={{ flex: 1, marginLeft: 10 }}>
                  <Text style={styles.invoiceTitle}>
                    {order.orderNumber ? `Invoice #${order.orderNumber}` : `Invoice #${order.id}`}
                  </Text>
                  <Text style={styles.invoiceSubtitle}>
                    GST Compliant B2B/B2C Tax Invoice
                  </Text>
                </View>
                {invoiceDownloaded && (
                  <View style={styles.downloadedBadge}>
                    <CheckCircle2 color={colors.success} size={14} />
                    <Text style={styles.downloadedText}>Saved</Text>
                  </View>
                )}
              </View>

              <View style={styles.invoiceActionsRow}>
                <TouchableOpacity
                  accessibilityRole="button"
                  accessibilityLabel="Download Invoice PDF"
                  style={[styles.invoiceButton, { flex: 1 }, downloadingInvoice && styles.invoiceButtonDisabled]}
                  onPress={handleDownloadInvoice}
                  disabled={downloadingInvoice}
                  activeOpacity={0.8}
                >
                  {downloadingInvoice ? (
                    <ActivityIndicator size="small" color={colors.white} />
                  ) : (
                    <View style={{ flexDirection: 'row', alignItems: 'center', gap: 6 }}>
                      <Download color={colors.white} size={15} />
                      <Text style={styles.invoiceButtonText}>
                        {invoiceDownloaded ? 'Re-Download PDF' : 'Download PDF'}
                      </Text>
                    </View>
                  )}
                </TouchableOpacity>

                <TouchableOpacity
                  accessibilityRole="button"
                  accessibilityLabel="Share Invoice PDF on WhatsApp"
                  style={[styles.whatsappInvoiceButton, { flex: 1 }, sharingInvoicePdf && styles.invoiceButtonDisabled]}
                  onPress={handleShareInvoicePdfWhatsApp}
                  disabled={sharingInvoicePdf}
                  activeOpacity={0.8}
                >
                  {sharingInvoicePdf ? (
                    <ActivityIndicator size="small" color={colors.white} />
                  ) : (
                    <View style={{ flexDirection: 'row', alignItems: 'center', gap: 6 }}>
                      <MessageSquare color={colors.white} size={15} />
                      <Text style={styles.invoiceButtonText}>WhatsApp PDF</Text>
                    </View>
                  )}
                </TouchableOpacity>
              </View>
            </View>
          </DetailSection>
        )}

        <DetailSection title="Order Details">
          <FieldRow label="Customer" value={order.customerName} />
          <FieldRow label="Order Date" value={formatDate(order.orderDate)} />
          <FieldRow label="Delivery Date" value={formatDate(order.deliveryDate)} />
          <FieldRow label="Shipping Address" value={order.shippingAddress || 'Showroom Pickup'} />
          <FieldRow label="Fulfillment Status" value={order.status} />
          <FieldRow label="Payment Status" value={order.paymentStatus} />
        </DetailSection>

        {getAvailableStatusTransitions(order, user?.role).length > 0 && (
          <DetailSection title="Update Fulfillment Status">
            <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 8 }}>
              {getAvailableStatusTransitions(order, user?.role).map((target) => {
                const isCancel = target === 'CANCELLED';
                const busy = updatingStatus === target;
                return (
                  <TouchableOpacity
                    key={target}
                    disabled={Boolean(updatingStatus)}
                    onPress={() => handleStatusChange(target)}
                    accessibilityRole="button"
                    accessibilityLabel={`Set status ${target}`}
                    style={{
                      paddingHorizontal: 12,
                      paddingVertical: 8,
                      borderRadius: 8,
                      borderWidth: 1,
                      borderColor: isCancel ? (colors.dangerBorder || '#fecaca') : colors.infoBorder,
                      backgroundColor: isCancel ? (colors.dangerBg || '#fef2f2') : colors.primarySubtle,
                      opacity: updatingStatus && !busy ? 0.55 : 1,
                      flexDirection: 'row',
                      alignItems: 'center',
                      gap: 6
                    }}
                  >
                    {busy ? (
                      <ActivityIndicator size="small" color={isCancel ? colors.danger : colors.primary} />
                    ) : null}
                    <Text
                      style={{
                        fontSize: 11,
                        fontWeight: '800',
                        color: isCancel ? colors.danger : colors.primaryDark
                      }}
                    >
                      {target.replace(/_/g, ' ')}
                    </Text>
                  </TouchableOpacity>
                );
              })}
            </View>
          </DetailSection>
        )}

        <DetailSection title="Cart Items">
          {(order.items || []).map((item) => (
            <View key={item.id || `${item.productId}-${item.productName}`} style={styles.itemRow}>
              <View style={styles.itemHeader}>
                <Text style={styles.itemName}>{item.productName}</Text>
                <Text style={styles.itemTotal}>{formatMoney(item.lineTotal)}</Text>
              </View>
              <Text style={styles.itemMeta}>
                QTY: {item.quantity} x {formatMoney(item.unitPrice)} | Disc: {item.discountPercentage || 0}%
                {Number(item.returnedQuantity || 0) > 0 ? ` | Returned: ${item.returnedQuantity}` : ''}
              </Text>
            </View>
          ))}
        </DetailSection>

        {/* Payments Section */}
        {canAccessPayments && (
          <DetailSection
            title={`Customer Payments (${payments.length})`}
            action={
              <TouchableOpacity
                onPress={() =>
                  navigation.navigate('PaymentForm', {
                    orderId: order.id,
                    orderNumber: order.orderNumber,
                    customerName: order.customerName,
                    balanceAmount: order.balanceAmount ?? order.total
                  })
                }
                style={styles.addPaymentBtn}
              >
                <Plus size={14} color={colors.primary} />
                <Text style={styles.addPaymentText}>Add</Text>
              </TouchableOpacity>
            }
          >
            {payments.length ? (
              payments.map((p) => (
                <View key={p.id} style={styles.paymentRow}>
                  <View style={{ flex: 1 }}>
                    <Text style={styles.paymentMethod}>{p.paymentMethod} Payment</Text>
                    <Text style={styles.paymentMeta}>
                      {formatDate(p.paymentDate)} • {p.referenceNumber || p.transactionReference || 'Direct settlement'}
                    </Text>
                  </View>
                  <View style={{ alignItems: 'flex-end', gap: 4 }}>
                    <Text style={styles.paymentAmount}>{formatMoney(p.amount)}</Text>
                    <TouchableOpacity
                      onPress={() => handleSendPaymentReceipt(p.id)}
                      disabled={sendingReceiptId === p.id}
                      style={styles.receiptBtn}
                    >
                      <MessageSquare size={12} color={colors.primary} />
                      <Text style={styles.receiptBtnText}>Receipt</Text>
                    </TouchableOpacity>
                  </View>
                </View>
              ))
            ) : (
              <EmptyView title="No payments recorded" message="Collect an advance or payment for this order." />
            )}
          </DetailSection>
        )}

        {returns.length > 0 && (
          <DetailSection title={`Returns & Adjustments (${returns.length})`}>
            {returns.map((ret) => (
              <View key={ret.id} style={styles.paymentRow}>
                <View style={{ flex: 1 }}>
                  <Text style={styles.paymentMethod}>
                    {ret.returnNumber} • {formatDate(ret.returnDate)}
                  </Text>
                  <Text style={styles.paymentMeta}>
                    {ret.reason || 'Customer item return'}
                    {ret.restocked ? ' • Restocked' : ''}
                  </Text>
                  {(ret.items || []).map((ri) => (
                    <Text key={ri.id} style={styles.itemMeta}>
                      - {ri.productName} × {ri.quantity} ({formatMoney(ri.lineTotal)})
                    </Text>
                  ))}
                </View>
                <View style={{ alignItems: 'flex-end' }}>
                  <Text style={[styles.paymentAmount, { color: colors.danger }]}>
                    - {formatMoney(ret.returnedTotal)}
                  </Text>
                  {Number(ret.refundAmount || 0) > 0 ? (
                    <Text style={styles.itemMeta}>
                      Refund {formatMoney(ret.refundAmount)} ({ret.refundMethod || 'CASH'})
                    </Text>
                  ) : null}
                </View>
              </View>
            ))}
          </DetailSection>
        )}

        <DetailSection title="Price Breakdown">
          <View style={styles.breakdownRow}><Text style={styles.breakdownLabel}>Subtotal</Text><Text style={styles.breakdownVal}>{formatMoney(order.subtotal)}</Text></View>
          <View style={styles.breakdownRow}><Text style={styles.breakdownLabel}>Tax</Text><Text style={styles.breakdownVal}>{formatMoney(order.taxAmount)}</Text></View>
          <View style={styles.breakdownRow}><Text style={styles.breakdownLabel}>Discount</Text><Text style={styles.breakdownVal}>{formatMoney(order.discount)}</Text></View>
          {Number(order.shippingCharge || 0) > 0 ? (
            <View style={styles.breakdownRow}><Text style={styles.breakdownLabel}>Shipping / Freight</Text><Text style={styles.breakdownVal}>{formatMoney(order.shippingCharge)}</Text></View>
          ) : null}
          {Number(order.returnedTotal || 0) > 0 ? (
            <View style={styles.breakdownRow}><Text style={styles.breakdownLabel}>Returned Items Adj.</Text><Text style={[styles.breakdownVal, { color: colors.danger }]}>- {formatMoney(order.returnedTotal)}</Text></View>
          ) : null}
          <View style={styles.grandRow}><Text style={styles.grandText}>Total</Text><Text style={styles.grandText}>{formatMoney(order.total)}</Text></View>
          <View style={styles.breakdownRow}><Text style={styles.breakdownLabel}>Paid (Net)</Text><Text style={[styles.breakdownVal, { color: colors.success }]}>{formatMoney(order.paidAmount)}</Text></View>
          {Number(order.refundedAmount || 0) > 0 ? (
            <View style={styles.breakdownRow}><Text style={styles.breakdownLabel}>Refunded</Text><Text style={[styles.breakdownVal, { color: colors.primary }]}>{formatMoney(order.refundedAmount)}</Text></View>
          ) : null}
          <View style={styles.breakdownRow}><Text style={styles.breakdownLabel}>Balance Due</Text><Text style={[styles.breakdownVal, { color: Number(order.balanceAmount) > 0 ? colors.danger : colors.success }]}>{formatMoney(order.balanceAmount)}</Text></View>
        </DetailSection>
      </ScrollView>

      {canAccessPayments && (() => {
        const canProcessReturn = order?.status !== 'CANCELLED'
          && (order?.items || []).some((item) => Number(item.quantity) > 0);
        const canAddPayment = order?.status !== 'CANCELLED'
          && order?.paymentStatus !== 'PAID'
          && order?.paymentStatus !== 'REFUNDED'
          && Number(order?.balanceAmount ?? order?.total ?? 0) > 0;

        if (!canAddPayment && !canProcessReturn) return null;

        return (
          <PrimaryActionBar
            label={canAddPayment ? 'Record Payment' : 'Return Items'}
            secondaryLabel={canAddPayment && canProcessReturn ? 'Return Items' : undefined}
            onSecondaryPress={canAddPayment && canProcessReturn ? () => setShowReturnModal(true) : undefined}
            onPress={() => {
              if (canAddPayment) {
                navigation.navigate('PaymentForm', {
                  orderId: order.id,
                  orderNumber: order.orderNumber,
                  customerName: order.customerName,
                  balanceAmount: order.balanceAmount ?? order.total,
                  total: order.total
                });
              } else {
                setShowReturnModal(true);
              }
            }}
          />
        );
      })()}

      <OrderReturnModal
        visible={showReturnModal}
        order={order}
        onClose={() => setShowReturnModal(false)}
        onSuccess={() => loadOrder()}
      />
    </Screen>
  );
};

const styles = StyleSheet.create({
  content: {
    padding: 14,
    paddingBottom: 28
  },
  summaryCard: {
    backgroundColor: colors.surface,
    borderColor: colors.border,
    borderRadius: 12,
    borderWidth: 1,
    padding: 14,
    marginBottom: 12
  },
  summaryTop: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    justifyContent: 'space-between'
  },
  orderTitle: {
    color: colors.text,
    fontSize: 18,
    fontWeight: '900'
  },
  customerName: {
    color: colors.muted,
    fontSize: 12,
    marginTop: 2
  },
  statusPillsRow: {
    alignItems: 'flex-end',
    gap: 4
  },
  totalRow: {
    borderTopColor: colors.borderLight,
    borderTopWidth: 1,
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    marginTop: 12,
    paddingTop: 10
  },
  totalLabel: {
    color: colors.muted,
    fontSize: 11,
    fontWeight: '800',
    textTransform: 'uppercase',
    letterSpacing: 0.4
  },
  totalAmount: {
    color: colors.primary,
    fontSize: 22,
    fontWeight: '900',
    letterSpacing: -0.4
  },
  invoiceCard: {
    backgroundColor: colors.background,
    borderColor: colors.border,
    borderRadius: 10,
    borderWidth: 1,
    padding: 12
  },
  invoiceHeader: {
    alignItems: 'center',
    flexDirection: 'row',
    marginBottom: 10
  },
  invoiceIconBox: {
    alignItems: 'center',
    backgroundColor: colors.primarySubtle,
    borderColor: colors.infoBorder,
    borderWidth: 1,
    borderRadius: 8,
    height: 40,
    justifyContent: 'center',
    width: 40
  },
  invoiceTitle: {
    color: colors.text,
    fontSize: 14,
    fontWeight: '800'
  },
  invoiceSubtitle: {
    color: colors.muted,
    fontSize: 11,
    marginTop: 2
  },
  downloadedBadge: {
    alignItems: 'center',
    backgroundColor: colors.successBg,
    borderColor: colors.successBorder,
    borderRadius: 6,
    borderWidth: 1,
    flexDirection: 'row',
    gap: 4,
    paddingHorizontal: 6,
    paddingVertical: 2
  },
  downloadedText: {
    color: colors.success,
    fontSize: 10,
    fontWeight: '800'
  },
  invoiceActionsRow: {
    flexDirection: 'row',
    gap: 8
  },
  invoiceButton: {
    alignItems: 'center',
    backgroundColor: colors.primary,
    borderRadius: 8,
    justifyContent: 'center',
    paddingVertical: 10
  },
  whatsappInvoiceButton: {
    alignItems: 'center',
    backgroundColor: '#059669',
    borderRadius: 8,
    justifyContent: 'center',
    paddingVertical: 10
  },
  invoiceButtonDisabled: {
    opacity: 0.6
  },
  invoiceButtonText: {
    color: colors.white,
    fontSize: 12,
    fontWeight: '800'
  },
  itemRow: {
    borderTopColor: colors.borderLight,
    borderTopWidth: 1,
    paddingVertical: 8
  },
  itemHeader: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'flex-start'
  },
  itemName: {
    color: colors.text,
    fontSize: 13,
    fontWeight: '800',
    flex: 1
  },
  itemTotal: {
    color: colors.primary,
    fontSize: 13,
    fontWeight: '900',
    marginLeft: 8
  },
  itemMeta: {
    color: colors.muted,
    fontSize: 11,
    marginTop: 2
  },
  addPaymentBtn: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 2,
    backgroundColor: colors.primarySubtle,
    borderColor: colors.infoBorder,
    borderWidth: 1,
    borderRadius: 6,
    paddingHorizontal: 8,
    paddingVertical: 3
  },
  addPaymentText: {
    color: colors.primary,
    fontSize: 11,
    fontWeight: '800'
  },
  paymentRow: {
    flexDirection: 'row',
    alignItems: 'center',
    borderTopColor: colors.borderLight,
    borderTopWidth: 1,
    paddingVertical: 8
  },
  paymentMethod: {
    color: colors.text,
    fontSize: 13,
    fontWeight: '800'
  },
  paymentMeta: {
    color: colors.muted,
    fontSize: 11,
    marginTop: 2
  },
  paymentAmount: {
    color: colors.success,
    fontSize: 13,
    fontWeight: '900'
  },
  receiptBtn: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 3,
    backgroundColor: colors.primarySubtle,
    borderColor: colors.infoBorder,
    borderWidth: 1,
    borderRadius: 4,
    paddingHorizontal: 6,
    paddingVertical: 2
  },
  receiptBtnText: {
    color: colors.primary,
    fontSize: 10,
    fontWeight: '700'
  },
  breakdownRow: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    paddingVertical: 5
  },
  breakdownLabel: {
    color: colors.muted,
    fontSize: 12,
    fontWeight: '600'
  },
  breakdownVal: {
    color: colors.text,
    fontSize: 12,
    fontWeight: '800'
  },
  grandRow: {
    borderTopColor: colors.borderLight,
    borderTopWidth: 1,
    flexDirection: 'row',
    justifyContent: 'space-between',
    marginTop: 6,
    paddingTop: 8
  },
  grandText: {
    color: colors.primary,
    fontSize: 16,
    fontWeight: '900'
  }
});

export default OrderDetailScreen;
