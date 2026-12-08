import AsyncStorage from '@react-native-async-storage/async-storage';
import {
  CheckCircle2,
  FileText,
  History,
  Info,
  PackageCheck,
  Plus,
  Search,
  Trash2,
  Truck,
  Upload,
  X
} from 'lucide-react-native';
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
import { getErrorMessage } from '../api/client';
import {
  brandService,
  distributorInvoiceService,
  distributorService,
  productService
} from '../api/services';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';
import { typography } from '../theme/tokens';
import {
  buildDistributorInvoiceConfirmPayload,
  calculateDistributorStockDeltas,
  recalculateInvoicePreviewItems
} from '../utils/distributorInvoice';
import { formatMoney } from '../utils/formatters';
import { canAddDistributorInvoice, canCreateListResource } from '../utils/roleAccess';
import { AnimatedBottomSheet, ScalePressable } from './AnimatedPrimitives';
import FormErrorBanner from './FormErrorBanner';

let DocumentPicker = null;
try {
  DocumentPicker = require('expo-document-picker');
} catch {
  DocumentPicker = null;
}

export const DIST_INVOICE_HISTORY_KEY = '@sanitaryware_dist_invoice_history';

const DistributorInvoiceModal = ({ visible, onClose, onSuccess }) => {
  const { user } = useAuth();
  const { colors } = useTheme();
  const canCreateDistributor = canCreateListResource(user?.role, 'brands');
  const canSubmit = canAddDistributorInvoice(user?.role);

  const [mode, setMode] = useState('PDF'); // 'PDF' | 'MANUAL' | 'HISTORY'
  const [brands, setBrands] = useState([]);
  const [selectedBrandId, setSelectedBrandId] = useState(null);
  const [distributors, setDistributors] = useState([]);
  const [selectedDistributorId, setSelectedDistributorId] = useState(null);
  const [supplierName, setSupplierName] = useState('');
  const [invoiceNo, setInvoiceNo] = useState('');
  const [storeDiscountOverride, setStoreDiscountOverride] = useState('');

  // Quick-add distributor inline form
  const [showNewDist, setShowNewDist] = useState(false);
  const [newDistName, setNewDistName] = useState('');
  const [newDistPhone, setNewDistPhone] = useState('');
  const [newDistGstin, setNewDistGstin] = useState('');
  const [creatingDist, setCreatingDist] = useState(false);

  // PDF Invoice workflow state
  const [pdfAsset, setPdfAsset] = useState(null);
  const [analyzingPdf, setAnalyzingPdf] = useState(false);
  const [previewResult, setPreviewResult] = useState(null);
  const [previewLines, setPreviewLines] = useState([]);

  // Manual fallback state
  const [products, setProducts] = useState([]);
  const [query, setQuery] = useState('');
  const [manualLines, setManualLines] = useState([]);

  // Saved invoice history state
  const [serverHistory, setServerHistory] = useState([]);
  const [localHistory, setLocalHistory] = useState([]);

  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!visible) return;
    let mounted = true;
    const load = async () => {
      try {
        const [brandList, distList, invList, rawLocalHist] = await Promise.all([
          brandService.getActive().catch(() => brandService.getAll().catch(() => [])),
          canSubmit
            ? distributorService.getActive().catch(() => distributorService.getAll({ size: 100 }).catch(() => []))
            : Promise.resolve([]),
          canSubmit
            ? distributorInvoiceService.getAll({ size: 25 }).catch(() => [])
            : Promise.resolve([]),
          AsyncStorage.getItem(DIST_INVOICE_HISTORY_KEY)
        ]);
        if (!mounted) return;
        const safeBrands = Array.isArray(brandList) ? brandList : [];
        const safeDists = Array.isArray(distList) ? distList : [];
        setBrands(safeBrands);
        setSelectedBrandId((curr) => curr || safeBrands[0]?.id || null);
        setDistributors(safeDists);
        setSelectedDistributorId((curr) => curr || safeDists[0]?.id || null);
        setServerHistory(Array.isArray(invList) ? invList : []);
        if (rawLocalHist) {
          try {
            const parsed = JSON.parse(rawLocalHist);
            setLocalHistory(Array.isArray(parsed) ? parsed : []);
          } catch {
            setLocalHistory([]);
          }
        }
      } catch {
        // Non-blocking initial load
      }
    };
    load();
    return () => {
      mounted = false;
    };
  }, [visible, canSubmit]);

  useEffect(() => {
    if (!visible || mode !== 'MANUAL') return;
    let mounted = true;
    const loadProducts = async () => {
      try {
        const page = await productService.getFilteredPage(query, {
          size: 60,
          ...(selectedBrandId ? { brandId: selectedBrandId } : {})
        });
        if (mounted) {
          setProducts(Array.isArray(page?.content) ? page.content : []);
        }
      } catch {
        if (mounted) setProducts([]);
      }
    };
    loadProducts();
    return () => {
      mounted = false;
    };
  }, [visible, mode, query, selectedBrandId]);

  const recalculatedPreview = useMemo(
    () => recalculateInvoicePreviewItems(previewLines, storeDiscountOverride),
    [previewLines, storeDiscountOverride]
  );

  const manualDeltaSummary = useMemo(
    () => calculateDistributorStockDeltas(manualLines),
    [manualLines]
  );

  const handleCreateDistributor = async () => {
    if (!newDistName.trim()) {
      setError('Distributor name is required.');
      return;
    }
    try {
      setCreatingDist(true);
      setError('');
      const created = await distributorService.create({
        name: newDistName.trim(),
        phoneNumber: newDistPhone.trim() || undefined,
        gstNumber: newDistGstin.trim().toUpperCase() || undefined,
        isActive: true
      });
      setDistributors((curr) => [created, ...curr.filter((d) => d.id !== created.id)]);
      setSelectedDistributorId(created.id);
      setSupplierName(created.name || '');
      setNewDistName('');
      setNewDistPhone('');
      setNewDistGstin('');
      setShowNewDist(false);
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setCreatingDist(false);
    }
  };

  const handlePickPdf = async () => {
    try {
      setError('');
      if (!DocumentPicker?.getDocumentAsync) {
        setError('Document picker native module is unavailable on this build.');
        return;
      }
      const result = await DocumentPicker.getDocumentAsync({
        type: 'application/pdf',
        copyToCacheDirectory: true
      });
      if (result.canceled || !result.assets?.[0]) return;
      setPdfAsset(result.assets[0]);
      setPreviewResult(null);
      setPreviewLines([]);
    } catch (err) {
      setError(getErrorMessage(err));
    }
  };

  const handleAnalyzePdf = async () => {
    if (!selectedBrandId) {
      setError('Select the Brand for this distributor bill PDF first.');
      return;
    }
    if (!pdfAsset) {
      setError('Choose a Distributor Invoice Bill PDF to analyze.');
      return;
    }
    try {
      setAnalyzingPdf(true);
      setError('');
      const selectedDist = distributors.find((d) => d.id === selectedDistributorId);
      const preview = await distributorInvoiceService.preview(selectedBrandId, pdfAsset, {
        distributorId: selectedDistributorId,
        supplierName: supplierName.trim() || selectedDist?.name
      });
      setPreviewResult(preview);
      setPreviewLines(Array.isArray(preview.items) ? preview.items : []);
      if (preview.invoiceNumber && !invoiceNo.trim()) {
        setInvoiceNo(preview.invoiceNumber);
      }
      if (preview.supplierName && !supplierName.trim()) {
        setSupplierName(preview.supplierName);
      }
      if (preview.storeDiscountPercentage !== null && preview.storeDiscountPercentage !== undefined) {
        setStoreDiscountOverride(String(preview.storeDiscountPercentage));
      }
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setAnalyzingPdf(false);
    }
  };

  const updatePreviewLine = (index, field, value) => {
    setPreviewLines((curr) =>
      curr.map((line, i) => {
        if (i !== index) return line;
        if (field === 'netUnitCost') {
          return { ...line, netUnitCost: value, _customNetUnitCost: value };
        }
        return { ...line, [field]: value };
      })
    );
  };

  const toggleCreateIfMissing = (index) => {
    setPreviewLines((curr) =>
      curr.map((line, i) => (i === index ? { ...line, createIfMissing: !line.createIfMissing } : line))
    );
  };

  const handleRemovePreviewLine = (index) => {
    setPreviewLines((curr) => curr.filter((_, i) => i !== index));
  };

  const handleConfirmPdfInvoice = async () => {
    if (!selectedBrandId) {
      setError('Select a Brand before confirming.');
      return;
    }
    if (recalculatedPreview.selectedForStockCount <= 0) {
      setError('No matched or selected items to stock in. Enable "Add as Dealt" on unmatched lines or switch to Manual Stock-In.');
      return;
    }
    try {
      setSaving(true);
      setError('');
      const selectedDist = distributors.find((d) => d.id === selectedDistributorId);
      const payload = buildDistributorInvoiceConfirmPayload({
        preview: previewResult,
        header: {
          brandId: selectedBrandId,
          distributorId: selectedDistributorId,
          supplierName: supplierName.trim() || selectedDist?.name || previewResult?.supplierName,
          invoiceNumber: invoiceNo.trim() || previewResult?.invoiceNumber,
          storeDiscountPercentage: storeDiscountOverride
        },
        items: previewLines
      });
      const saved = await distributorInvoiceService.confirm(payload);
      Alert.alert(
        'Distributor Invoice Stocked',
        `Added +${saved.totalQuantity ?? recalculatedPreview.totalUnits} units across ${saved.totalItems ?? payload.items.length} dealt SKUs${
          saved.storeDiscountPercentage != null ? ` (Store Purchase Discount: ${saved.storeDiscountPercentage}%)` : ''
        }. Customer discount rules remain separate and unchanged.`
      );
      setPdfAsset(null);
      setPreviewResult(null);
      setPreviewLines([]);
      setInvoiceNo('');
      setStoreDiscountOverride('');
      onSuccess?.();
      onClose();
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setSaving(false);
    }
  };

  // Manual fallback handlers
  const handleAddManualProduct = (p) => {
    setError('');
    setManualLines((curr) => {
      if (curr.some((l) => l.productId === p.id)) return curr;
      return [
        ...curr,
        {
          productId: p.id,
          sku: p.sku,
          hsnCode: p.hsnCode,
          productName: p.name,
          currentStock: p.stockQuantity ?? 0,
          receivedQuantity: '1',
          unitRate: String(p.mrp ?? p.sellingPrice ?? 0),
          unitCost: String(p.purchasePrice ?? p.mrp ?? 0),
          storeDiscountPercentage: storeDiscountOverride || ''
        }
      ];
    });
  };

  const handleConfirmManual = async () => {
    if (!manualDeltaSummary.isValid) {
      setError(manualDeltaSummary.errors[0] || 'Add at least one product with a positive quantity.');
      return;
    }
    if (!selectedBrandId) {
      setError('Select the Brand for this distributor receipt.');
      return;
    }
    try {
      setSaving(true);
      setError('');
      const selectedDist = distributors.find((d) => d.id === selectedDistributorId);
      const effectiveSupplier = selectedDist?.name || supplierName.trim() || 'Direct Supplier';
      const payload = {
        brandId: selectedBrandId,
        distributorId: selectedDistributorId,
        supplierName: effectiveSupplier,
        invoiceNumber: invoiceNo.trim() || `MAN-${Date.now().toString().slice(-6)}`,
        fileName: 'manual-stock-in.pdf',
        storeDiscountPercentage: storeDiscountOverride !== '' ? Number(storeDiscountOverride) : null,
        items: manualLines.map((l) => ({
          productId: l.productId,
          sku: l.sku,
          hsnCode: l.hsnCode || null,
          productName: l.productName,
          quantity: Math.max(1, parseInt(l.receivedQuantity, 10) || 1),
          unitRate: Number(l.unitRate || 0),
          storeDiscountPercentage: l.storeDiscountPercentage !== '' ? Number(l.storeDiscountPercentage) : null,
          netUnitCost: Number(l.unitCost || 0)
        }))
      };
      const saved = await distributorInvoiceService.confirm(payload);
      Alert.alert(
        'Stock Updated',
        `Added +${saved.totalQuantity ?? manualDeltaSummary.totalUnitsReceived} units across ${saved.totalItems ?? manualDeltaSummary.lineCount} dealt SKUs.`
      );
      setManualLines([]);
      setInvoiceNo('');
      setStoreDiscountOverride('');
      onSuccess?.();
      onClose();
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setSaving(false);
    }
  };

  const resetAndClose = () => {
    setError('');
    onClose();
  };

  return (
    <AnimatedBottomSheet visible={visible} onClose={resetAndClose} maxHeight="93%">
      <View style={[styles.header, { borderBottomColor: colors.border }]}>
        <View style={styles.titleRow}>
          <Truck size={18} color={colors.primary} />
          <View>
            <Text style={[styles.title, { color: colors.text }]}>Add Distributor Invoice</Text>
            <Text style={[styles.subtitle, { color: colors.muted }]}>
              Select Brand + Bill PDF to update stock & store purchase discounts
            </Text>
          </View>
        </View>
        <TouchableOpacity onPress={resetAndClose} style={styles.closeBtn}>
          <X size={18} color={colors.muted} />
        </TouchableOpacity>
      </View>

      {/* Mode Switcher */}
      <View style={[styles.modeBar, { borderBottomColor: colors.border }]}>
        {[
          { key: 'PDF', label: 'Invoice Bill PDF', icon: FileText },
          { key: 'MANUAL', label: 'Manual Stock-In', icon: PackageCheck },
          { key: 'HISTORY', label: `Receipts (${serverHistory.length})`, icon: History }
        ].map((tab) => {
          const active = mode === tab.key;
          const IconComp = tab.icon;
          return (
            <TouchableOpacity
              key={tab.key}
              onPress={() => {
                setMode(tab.key);
                setError('');
              }}
              style={[
                styles.modeBtn,
                active && { borderBottomColor: colors.primary, borderBottomWidth: 2 }
              ]}
            >
              <IconComp size={14} color={active ? colors.primary : colors.muted} />
              <Text style={[styles.modeText, { color: active ? colors.primary : colors.muted }]}>
                {tab.label}
              </Text>
            </TouchableOpacity>
          );
        })}
      </View>

      <ScrollView contentContainerStyle={styles.body} keyboardShouldPersistTaps="handled">
        <FormErrorBanner message={error} />

        {mode === 'HISTORY' ? (
          serverHistory.length === 0 && localHistory.length === 0 ? (
            <View style={[styles.infoBanner, { backgroundColor: colors.background, borderColor: colors.border }]}>
              <Text style={[styles.infoText, { color: colors.muted }]}>
                No distributor invoice receipts recorded yet. Upload a distributor bill PDF or add manual stock-in to see history here.
              </Text>
            </View>
          ) : (
            <>
              {serverHistory.map((inv) => (
                <View key={`srv-${inv.id}`} style={[styles.lineCard, { borderColor: colors.border, backgroundColor: colors.surface }]}>
                  <View style={styles.lineTop}>
                    <Text style={[styles.lineTitle, { color: colors.text, flex: 1 }]}>
                      {inv.brandName || 'Brand'} • {inv.invoiceNumber || inv.fileName}
                    </Text>
                    <Text style={[styles.badgeText, { color: colors.primary }]}>
                      +{inv.totalQuantity ?? 0} units
                    </Text>
                  </View>
                  <Text style={[styles.lineSub, { color: colors.muted }]}>
                    Supplier: {inv.distributorName || inv.supplierName || 'N/A'} • {inv.totalItems ?? 0} SKUs
                  </Text>
                  <Text style={[styles.lineSub, typography.mono, { color: colors.text }]}>
                    Store Disc: {inv.storeDiscountPercentage != null ? `${inv.storeDiscountPercentage}%` : '--'} • Net: {formatMoney(inv.netAmount ?? 0)}
                  </Text>
                </View>
              ))}
              {localHistory.map((rec, idx) => (
                <View key={`loc-${rec.recordedAt || idx}`} style={[styles.lineCard, { borderColor: colors.border, backgroundColor: colors.surface }]}>
                  <Text style={[styles.lineTitle, { color: colors.text }]}>
                    {rec.supplierName} • {rec.invoiceNo || 'Local Receipt'}
                  </Text>
                  <Text style={[styles.lineSub, { color: colors.muted }]}>
                    +{rec.totalUnitsReceived} units • {formatMoney(rec.totalInvoiceAmount)}
                  </Text>
                </View>
              ))}
            </>
          )
        ) : (
          <>
            {/* Customer Discount Isolation Banner */}
            <View style={[styles.infoBanner, { backgroundColor: colors.primarySubtle, borderColor: colors.primaryBorder }]}>
              <Info size={14} color={colors.primary} />
              <Text style={[styles.infoText, { color: colors.primary }]}>
                Distributor bill discounts update your Store Purchase Cost & activate dealt SKUs only. Customer discount rules remain separate and are configured manually.
              </Text>
            </View>

            {/* Step 1: Brand Selection */}
            <Text style={[styles.fieldLabel, { color: colors.muted }]}>1. Brand *</Text>
            {brands.length === 0 ? (
              <Text style={[styles.helperText, { color: colors.danger }]}>
                No active brands found. Create a Brand first before importing a distributor invoice.
              </Text>
            ) : (
              <ScrollView horizontal showsHorizontalScrollIndicator={false} style={styles.pillRow}>
                {brands.map((b) => {
                  const active = selectedBrandId === b.id;
                  return (
                    <TouchableOpacity
                      key={`brand-${b.id}`}
                      onPress={() => {
                        setSelectedBrandId(b.id);
                        setPreviewResult(null);
                        setPreviewLines([]);
                      }}
                      style={[
                        styles.choicePill,
                        {
                          backgroundColor: active ? colors.primarySubtle : colors.background,
                          borderColor: active ? colors.primary : colors.border
                        }
                      ]}
                    >
                      <Text style={[styles.choiceText, { color: active ? colors.primary : colors.text }]}>
                        {b.name}
                      </Text>
                    </TouchableOpacity>
                  );
                })}
              </ScrollView>
            )}

            {/* Step 2: Distributor Selection + Inline Quick-Create */}
            <View style={styles.sectionHeaderRow}>
              <Text style={[styles.fieldLabel, { color: colors.muted }]}>2. Distributor / Supplier</Text>
              {canCreateDistributor && (
                <TouchableOpacity onPress={() => setShowNewDist((v) => !v)} style={styles.inlineAddBtn}>
                  <Plus size={12} color={colors.primary} />
                  <Text style={[styles.inlineAddText, { color: colors.primary }]}>
                    {showNewDist ? 'Cancel' : 'Add Distributor'}
                  </Text>
                </TouchableOpacity>
              )}
            </View>

            {showNewDist && canCreateDistributor && (
              <View style={[styles.lineCard, { borderColor: colors.primaryBorder, backgroundColor: colors.background }]}>
                <Text style={[styles.miniLabel, { color: colors.primary }]}>New Active Distributor</Text>
                <TextInput
                  placeholder="Distributor Name *"
                  placeholderTextColor={colors.muted}
                  value={newDistName}
                  onChangeText={setNewDistName}
                  style={[styles.input, { borderColor: colors.border, backgroundColor: colors.surface, color: colors.text }]}
                />
                <View style={styles.lineInputs}>
                  <TextInput
                    placeholder="Phone (10-15 digits)"
                    placeholderTextColor={colors.muted}
                    keyboardType="phone-pad"
                    value={newDistPhone}
                    onChangeText={setNewDistPhone}
                    style={[styles.miniInput, { flex: 1, borderColor: colors.border, backgroundColor: colors.surface, color: colors.text }]}
                  />
                  <TextInput
                    placeholder="GSTIN (Optional)"
                    placeholderTextColor={colors.muted}
                    autoCapitalize="characters"
                    value={newDistGstin}
                    onChangeText={setNewDistGstin}
                    style={[styles.miniInput, typography.mono, { flex: 1, borderColor: colors.border, backgroundColor: colors.surface, color: colors.text }]}
                  />
                </View>
                <ScalePressable
                  onPress={handleCreateDistributor}
                  disabled={creatingDist}
                  style={[styles.secondaryBtn, { backgroundColor: colors.primary }]}
                >
                  {creatingDist ? (
                    <ActivityIndicator size="small" color="#FFFFFF" />
                  ) : (
                    <Text style={styles.secondaryBtnText}>Save Active Distributor</Text>
                  )}
                </ScalePressable>
              </View>
            )}

            {distributors.length > 0 ? (
              <ScrollView horizontal showsHorizontalScrollIndicator={false} style={styles.pillRow}>
                {distributors.map((d) => {
                  const active = selectedDistributorId === d.id;
                  return (
                    <TouchableOpacity
                      key={`dist-${d.id}`}
                      onPress={() => {
                        setSelectedDistributorId(active ? null : d.id);
                        if (!active) setSupplierName(d.name || '');
                      }}
                      style={[
                        styles.choicePill,
                        {
                          backgroundColor: active ? colors.primarySubtle : colors.background,
                          borderColor: active ? colors.primary : colors.border
                        }
                      ]}
                    >
                      <Text style={[styles.choiceText, { color: active ? colors.primary : colors.text }]}>
                        {d.name}
                      </Text>
                    </TouchableOpacity>
                  );
                })}
              </ScrollView>
            ) : (
              <Text style={[styles.helperText, { color: colors.muted }]}>
                No active distributors saved yet. Tap "Add Distributor" above or enter Supplier Name / extract from PDF bill.
              </Text>
            )}

            <View style={styles.lineInputs}>
              <TextInput
                placeholder="Supplier / Depot Name (Optional)"
                placeholderTextColor={colors.muted}
                value={supplierName}
                onChangeText={setSupplierName}
                style={[styles.miniInput, { flex: 1.2, borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
              />
              <TextInput
                placeholder="Invoice No."
                placeholderTextColor={colors.muted}
                value={invoiceNo}
                onChangeText={setInvoiceNo}
                style={[styles.miniInput, typography.mono, { flex: 1, borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
              />
            </View>

            {mode === 'PDF' ? (
              <>
                <Text style={[styles.fieldLabel, { color: colors.muted, marginTop: 4 }]}>
                  3. Distributor Bill PDF (SKU, HSN, Qty, Rate, Store Discount %)
                </Text>

                <View style={styles.lineInputs}>
                  <ScalePressable
                    onPress={handlePickPdf}
                    style={[styles.pickPdfBtn, { flex: 1, borderColor: colors.primary, backgroundColor: colors.primarySubtle }]}
                  >
                    <Upload size={15} color={colors.primary} />
                    <Text style={[styles.pickPdfText, { color: colors.primary }]} numberOfLines={1}>
                      {pdfAsset ? pdfAsset.name : 'Choose Invoice PDF'}
                    </Text>
                  </ScalePressable>

                  <ScalePressable
                    onPress={handleAnalyzePdf}
                    disabled={!pdfAsset || analyzingPdf}
                    style={[
                      styles.secondaryBtn,
                      { backgroundColor: colors.primary, opacity: !pdfAsset || analyzingPdf ? 0.5 : 1, paddingHorizontal: 14 }
                    ]}
                  >
                    {analyzingPdf ? (
                      <ActivityIndicator size="small" color="#FFFFFF" />
                    ) : (
                      <Text style={styles.secondaryBtnText}>Analyze PDF</Text>
                    )}
                  </ScalePressable>
                </View>

                <View style={styles.lineInputs}>
                  <View style={{ flex: 1 }}>
                    <Text style={[styles.miniLabel, { color: colors.muted }]}>
                      Store Purchase Discount % (Bill Structure)
                    </Text>
                    <TextInput
                      placeholder="e.g. 28.00"
                      placeholderTextColor={colors.muted}
                      keyboardType="decimal-pad"
                      value={storeDiscountOverride}
                      onChangeText={setStoreDiscountOverride}
                      style={[styles.miniInput, typography.mono, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
                    />
                  </View>
                </View>

                {previewResult ? (
                  <>
                    <View style={[styles.summaryBox, { backgroundColor: colors.primarySubtle, borderColor: colors.primaryBorder }]}>
                      <Text style={[styles.summaryText, { color: colors.primary }]}>
                        Parsed {previewResult.totalParsedLines ?? previewLines.length} lines • Matched {recalculatedPreview.matchedCount} • Unmatched {recalculatedPreview.unmatchedCount}
                      </Text>
                      <Text style={[styles.lineSub, typography.mono, { color: colors.text, marginTop: 4 }]}>
                        Stock In: +{recalculatedPreview.totalUnits} units • Store Disc: {recalculatedPreview.effectiveDiscountPct}% • Net Cost: {formatMoney(recalculatedPreview.netTotal)}
                      </Text>
                    </View>

                    {(previewResult.warnings || []).map((w, idx) => (
                      <Text key={`warn-${idx}`} style={[styles.helperText, { color: colors.warning || '#B45309' }]}>
                        {w}
                      </Text>
                    ))}

                    {recalculatedPreview.items.map((item, idx) => (
                      <View key={`inv-line-${idx}`} style={[styles.lineCard, { borderColor: colors.border, backgroundColor: colors.surface }]}>
                        <View style={styles.lineTop}>
                          <View style={{ flex: 1 }}>
                            <View style={styles.badgeRow}>
                              <CheckCircle2
                                size={13}
                                color={item.productId ? '#059669' : '#D97706'}
                              />
                              <Text style={[styles.badgeText, { color: item.productId ? '#059669' : '#D97706' }]}>
                                {item.productId
                                  ? `Matched (${item.matchMethod || 'SKU'}): ${item.matchedSku || item.sku}`
                                  : 'New / Unmatched SKU'}
                              </Text>
                            </View>
                            <Text style={[styles.lineTitle, { color: colors.text }]} numberOfLines={2}>
                              {item.matchedProductName || item.productName}
                            </Text>
                            <Text style={[styles.lineSub, typography.mono, { color: colors.muted }]}>
                              SKU: {item.sku || '--'} • HSN: {item.hsnCode || '--'}
                              {item.productId ? ` • Cur Stock: ${item.currentStock ?? 0}` : ''}
                            </Text>
                          </View>
                          <TouchableOpacity onPress={() => handleRemovePreviewLine(idx)}>
                            <Trash2 size={15} color={colors.danger} />
                          </TouchableOpacity>
                        </View>

                        <View style={styles.lineInputs}>
                          <View style={{ flex: 1 }}>
                            <Text style={[styles.miniLabel, { color: colors.muted }]}>Qty</Text>
                            <TextInput
                              value={String(previewLines[idx]?.quantity ?? item.quantity)}
                              onChangeText={(v) => updatePreviewLine(idx, 'quantity', v)}
                              keyboardType="numeric"
                              style={[styles.miniInput, typography.mono, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
                            />
                          </View>
                          <View style={{ flex: 1 }}>
                            <Text style={[styles.miniLabel, { color: colors.muted }]}>Store Disc %</Text>
                            <TextInput
                              value={String(previewLines[idx]?.storeDiscountPercentage ?? item.storeDiscountPercentage ?? '')}
                              onChangeText={(v) => updatePreviewLine(idx, 'storeDiscountPercentage', v)}
                              keyboardType="decimal-pad"
                              style={[styles.miniInput, typography.mono, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
                            />
                          </View>
                          <View style={{ flex: 1.2 }}>
                            <Text style={[styles.miniLabel, { color: colors.muted }]}>Net Unit Cost</Text>
                            <TextInput
                              value={String(previewLines[idx]?._customNetUnitCost ?? item.netUnitCost ?? 0)}
                              onChangeText={(v) => updatePreviewLine(idx, 'netUnitCost', v)}
                              keyboardType="decimal-pad"
                              style={[styles.miniInput, typography.mono, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
                            />
                          </View>
                        </View>

                        {!item.productId && (
                          <TouchableOpacity
                            onPress={() => toggleCreateIfMissing(idx)}
                            style={[
                              styles.toggleChip,
                              {
                                backgroundColor: item.createIfMissing ? colors.primarySubtle : colors.background,
                                borderColor: item.createIfMissing ? colors.primary : colors.border
                              }
                            ]}
                          >
                            <Text style={[styles.toggleChipText, { color: item.createIfMissing ? colors.primary : colors.muted }]}>
                              {item.createIfMissing
                                ? 'Will create as New Dealt SKU & stock in'
                                : 'Skipped on confirm (tap to add as New Dealt SKU)'}
                            </Text>
                          </TouchableOpacity>
                        )}
                      </View>
                    ))}
                  </>
                ) : null}
              </>
            ) : (
              <>
                <Text style={[styles.fieldLabel, { color: colors.muted, marginTop: 4 }]}>
                  3. Store Purchase Discount % & Product Picker
                </Text>
                <TextInput
                  placeholder="Optional Store Discount % (e.g. 25)"
                  placeholderTextColor={colors.muted}
                  keyboardType="decimal-pad"
                  value={storeDiscountOverride}
                  onChangeText={setStoreDiscountOverride}
                  style={[styles.miniInput, typography.mono, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
                />

                <View style={[styles.searchBox, { borderColor: colors.border, backgroundColor: colors.background }]}>
                  <Search size={14} color={colors.muted} />
                  <TextInput
                    placeholder="Search brand catalogue / SKUs to stock in..."
                    placeholderTextColor={colors.muted}
                    value={query}
                    onChangeText={setQuery}
                    style={[styles.searchInput, { color: colors.text }]}
                  />
                </View>

                <ScrollView horizontal showsHorizontalScrollIndicator={false} style={styles.pillRow}>
                  {products.slice(0, 20).map((p) => (
                    <TouchableOpacity
                      key={p.id}
                      onPress={() => handleAddManualProduct(p)}
                      style={[styles.pickCard, { borderColor: colors.border, backgroundColor: colors.surface }]}
                    >
                      <Plus size={14} color={colors.primary} />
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

                {manualLines.map((line) => (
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
                      <TouchableOpacity onPress={() => setManualLines((c) => c.filter((l) => l.productId !== line.productId))}>
                        <Trash2 size={15} color={colors.danger} />
                      </TouchableOpacity>
                    </View>
                    <View style={styles.lineInputs}>
                      <View style={{ flex: 1 }}>
                        <Text style={[styles.miniLabel, { color: colors.muted }]}>Qty Received</Text>
                        <TextInput
                          value={String(line.receivedQuantity)}
                          onChangeText={(v) => setManualLines((c) => c.map((l) => (l.productId === line.productId ? { ...l, receivedQuantity: v } : l)))}
                          keyboardType="numeric"
                          style={[styles.miniInput, typography.mono, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
                        />
                      </View>
                      <View style={{ flex: 1 }}>
                        <Text style={[styles.miniLabel, { color: colors.muted }]}>Net Unit Cost (INR)</Text>
                        <TextInput
                          value={String(line.unitCost)}
                          onChangeText={(v) => setManualLines((c) => c.map((l) => (l.productId === line.productId ? { ...l, unitCost: v } : l)))}
                          keyboardType="decimal-pad"
                          style={[styles.miniInput, typography.mono, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
                        />
                      </View>
                    </View>
                  </View>
                ))}

                {manualDeltaSummary.lineCount > 0 ? (
                  <View style={[styles.summaryBox, { backgroundColor: colors.primarySubtle, borderColor: colors.primaryBorder }]}>
                    <Text style={[styles.summaryText, { color: colors.primary }]}>
                      Total Stock In: +{manualDeltaSummary.totalUnitsReceived} units • Value: {formatMoney(manualDeltaSummary.totalInvoiceAmount)}
                    </Text>
                  </View>
                ) : null}
              </>
            )}
          </>
        )}
      </ScrollView>

      {mode !== 'HISTORY' && (
        <View style={[styles.footer, { borderTopColor: colors.border, backgroundColor: colors.surface }]}>
          <ScalePressable
            onPress={mode === 'PDF' ? handleConfirmPdfInvoice : handleConfirmManual}
            disabled={saving || (mode === 'PDF' && !previewResult)}
            style={[
              styles.submitBtn,
              {
                backgroundColor: colors.primary,
                opacity: saving || (mode === 'PDF' && !previewResult) ? 0.55 : 1
              }
            ]}
          >
            {saving ? (
              <ActivityIndicator size="small" color="#FFFFFF" />
            ) : (
              <>
                <PackageCheck size={17} color="#FFFFFF" />
                <Text style={styles.submitText}>
                  {mode === 'PDF'
                    ? `Confirm & Update Stock (${recalculatedPreview.totalUnits} Units)`
                    : `Confirm Stock-In (${manualDeltaSummary.totalUnitsReceived} Units)`}
                </Text>
              </>
            )}
          </ScalePressable>
        </View>
      )}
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
    gap: 10,
    flex: 1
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
  modeBar: {
    flexDirection: 'row',
    borderBottomWidth: 1
  },
  modeBtn: {
    flex: 1,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 6,
    paddingVertical: 10
  },
  modeText: {
    fontSize: 12,
    fontWeight: '800'
  },
  body: {
    padding: 16,
    gap: 10
  },
  infoBanner: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    gap: 8,
    borderWidth: 1,
    borderRadius: 8,
    padding: 10
  },
  infoText: {
    flex: 1,
    fontSize: 11,
    lineHeight: 16,
    fontWeight: '600'
  },
  sectionHeaderRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    marginTop: 2
  },
  inlineAddBtn: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 4
  },
  inlineAddText: {
    fontSize: 11,
    fontWeight: '800'
  },
  helperText: {
    fontSize: 11,
    lineHeight: 15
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
  pickPdfBtn: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
    borderWidth: 1,
    borderStyle: 'dashed',
    borderRadius: 8,
    paddingHorizontal: 10,
    paddingVertical: 10
  },
  pickPdfText: {
    flex: 1,
    fontSize: 12,
    fontWeight: '700'
  },
  secondaryBtn: {
    borderRadius: 8,
    paddingVertical: 10,
    paddingHorizontal: 12,
    alignItems: 'center',
    justifyContent: 'center'
  },
  secondaryBtnText: {
    color: '#FFFFFF',
    fontSize: 12,
    fontWeight: '800'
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
  badgeRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 5,
    marginBottom: 2
  },
  badgeText: {
    fontSize: 10,
    fontWeight: '800'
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
    gap: 8,
    alignItems: 'flex-end'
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
  toggleChip: {
    borderWidth: 1,
    borderRadius: 6,
    paddingHorizontal: 8,
    paddingVertical: 6
  },
  toggleChipText: {
    fontSize: 11,
    fontWeight: '700'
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
