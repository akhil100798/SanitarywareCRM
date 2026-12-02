import React, { useEffect, useMemo, useState } from 'react';
import {
  ActivityIndicator,
  Alert,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  TouchableOpacity,
  View
} from 'react-native';
import AsyncStorage from '@react-native-async-storage/async-storage';
import { PackageCheck, Plus, Search, Trash2, Truck, X } from 'lucide-react-native';
import { getErrorMessage } from '../api/client';
import { distributorService, productService } from '../api/services';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';
import { typography } from '../theme/tokens';
import { calculateDistributorStockDeltas } from '../utils/distributorInvoice';
import { formatMoney, todayIso } from '../utils/formatters';
import { canViewFinancialReports } from '../utils/roleAccess';
import { AnimatedBottomSheet, ScalePressable } from './AnimatedPrimitives';
import FormErrorBanner from './FormErrorBanner';

export const DIST_INVOICE_HISTORY_KEY = '@crm_dist_invoice_history';

const DistributorInvoiceModal = ({ visible, onClose, onSuccess }) => {
  const { user } = useAuth();
  const { colors } = useTheme();
  const canLoadDistributors = canViewFinancialReports(user?.role);

  const [distributors, setDistributors] = useState([]);
  const [selectedDistributor, setSelectedDistributor] = useState(null);
  const [supplierName, setSupplierName] = useState('');
  const [invoiceNumber, setInvoiceNumber] = useState('');

  const [products, setProducts] = useState([]);
  const [productQuery, setProductQuery] = useState('');
  const [lines, setLines] = useState([]);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!visible) return;
    let active = true;
    setError('');
    Promise.all([
      canLoadDistributors ? distributorService.getActive().catch(() => []) : Promise.resolve([]),
      productService.getProducts({ size: 80 }).catch(() => [])
    ]).then(([distList, prodList]) => {
      if (!active) return;
      const safeDist = Array.isArray(distList) ? distList : [];
      setDistributors(safeDist);
      if (safeDist.length && !selectedDistributor) {
        setSelectedDistributor(safeDist[0]);
      }
      setProducts(Array.isArray(prodList) ? prodList : []);
    });
    return () => {
      active = false;
    };
  }, [visible, canLoadDistributors, selectedDistributor]);

  const filteredProducts = useMemo(() => {
    const q = productQuery.trim().toLowerCase();
    if (!q) return products.slice(0, 6);
    return products
      .filter(
        (p) =>
          String(p.name || '').toLowerCase().includes(q) ||
          String(p.sku || '').toLowerCase().includes(q)
      )
      .slice(0, 8);
  }, [products, productQuery]);

  const deltaSummary = useMemo(() => calculateDistributorStockDeltas(lines), [lines]);

  const handleAddProductLine = (prod) => {
    setLines((curr) => {
      if (curr.some((l) => l.productId === prod.id)) return curr;
      return [
        ...curr,
        {
          productId: prod.id,
          sku: prod.sku,
          productName: prod.name,
          currentStock: prod.stockQuantity ?? 0,
          receivedQuantity: '10',
          unitCost: String(prod.purchasePrice ?? prod.sellingPrice ?? 0)
        }
      ];
    });
  };

  const updateLine = (productId, field, value) => {
    setLines((curr) =>
      curr.map((l) => (l.productId === productId ? { ...l, [field]: value } : l))
    );
  };

  const handleRemoveLine = (productId) => {
    setLines((curr) => curr.filter((l) => l.productId !== productId));
  };

  const handleSubmit = async () => {
    const invNo = invoiceNumber.trim();
    const resolvedSupplier = selectedDistributor?.name || supplierName.trim();
    if (!resolvedSupplier) {
      setError('Select a distributor or enter supplier name.');
      return;
    }
    if (!invNo) {
      setError('Distributor Invoice Number is required.');
      return;
    }
    if (!deltaSummary.isValid) {
      setError(deltaSummary.errors[0] || 'Add at least one valid product line with positive quantity.');
      return;
    }

    try {
      setSaving(true);
      setError('');
      const reason = `DIST_INVOICE:${invNo} [${resolvedSupplier}]`;

      await Promise.all(
        deltaSummary.lines.map((line) =>
          productService.updateStock(line.productId, line.receivedQuantity, reason)
        )
      );

      // Persist local distributor invoice receipt history for Distributors hub
      const existingRaw = await AsyncStorage.getItem(DIST_INVOICE_HISTORY_KEY);
      const existing = existingRaw ? JSON.parse(existingRaw) : [];
      const record = {
        id: `dinv-${Date.now()}`,
        invoiceNumber: invNo,
        distributorId: selectedDistributor?.id || null,
        distributorName: resolvedSupplier,
        receivedDate: todayIso(),
        totalUnits: deltaSummary.totalUnitsReceived,
        totalAmount: deltaSummary.totalInvoiceAmount,
        lineCount: deltaSummary.lineCount,
        receivedBy: user?.fullName || user?.username || 'Staff'
      };
      await AsyncStorage.setItem(DIST_INVOICE_HISTORY_KEY, JSON.stringify([record, ...existing].slice(0, 50)));

      Alert.alert(
        'Stock Updated',
        `Added ${deltaSummary.totalUnitsReceived} units across ${deltaSummary.lineCount} SKUs for invoice ${invNo}.`
      );
      setInvoiceNumber('');
      setLines([]);
      onSuccess?.(record);
      onClose();
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setSaving(false);
    }
  };

  return (
    <AnimatedBottomSheet visible={visible} onClose={onClose} maxHeight="92%">
      <View style={[styles.header, { borderBottomColor: colors.border }]}>
        <View style={styles.titleRow}>
          <Truck size={18} color={colors.primary} />
          <View>
            <Text style={[styles.title, { color: colors.text }]}>Distributor Invoice Stock-In</Text>
            <Text style={[styles.subtitle, { color: colors.muted }]}>
              Increment live showroom stock from supplier invoice
            </Text>
          </View>
        </View>
        <TouchableOpacity onPress={onClose} style={styles.closeBtn} disabled={saving}>
          <X size={20} color={colors.muted} />
        </TouchableOpacity>
      </View>

      <ScrollView contentContainerStyle={styles.body} showsVerticalScrollIndicator={false}>
        <FormErrorBanner message={error} />

        {distributors.length > 0 ? (
          <>
            <Text style={[styles.fieldLabel, { color: colors.muted }]}>Distributor / Supplier *</Text>
            <ScrollView horizontal showsHorizontalScrollIndicator={false} style={styles.pillRow}>
              {distributors.map((dist) => {
                const selected = selectedDistributor?.id === dist.id;
                return (
                  <TouchableOpacity
                    key={dist.id}
                    onPress={() => setSelectedDistributor(dist)}
                    style={[
                      styles.choicePill,
                      {
                        backgroundColor: selected ? colors.primarySubtle : colors.background,
                        borderColor: selected ? colors.primary : colors.border
                      }
                    ]}
                  >
                    <Text style={[styles.choiceText, { color: selected ? colors.primary : colors.text }]}>
                      {dist.name}
                    </Text>
                  </TouchableOpacity>
                );
              })}
            </ScrollView>
          </>
        ) : (
          <TextInput
            placeholder="Supplier / Distributor Name *"
            placeholderTextColor={colors.muted}
            value={supplierName}
            onChangeText={setSupplierName}
            style={[styles.input, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
          />
        )}

        <TextInput
          placeholder="Distributor Invoice Number * (e.g. INV-2026-084)"
          placeholderTextColor={colors.muted}
          value={invoiceNumber}
          onChangeText={setInvoiceNumber}
          autoCapitalize="characters"
          style={[styles.input, typography.mono, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
        />

        <View style={[styles.searchBox, { borderColor: colors.border, backgroundColor: colors.background }]}>
          <Search size={15} color={colors.muted} />
          <TextInput
            placeholder="Search SKU or product name to receive..."
            placeholderTextColor={colors.muted}
            value={productQuery}
            onChangeText={setProductQuery}
            style={[styles.searchInput, { color: colors.text }]}
          />
        </View>

        <ScrollView horizontal showsHorizontalScrollIndicator={false}>
          {filteredProducts.map((p) => (
            <TouchableOpacity
              key={p.id}
              onPress={() => handleAddProductLine(p)}
              style={[styles.pickCard, { borderColor: colors.border, backgroundColor: colors.background }]}
            >
              <Plus size={13} color={colors.primary} />
              <View style={{ flex: 1 }}>
                <Text style={[styles.pickName, { color: colors.text }]} numberOfLines={1}>
                  {p.name}
                </Text>
                <Text style={[styles.pickMeta, typography.mono, { color: colors.muted }]}>
                  {p.sku} • Cur: {p.stockQuantity ?? 0}
                </Text>
              </View>
            </TouchableOpacity>
          ))}
        </ScrollView>

        {lines.map((line) => (
          <View key={line.productId} style={[styles.lineCard, { borderColor: colors.border, backgroundColor: colors.surface }]}>
            <View style={styles.lineTop}>
              <View style={{ flex: 1 }}>
                <Text style={[styles.lineTitle, { color: colors.text }]} numberOfLines={1}>
                  {line.productName}
                </Text>
                <Text style={[styles.lineSub, typography.mono, { color: colors.muted }]}>
                  {line.sku} • Current: {line.currentStock} {'->'} New: {line.currentStock + (Number(line.receivedQuantity) || 0)}
                </Text>
              </View>
              <TouchableOpacity onPress={() => handleRemoveLine(line.productId)}>
                <Trash2 size={15} color={colors.danger} />
              </TouchableOpacity>
            </View>
            <View style={styles.lineInputs}>
              <View style={{ flex: 1 }}>
                <Text style={[styles.miniLabel, { color: colors.muted }]}>Qty Received</Text>
                <TextInput
                  value={String(line.receivedQuantity)}
                  onChangeText={(v) => updateLine(line.productId, 'receivedQuantity', v)}
                  keyboardType="numeric"
                  style={[styles.miniInput, typography.mono, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
                />
              </View>
              <View style={{ flex: 1 }}>
                <Text style={[styles.miniLabel, { color: colors.muted }]}>Unit Cost (INR)</Text>
                <TextInput
                  value={String(line.unitCost)}
                  onChangeText={(v) => updateLine(line.productId, 'unitCost', v)}
                  keyboardType="numeric"
                  style={[styles.miniInput, typography.mono, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
                />
              </View>
            </View>
          </View>
        ))}

        {deltaSummary.lineCount > 0 ? (
          <View style={[styles.summaryBox, { backgroundColor: colors.primarySubtle, borderColor: colors.primaryBorder }]}>
            <Text style={[styles.summaryText, { color: colors.primary }]}>
              Total Stock In: +{deltaSummary.totalUnitsReceived} units • Value: {formatMoney(deltaSummary.totalInvoiceAmount)}
            </Text>
          </View>
        ) : null}
      </ScrollView>

      <View style={[styles.footer, { borderTopColor: colors.border, backgroundColor: colors.surface }]}>
        <ScalePressable
          onPress={handleSubmit}
          disabled={saving}
          style={[styles.submitBtn, { backgroundColor: colors.primary, opacity: saving ? 0.6 : 1 }]}
        >
          {saving ? (
            <ActivityIndicator size="small" color="#FFFFFF" />
          ) : (
            <>
              <PackageCheck size={17} color="#FFFFFF" />
              <Text style={styles.submitText}>Confirm Stock-In ({deltaSummary.totalUnitsReceived} Units)</Text>
            </>
          )}
        </ScalePressable>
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
  titleRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10
  },
  title: {
    fontSize: 16,
    fontWeight: '900'
  },
  subtitle: {
    fontSize: 11,
    marginTop: 1
  },
  closeBtn: {
    padding: 6
  },
  body: {
    padding: 16,
    gap: 10
  },
  fieldLabel: {
    fontSize: 11,
    fontWeight: '800',
    textTransform: 'uppercase'
  },
  pillRow: {
    flexDirection: 'row'
  },
  choicePill: {
    borderWidth: 1,
    borderRadius: 999,
    paddingHorizontal: 12,
    paddingVertical: 6,
    marginRight: 8
  },
  choiceText: {
    fontSize: 12,
    fontWeight: '700'
  },
  input: {
    borderWidth: 1,
    borderRadius: 8,
    paddingHorizontal: 10,
    paddingVertical: 9,
    fontSize: 13
  },
  searchBox: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
    borderWidth: 1,
    borderRadius: 8,
    paddingHorizontal: 10,
    paddingVertical: 6
  },
  searchInput: {
    flex: 1,
    fontSize: 13
  },
  pickCard: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6,
    borderWidth: 1,
    borderRadius: 8,
    padding: 8,
    marginRight: 8,
    width: 170
  },
  pickName: {
    fontSize: 12,
    fontWeight: '700'
  },
  pickMeta: {
    fontSize: 10
  },
  lineCard: {
    borderWidth: 1,
    borderRadius: 10,
    padding: 10,
    gap: 8
  },
  lineTop: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8
  },
  lineTitle: {
    fontSize: 13,
    fontWeight: '800'
  },
  lineSub: {
    fontSize: 11,
    marginTop: 2
  },
  lineInputs: {
    flexDirection: 'row',
    gap: 8
  },
  miniLabel: {
    fontSize: 10,
    fontWeight: '700',
    marginBottom: 4
  },
  miniInput: {
    borderWidth: 1,
    borderRadius: 6,
    paddingHorizontal: 8,
    paddingVertical: 6,
    fontSize: 13
  },
  summaryBox: {
    borderWidth: 1,
    borderRadius: 8,
    padding: 10
  },
  summaryText: {
    fontSize: 12,
    fontWeight: '800'
  },
  footer: {
    padding: 14,
    borderTopWidth: 1
  },
  submitBtn: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 8,
    borderRadius: 10,
    paddingVertical: 13
  },
  submitText: {
    color: '#FFFFFF',
    fontSize: 14,
    fontWeight: '900'
  }
});

export default DistributorInvoiceModal;
