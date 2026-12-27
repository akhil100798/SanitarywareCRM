import React, { useState } from 'react';
import {
  ActivityIndicator,
  Alert,
  Linking,
  ScrollView,
  StyleSheet,
  Text,
  TouchableOpacity,
  View
} from 'react-native';
import {
  CheckCircle2,
  Download,
  FileText,
  MessageCircle,
  X
} from 'lucide-react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { getErrorMessage } from '../api/client';
import { openDownloadedPdf, orderService } from '../api/services';
import { useTheme } from '../context/ThemeContext';
import { typography } from '../theme/tokens';
import { formatMoney } from '../utils/formatters';
import {
  buildWhatsAppBillUrl,
  calculateQuickSaleLine,
  formatWhatsAppBillMessage
} from '../utils/quickSale';
import { AnimatedBottomSheet, ScalePressable } from './AnimatedPrimitives';
import StatusPill from './StatusPill';

const GstInvoiceModal = ({ visible, receipt, onClose }) => {
  const { colors } = useTheme();
  const insets = useSafeAreaInsets();
  const [downloadingPdf, setDownloadingPdf] = useState(false);
  const [sharingWhatsApp, setSharingWhatsApp] = useState(false);

  if (!receipt) return null;

  const { order, items = [], totals, customerName, customerPhone, paymentMethod, storeName, isOfflineDraft } = receipt;
  const isInterState = Boolean(
    totals?.isInterState || Number(totals?.igstAmount) > 0 || Number(order?.igstAmount) > 0
  );
  const igstValue = Number(totals?.igstAmount ?? order?.igstAmount ?? totals?.totalTax ?? 0);
  const orderNumber = order?.orderNumber || (order?.id ? `ORD-${order.id}` : 'POS-DRAFT');
  const paidAmt = Number(receipt?.paidAmount ?? order?.paidAmount ?? (paymentMethod === 'CREDIT' ? 0 : (totals?.grandTotal ?? 0)));
  const balanceAmt = Number(receipt?.balanceAmount ?? order?.balanceAmount ?? Math.max(0, (totals?.grandTotal ?? 0) - paidAmt));
  const isPartialSettlement = paymentMethod !== 'CREDIT' && paidAmt > 0 && balanceAmt > 0;
  const settlementLabel = paymentMethod === 'CREDIT' || paidAmt <= 0
    ? 'CREDIT (UNPAID)'
    : isPartialSettlement
      ? `PARTIAL • ${paymentMethod}`
      : `PAID • ${paymentMethod}`;
  const settlementTypeBadge = paymentMethod === 'CREDIT' || paidAmt <= 0 || isPartialSettlement ? 'warning' : 'success';

  const handleSendWhatsApp = async () => {
    try {
      setSharingWhatsApp(true);
      const msg = formatWhatsAppBillMessage({
        orderNumber,
        customerName,
        items,
        totals,
        paymentMethod,
        paidAmount: paidAmt,
        balanceAmount: balanceAmt,
        storeName: storeName || 'PravahDesk CRM'
      });

      if (order?.id) {
        try {
          await orderService.shareInvoiceOnWhatsApp(order.id, {
            fileName: `invoice-${orderNumber}.pdf`,
            phoneNumber: customerPhone,
            caption: `GST Tax Invoice ${orderNumber} (${formatMoney(totals?.grandTotal)})`
          });
          return;
        } catch (pdfErr) {
          if (String(pdfErr?.message || '').includes('Failed to download PDF')) {
            throw pdfErr;
          }
          // Fall back to WhatsApp text deep link only if native PDF sharing is unavailable.
        }
      }

      const url = buildWhatsAppBillUrl(customerPhone, msg);
      const canOpen = await Linking.canOpenURL(url);
      if (canOpen) {
        await Linking.openURL(url);
      } else {
        Alert.alert('WhatsApp Unavailable', 'WhatsApp could not be opened on this device.');
      }
    } catch (err) {
      Alert.alert('WhatsApp Error', getErrorMessage(err));
    } finally {
      setSharingWhatsApp(false);
    }
  };

  const handleDownloadPdf = async () => {
    if (!order?.id) {
      Alert.alert('Offline Draft', 'PDF download requires syncing this bill to the server first.');
      return;
    }
    try {
      setDownloadingPdf(true);
      const result = await orderService.downloadInvoice(order.id, `invoice-${orderNumber}.pdf`);
      const targetToOpen = result?.localUri || result?.uri;
      Alert.alert(
        'Invoice Downloaded',
        `Saved to ${result?.locationLabel || result?.fileName || `invoice-${orderNumber}.pdf`}.`,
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
      setDownloadingPdf(false);
    }
  };

  return (
    <AnimatedBottomSheet visible={visible} onClose={onClose} maxHeight="92%">
      <View style={[styles.header, { borderBottomColor: colors.border }]}>
        <View style={styles.headerLeft}>
          <View style={[styles.badgeIcon, { backgroundColor: colors.successBg }]}>
            <CheckCircle2 size={20} color={colors.success} />
          </View>
          <View>
            <Text style={[styles.title, { color: colors.text }]}>
              {isOfflineDraft ? 'Saved to Offline Outbox' : 'GST Tax Invoice'}
            </Text>
            <Text style={[styles.subtitle, typography.mono, { color: colors.muted }]}>
              {orderNumber}
            </Text>
          </View>
        </View>
        <TouchableOpacity
          onPress={onClose}
          style={styles.closeBtn}
          hitSlop={{ top: 10, bottom: 10, left: 10, right: 10 }}
          accessibilityRole="button"
          accessibilityLabel="Close receipt"
        >
          <X size={20} color={colors.muted} />
        </TouchableOpacity>
      </View>

      <ScrollView contentContainerStyle={styles.body} showsVerticalScrollIndicator={false}>
        <View style={[styles.metaCard, { backgroundColor: colors.background, borderColor: colors.border }]}>
          <View style={styles.metaRow}>
            <Text style={[styles.metaLabel, { color: colors.muted }]}>Customer</Text>
            <Text style={[styles.metaVal, { color: colors.text }]}>{customerName || 'Walk-in Customer'}</Text>
          </View>
          {customerPhone ? (
            <View style={styles.metaRow}>
              <Text style={[styles.metaLabel, { color: colors.muted }]}>WhatsApp</Text>
              <Text style={[styles.metaVal, typography.mono, { color: colors.text }]}>{customerPhone}</Text>
            </View>
          ) : null}
          <View style={styles.metaRow}>
            <Text style={[styles.metaLabel, { color: colors.muted }]}>Settlement</Text>
            <StatusPill
              label={settlementLabel}
              type={settlementTypeBadge}
              size="sm"
            />
          </View>
        </View>

        <View style={[styles.itemsCard, { backgroundColor: colors.surface, borderColor: colors.border }]}>
          <View style={styles.sectionHead}>
            <FileText size={14} color={colors.primary} />
            <Text style={[styles.sectionTitle, { color: colors.text }]}>Line Items ({items.length})</Text>
          </View>
          {items.map((item, idx) => {
            const line = calculateQuickSaleLine(item);
            return (
              <View
                key={`${item.id}-${idx}`}
                style={[styles.lineRow, { borderTopColor: colors.borderLight }]}
              >
                <View style={{ flex: 1, marginRight: 8 }}>
                  <Text style={[styles.lineName, { color: colors.text }]} numberOfLines={1}>
                    {item.name || item.productName}
                  </Text>
                  <Text style={[styles.lineMeta, typography.mono, { color: colors.muted }]}>
                    {item.quantity} x {formatMoney(item.unitPrice)} • GST {line.gstRate}%
                  </Text>
                </View>
                <Text style={[styles.lineAmount, typography.tabularNumber, { color: colors.text }]}>
                  {formatMoney(line.lineTotal)}
                </Text>
              </View>
            );
          })}
        </View>

        <View style={[styles.totalsCard, { backgroundColor: colors.surface, borderColor: colors.border }]}>
          <View style={styles.totalRow}>
            <Text style={[styles.totalLabel, { color: colors.muted }]}>Taxable Subtotal</Text>
            <Text style={[styles.totalVal, typography.tabularNumber, { color: colors.text }]}>
              {formatMoney(totals?.subtotal)}
            </Text>
          </View>
          {Number(totals?.discountAmount || 0) > 0 ? (
            <View style={styles.totalRow}>
              <Text style={[styles.totalLabel, { color: colors.muted }]}>Retail Discount</Text>
              <Text style={[styles.totalVal, typography.tabularNumber, { color: colors.danger }]}>
                - {formatMoney(totals.discountAmount)}
              </Text>
            </View>
          ) : null}
          {isInterState ? (
            <View style={styles.totalRow}>
              <Text style={[styles.totalLabel, { color: colors.muted }]}>IGST</Text>
              <Text style={[styles.totalVal, typography.tabularNumber, { color: colors.text }]}>
                {formatMoney(igstValue)}
              </Text>
            </View>
          ) : (
            <>
              <View style={styles.totalRow}>
                <Text style={[styles.totalLabel, { color: colors.muted }]}>CGST</Text>
                <Text style={[styles.totalVal, typography.tabularNumber, { color: colors.text }]}>
                  {formatMoney(totals?.cgstAmount)}
                </Text>
              </View>
              <View style={styles.totalRow}>
                <Text style={[styles.totalLabel, { color: colors.muted }]}>SGST</Text>
                <Text style={[styles.totalVal, typography.tabularNumber, { color: colors.text }]}>
                  {formatMoney(totals?.sgstAmount)}
                </Text>
              </View>
            </>
          )}
          <View style={[styles.grandRow, { borderTopColor: colors.border }]}>
            <Text style={[styles.grandLabel, { color: colors.text }]}>Grand Total</Text>
            <Text style={[styles.grandVal, typography.tabularNumber, { color: colors.primary }]}>
              {formatMoney(totals?.grandTotal)}
            </Text>
          </View>
          {(isPartialSettlement || paymentMethod === 'CREDIT' || balanceAmt > 0) ? (
            <>
              <View style={[styles.totalRow, { marginTop: 8 }]}>
                <Text style={[styles.totalLabel, { color: colors.muted }]}>Paid Now</Text>
                <Text style={[styles.totalVal, typography.tabularNumber, { color: colors.success }]}>
                  {formatMoney(paidAmt)}
                </Text>
              </View>
              <View style={styles.totalRow}>
                <Text style={[styles.totalLabel, { color: colors.muted, fontWeight: '800' }]}>Balance Due</Text>
                <Text style={[styles.totalVal, typography.tabularNumber, { color: colors.danger, fontWeight: '900' }]}>
                  {formatMoney(balanceAmt)}
                </Text>
              </View>
            </>
          ) : null}
        </View>
      </ScrollView>

      <View
        style={[
          styles.actions,
          {
            borderTopColor: colors.border,
            backgroundColor: colors.surface,
            paddingBottom: Math.max(16, insets.bottom + 14)
          }
        ]}
      >
        <ScalePressable
          onPress={handleSendWhatsApp}
          disabled={sharingWhatsApp}
          style={[styles.whatsappBtn, { backgroundColor: '#059669', opacity: sharingWhatsApp ? 0.7 : 1 }]}
        >
          {sharingWhatsApp ? (
            <ActivityIndicator size="small" color="#FFFFFF" />
          ) : (
            <>
              <MessageCircle size={17} color="#FFFFFF" />
              <Text style={styles.primaryActionText}>
                {order?.id ? 'Send Invoice PDF on WhatsApp' : 'Send Bill on WhatsApp'}
              </Text>
            </>
          )}
        </ScalePressable>

        <View style={styles.secondaryActionsRow}>
          <ScalePressable
            onPress={handleDownloadPdf}
            disabled={downloadingPdf || !order?.id}
            containerStyle={{ flex: 1 }}
            style={[
              styles.secondaryBtn,
              {
                borderColor: colors.border,
                backgroundColor: colors.background,
                opacity: !order?.id ? 0.5 : 1
              }
            ]}
          >
            {downloadingPdf ? (
              <ActivityIndicator size="small" color={colors.primary} />
            ) : (
              <>
                <Download size={15} color={colors.primary} />
                <Text style={[styles.secondaryBtnText, { color: colors.primary }]} numberOfLines={1}>
                  Invoice PDF
                </Text>
              </>
            )}
          </ScalePressable>

          <ScalePressable
            onPress={onClose}
            containerStyle={{ flex: 1 }}
            accessibilityRole="button"
            accessibilityLabel="Done"
            style={[styles.secondaryBtn, { borderColor: colors.border, backgroundColor: colors.background }]}
          >
            <Text style={[styles.secondaryBtnText, { color: colors.text }]} numberOfLines={1}>Done</Text>
          </ScalePressable>
        </View>
      </View>
    </AnimatedBottomSheet>
  );
};

const styles = StyleSheet.create({
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: 16,
    paddingVertical: 12,
    borderBottomWidth: 1
  },
  headerLeft: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10
  },
  badgeIcon: {
    width: 38,
    height: 38,
    borderRadius: 10,
    alignItems: 'center',
    justifyContent: 'center'
  },
  title: {
    fontSize: 16,
    fontWeight: '900'
  },
  subtitle: {
    fontSize: 12,
    fontWeight: '700',
    marginTop: 1
  },
  closeBtn: {
    padding: 6
  },
  body: {
    padding: 16,
    gap: 12
  },
  metaCard: {
    borderRadius: 12,
    borderWidth: 1,
    padding: 12,
    gap: 8
  },
  metaRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between'
  },
  metaLabel: {
    fontSize: 12,
    fontWeight: '600'
  },
  metaVal: {
    fontSize: 13,
    fontWeight: '800'
  },
  itemsCard: {
    borderRadius: 12,
    borderWidth: 1,
    padding: 12
  },
  sectionHead: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6,
    marginBottom: 8
  },
  sectionTitle: {
    fontSize: 13,
    fontWeight: '800'
  },
  lineRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingVertical: 8,
    borderTopWidth: 1
  },
  lineName: {
    fontSize: 13,
    fontWeight: '700'
  },
  lineMeta: {
    fontSize: 11,
    marginTop: 2
  },
  lineAmount: {
    fontSize: 13,
    fontWeight: '800'
  },
  totalsCard: {
    borderRadius: 12,
    borderWidth: 1,
    padding: 12,
    gap: 6
  },
  totalRow: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center'
  },
  totalLabel: {
    fontSize: 12,
    fontWeight: '600'
  },
  totalVal: {
    fontSize: 13,
    fontWeight: '700'
  },
  grandRow: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    marginTop: 6,
    paddingTop: 10,
    borderTopWidth: 1
  },
  grandLabel: {
    fontSize: 15,
    fontWeight: '900'
  },
  grandVal: {
    fontSize: 20,
    fontWeight: '900'
  },
  actions: {
    padding: 16,
    borderTopWidth: 1,
    gap: 10
  },
  whatsappBtn: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 8,
    borderRadius: 10,
    paddingVertical: 13
  },
  primaryActionText: {
    color: '#FFFFFF',
    fontSize: 14,
    fontWeight: '800'
  },
  secondaryActionsRow: {
    flexDirection: 'row',
    gap: 10
  },
  secondaryBtn: {
    flex: 1,
    minHeight: 44,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 6,
    borderWidth: 1,
    borderRadius: 10,
    paddingHorizontal: 10,
    paddingVertical: 11
  },
  secondaryBtnText: {
    fontSize: 13,
    fontWeight: '800'
  }
});

export default GstInvoiceModal;
