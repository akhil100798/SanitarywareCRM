import React, { useEffect, useState } from 'react';
import {
  ActivityIndicator,
  Alert,
  Image,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  TouchableOpacity,
  View
} from 'react-native';
import { CheckCircle2, FileText, FolderOpen, Image as ImageIcon, PackagePlus, UploadCloud, X } from 'lucide-react-native';
import { getErrorMessage } from '../api/client';
import { brandService, categoryService, productService } from '../api/services';
import { useTheme } from '../context/ThemeContext';
import { typography } from '../theme/tokens';
import { isCatalogPdfImportDisabled } from '../utils/catalogImport';
import { AnimatedBottomSheet, ScalePressable } from './AnimatedPrimitives';
import FormErrorBanner from './FormErrorBanner';

let ImagePicker = {
  requestMediaLibraryPermissionsAsync: async () => ({ status: 'granted' }),
  launchImageLibraryAsync: async () => ({ canceled: true })
};
try {
  const picker = require('expo-image-picker');
  if (picker) ImagePicker = picker;
} catch {
  // fallback when native module is absent
}

let DocumentPicker = null;
try {
  DocumentPicker = require('expo-document-picker');
} catch {
  // fallback when native module is absent
}

const formatFileSize = (bytes) => {
  const size = Number(bytes || 0);
  if (!size) return 'Size unknown';
  if (size >= 1024 * 1024) return `${(size / (1024 * 1024)).toFixed(1)} MB`;
  return `${Math.max(1, Math.round(size / 1024))} KB`;
};

const AddCatalogModal = ({ visible, onClose, onSuccess }) => {
  const { colors } = useTheme();
  const [activeTab, setActiveTab] = useState('PRODUCT'); // 'PRODUCT' | 'PDF'
  const [brands, setBrands] = useState([]);
  const [categories, setCategories] = useState([]);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  // Tab 1: Upload Brand PDF Catalogue (Real device PDF + async preview -> import)
  const [pdfBrandId, setPdfBrandId] = useState(null);
  const [pdfAsset, setPdfAsset] = useState(null);
  const [pdfPreview, setPdfPreview] = useState(null);
  const [pdfProgress, setPdfProgress] = useState('');

  // Tab 2: Single Product form
  const [imageAsset, setImageAsset] = useState(null);
  const [form, setForm] = useState({
    name: '',
    sku: '',
    barcode: '',
    brandId: null,
    categoryId: null,
    size: '',
    hsnCode: '69101000',
    gstRate: '18',
    color: '',
    mrp: '',
    sellingPrice: '',
    stockQuantity: '10',
    reorderLevel: '5'
  });

  useEffect(() => {
    if (!visible) return;
    let active = true;
    setError('');
    Promise.all([brandService.getAll(), categoryService.getAll()])
      .then(([bList, cList]) => {
        if (!active) return;
        const safeBrands = Array.isArray(bList) ? bList : [];
        const safeCats = Array.isArray(cList) ? cList : [];
        setBrands(safeBrands);
        setCategories(safeCats);
        if (safeBrands.length) {
          setPdfBrandId((curr) => curr ?? safeBrands[0].id);
          setForm((curr) => ({ ...curr, brandId: curr.brandId ?? safeBrands[0].id }));
        }
        if (safeCats.length) {
          setForm((curr) => ({ ...curr, categoryId: curr.categoryId ?? safeCats[0].id }));
        }
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, [visible]);

  const handlePickImage = async () => {
    try {
      const { status } = await ImagePicker.requestMediaLibraryPermissionsAsync();
      if (status !== 'granted') {
        Alert.alert('Permission Needed', 'Gallery permission is required to pick a product image.');
        return;
      }
      const res = await ImagePicker.launchImageLibraryAsync({
        mediaTypes: ['images'],
        allowsEditing: true,
        quality: 0.85
      });
      if (!res.canceled && res.assets?.[0]) {
        setImageAsset(res.assets[0]);
      }
    } catch (err) {
      Alert.alert('Picker Error', getErrorMessage(err));
    }
  };

  const handlePickPdf = async () => {
    try {
      if (!DocumentPicker?.getDocumentAsync) {
        setError('Document picker module is unavailable in this runtime.');
        return;
      }
      setError('');
      const res = await DocumentPicker.getDocumentAsync({
        type: 'application/pdf',
        copyToCacheDirectory: true,
        multiple: false
      });
      if (!res.canceled && res.assets?.[0]) {
        setPdfAsset(res.assets[0]);
        setPdfPreview(null);
        setPdfProgress('');
      }
    } catch (err) {
      setError(getErrorMessage(err));
    }
  };

  const handlePreviewBrandPdf = async () => {
    if (!pdfBrandId) {
      setError('Select a target brand first.');
      return;
    }
    if (!pdfAsset) {
      setError('Choose a PDF file from Downloads or device storage first.');
      return;
    }
    try {
      setSaving(true);
      setError('');
      setPdfPreview(null);
      setPdfProgress('Uploading PDF for preview analysis...');

      const startJob = await productService.previewBulkCatalogAsync(pdfBrandId, pdfAsset);
      const finished = await productService.pollCatalogJob(startJob.jobId, (job) => {
        if (job?.stageMessage) {
          const pct = Number.isFinite(job.progressPercent) ? `${job.progressPercent}% • ` : '';
          setPdfProgress(`${pct}${job.stageMessage}`);
        }
      });
      if (finished.status === 'FAILED' || !finished.previewResult) {
        throw new Error(finished.errorMessage || 'PDF preview analysis failed.');
      }
      setPdfPreview(finished.previewResult);
      setPdfProgress('');
    } catch (err) {
      setPdfProgress('');
      setError(getErrorMessage(err));
    } finally {
      setSaving(false);
    }
  };

  const handleConfirmBrandPdfImport = async () => {
    if (!pdfBrandId || !pdfAsset || !pdfPreview?.sha256) {
      setError('Run PDF preview before confirming import.');
      return;
    }
    try {
      setSaving(true);
      setError('');
      setPdfProgress('Starting database & image import...');

      // Best-effort link original PDF to brand portfolio as well
      try {
        await brandService.attachCatalog(pdfBrandId, pdfAsset);
      } catch {
        // Do not block product extraction if brand attachment endpoint fails independently
      }

      const validSkus = Array.isArray(pdfPreview.items)
        ? pdfPreview.items
            .filter((item) => item.action !== 'CONFLICT' && Number(item.proposedMrp) > 0)
            .map((item) => item.sku)
        : [];
      const startJob = await productService.confirmBulkCatalogAsync(
        pdfBrandId,
        pdfAsset,
        pdfPreview.sha256,
        validSkus
      );
      const finished = await productService.pollCatalogJob(startJob.jobId, (job) => {
        if (job?.stageMessage) {
          const pct = Number.isFinite(job.progressPercent) ? `${job.progressPercent}% • ` : '';
          setPdfProgress(`${pct}${job.stageMessage}`);
        }
      }, { timeoutMs: 600000 });
      if (finished.status === 'FAILED' || !finished.importResult) {
        throw new Error(finished.errorMessage || 'Catalog import failed.');
      }
      const res = finished.importResult;
      Alert.alert(
        'Brand Catalogue Saved',
        `Created ${res.createdCount ?? 0} and updated ${res.updatedCount ?? 0} reference SKUs (${res.imagesLinkedCount ?? 0} images). Only items you stock via Add Dist. Invoice appear in the Products tab.`
      );
      setPdfAsset(null);
      setPdfPreview(null);
      setPdfProgress('');
      onSuccess?.();
      onClose();
    } catch (err) {
      setPdfProgress('');
      setError(getErrorMessage(err));
    } finally {
      setSaving(false);
    }
  };

  const handleCreateProduct = async () => {
    if (!form.name.trim() || !form.sku.trim()) {
      setError('Product name and SKU are required.');
      return;
    }
    if (!form.brandId || !form.categoryId) {
      setError('Select both Brand and Category.');
      return;
    }
    const mrp = Number(form.mrp);
    const sellingPrice = Number(form.sellingPrice);
    const stockQuantity = Number(form.stockQuantity);
    if (!Number.isFinite(mrp) || mrp <= 0 || !Number.isFinite(sellingPrice) || sellingPrice <= 0) {
      setError('Enter valid positive MRP and Selling Price.');
      return;
    }

    try {
      setSaving(true);
      setError('');
      const payload = {
        name: form.name.trim(),
        sku: form.sku.trim(),
        barcode: form.barcode.trim() || undefined,
        brandId: form.brandId,
        categoryId: form.categoryId,
        size: form.size.trim() || undefined,
        hsnCode: form.hsnCode.trim() || undefined,
        gstRate: Number.isFinite(Number(form.gstRate)) ? Number(form.gstRate) : 18,
        color: form.color.trim() || undefined,
        mrp,
        sellingPrice,
        stockQuantity: Number.isFinite(stockQuantity) ? Math.max(0, Math.round(stockQuantity)) : 0,
        reorderLevel: Number.isFinite(Number(form.reorderLevel)) ? Math.max(0, Number(form.reorderLevel)) : 5,
        isActive: true,
        isAvailable: true
      };

      const created = await productService.create(payload);
      if (imageAsset && created?.id) {
        try {
          await productService.addImage(created.id, imageAsset, true);
        } catch {
          // Product was created; keep flow resilient if optional image upload fails
        }
      }

      Alert.alert('Product Created', `${created.name} added to catalog.`);
      setForm({
        name: '',
        sku: '',
        barcode: '',
        brandId: brands[0]?.id || null,
        categoryId: categories[0]?.id || null,
        size: '',
        hsnCode: '69101000',
        gstRate: '18',
        color: '',
        mrp: '',
        sellingPrice: '',
        stockQuantity: '10',
        reorderLevel: '5'
      });
      setImageAsset(null);
      onSuccess?.(created);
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
        <View>
          <Text style={[styles.title, { color: colors.text }]}>Add Catalogue</Text>
          <Text style={[styles.subtitle, { color: colors.muted }]}>
            Attach vendor PDF or add single SKU
          </Text>
        </View>
        <TouchableOpacity onPress={onClose} style={styles.closeBtn} disabled={saving}>
          <X size={20} color={colors.muted} />
        </TouchableOpacity>
      </View>

      <View style={[styles.tabsRow, { borderBottomColor: colors.border }]}>
        <TouchableOpacity
          onPress={() => {
            setError('');
            setActiveTab('PRODUCT');
          }}
          style={[styles.tabBtn, activeTab === 'PRODUCT' && { borderBottomColor: colors.primary }]}
        >
          <PackagePlus size={14} color={activeTab === 'PRODUCT' ? colors.primary : colors.muted} />
          <Text style={[styles.tabText, { color: activeTab === 'PRODUCT' ? colors.primary : colors.muted }]}>
            Add Single Product
          </Text>
        </TouchableOpacity>

        <TouchableOpacity
          onPress={() => {
            setError('');
            setActiveTab('PDF');
          }}
          style={[styles.tabBtn, activeTab === 'PDF' && { borderBottomColor: colors.primary }]}
        >
          <FileText size={14} color={activeTab === 'PDF' ? colors.primary : colors.muted} />
          <Text style={[styles.tabText, { color: activeTab === 'PDF' ? colors.primary : colors.muted }]}>
            Upload Brand PDF
          </Text>
        </TouchableOpacity>
      </View>

      <ScrollView contentContainerStyle={styles.body} showsVerticalScrollIndicator={false}>
        <FormErrorBanner message={error} />

        {activeTab === 'PDF' ? (
          <View style={styles.sectionGap}>
            <Text style={[styles.fieldLabel, { color: colors.muted }]}>Target Brand</Text>
            <ScrollView horizontal showsHorizontalScrollIndicator={false} style={styles.pillRow}>
              {brands.map((b) => {
                const selected = pdfBrandId === b.id;
                return (
                  <TouchableOpacity
                    key={b.id}
                    onPress={() => setPdfBrandId(b.id)}
                    style={[
                      styles.choicePill,
                      {
                        backgroundColor: selected ? colors.primarySubtle : colors.background,
                        borderColor: selected ? colors.primary : colors.border
                      }
                    ]}
                  >
                    <Text style={[styles.choiceText, { color: selected ? colors.primary : colors.text }]}>
                      {b.name}
                    </Text>
                  </TouchableOpacity>
                );
              })}
            </ScrollView>

            <Text style={[styles.fieldLabel, { color: colors.muted }]}>Catalog PDF File (Device / Downloads)</Text>
            <TouchableOpacity
              onPress={handlePickPdf}
              disabled={saving}
              style={[
                styles.presetCard,
                {
                  backgroundColor: pdfAsset ? colors.primarySubtle : colors.background,
                  borderColor: pdfAsset ? colors.primary : colors.border
                }
              ]}
            >
              <FolderOpen size={20} color={pdfAsset ? colors.primary : colors.muted} />
              <View style={{ flex: 1 }}>
                <Text style={[styles.presetTitle, { color: colors.text }]} numberOfLines={1}>
                  {pdfAsset ? pdfAsset.name : 'Choose PDF Catalogue'}
                </Text>
                <Text style={[styles.presetSub, typography.mono, { color: colors.muted }]} numberOfLines={1}>
                  {pdfAsset
                    ? `${formatFileSize(pdfAsset.size)} • Ready to scan`
                    : 'Browse /sdcard/Download or device storage (.pdf)'}
                </Text>
              </View>
              {pdfAsset ? <CheckCircle2 size={18} color={colors.primary} /> : null}
            </TouchableOpacity>

            {pdfProgress ? (
              <View style={[styles.progressCard, { backgroundColor: colors.primarySubtle, borderColor: colors.primaryBorder }]}>
                <ActivityIndicator size="small" color={colors.primary} />
                <Text style={[styles.progressText, { color: colors.primary }]} numberOfLines={2}>
                  {pdfProgress}
                </Text>
              </View>
            ) : null}

            {pdfPreview ? (
              <View style={[styles.previewCard, { backgroundColor: colors.background, borderColor: colors.border }]}>
                <Text style={[styles.presetTitle, { color: colors.text }]}>
                  Preview Ready ({pdfPreview.pageCount} pages)
                </Text>
                <Text style={[styles.presetSub, typography.mono, { color: colors.muted }]}>
                  Creates: {pdfPreview.createCount} • Updates: {pdfPreview.updateCount} • Skipped/Rejected: {pdfPreview.rejectedCount}
                </Text>
                {(pdfPreview.items || []).slice(0, 4).map((item) => (
                  <View key={item.sku} style={[styles.previewRow, { borderTopColor: colors.borderLight }]}>
                    <Text style={[styles.previewSku, typography.mono, { color: colors.primary }]} numberOfLines={1}>
                      {item.sku}
                    </Text>
                    <Text style={[styles.previewName, { color: colors.text }]} numberOfLines={1}>
                      {item.name}
                    </Text>
                    <Text style={[styles.previewMrp, typography.mono, { color: colors.text }]}>
                      INR {item.proposedMrp}
                    </Text>
                  </View>
                ))}
              </View>
            ) : null}
          </View>
        ) : (
          <View style={styles.sectionGap}>
            <TouchableOpacity
              onPress={handlePickImage}
              style={[styles.imagePickBtn, { borderColor: colors.border, backgroundColor: colors.background }]}
            >
              {imageAsset?.uri ? (
                <Image source={{ uri: imageAsset.uri }} style={styles.pickedThumb} />
              ) : (
                <ImageIcon size={22} color={colors.primary} />
              )}
              <View style={{ flex: 1 }}>
                <Text style={[styles.presetTitle, { color: colors.text }]}>
                  {imageAsset ? 'Fixture Photo Attached' : 'Attach Product Image'}
                </Text>
                <Text style={[styles.presetSub, { color: colors.muted }]}>
                  Tap to choose from showroom gallery
                </Text>
              </View>
            </TouchableOpacity>

            <Text style={[styles.fieldLabel, { color: colors.muted }]}>Brand *</Text>
            <ScrollView horizontal showsHorizontalScrollIndicator={false} style={styles.pillRow}>
              {brands.map((b) => {
                const selected = form.brandId === b.id;
                return (
                  <TouchableOpacity
                    key={b.id}
                    onPress={() => setForm((curr) => ({ ...curr, brandId: b.id }))}
                    style={[
                      styles.choicePill,
                      {
                        backgroundColor: selected ? colors.primarySubtle : colors.background,
                        borderColor: selected ? colors.primary : colors.border
                      }
                    ]}
                  >
                    <Text style={[styles.choiceText, { color: selected ? colors.primary : colors.text }]}>
                      {b.name}
                    </Text>
                  </TouchableOpacity>
                );
              })}
            </ScrollView>

            <Text style={[styles.fieldLabel, { color: colors.muted }]}>Category *</Text>
            <ScrollView horizontal showsHorizontalScrollIndicator={false} style={styles.pillRow}>
              {categories.map((c) => {
                const selected = form.categoryId === c.id;
                return (
                  <TouchableOpacity
                    key={c.id}
                    onPress={() => setForm((curr) => ({ ...curr, categoryId: c.id }))}
                    style={[
                      styles.choicePill,
                      {
                        backgroundColor: selected ? colors.primarySubtle : colors.background,
                        borderColor: selected ? colors.primary : colors.border
                      }
                    ]}
                  >
                    <Text style={[styles.choiceText, { color: selected ? colors.primary : colors.text }]}>
                      {c.name}
                    </Text>
                  </TouchableOpacity>
                );
              })}
            </ScrollView>

            <TextInput
              placeholder="Product Name *"
              placeholderTextColor={colors.muted}
              value={form.name}
              onChangeText={(name) => setForm((c) => ({ ...c, name }))}
              style={[styles.input, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
            />

            <View style={styles.row2}>
              <TextInput
                placeholder="SKU *"
                placeholderTextColor={colors.muted}
                value={form.sku}
                onChangeText={(sku) => setForm((c) => ({ ...c, sku }))}
                autoCapitalize="characters"
                style={[styles.input, typography.mono, styles.half, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
              />
              <TextInput
                placeholder="Barcode"
                placeholderTextColor={colors.muted}
                value={form.barcode}
                onChangeText={(barcode) => setForm((c) => ({ ...c, barcode }))}
                style={[styles.input, typography.mono, styles.half, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
              />
            </View>

            <View style={styles.row2}>
              <TextInput
                placeholder="Size / Dimensions (e.g. 600x450mm)"
                placeholderTextColor={colors.muted}
                value={form.size}
                onChangeText={(size) => setForm((c) => ({ ...c, size }))}
                style={[styles.input, styles.half, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
              />
              <TextInput
                placeholder="Finish / Color (e.g. Gloss White)"
                placeholderTextColor={colors.muted}
                value={form.color}
                onChangeText={(color) => setForm((c) => ({ ...c, color }))}
                style={[styles.input, styles.half, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
              />
            </View>

            <View style={styles.row2}>
              <TextInput
                placeholder="HSN Code (e.g. 69101000)"
                placeholderTextColor={colors.muted}
                keyboardType="numeric"
                value={form.hsnCode}
                onChangeText={(hsnCode) => setForm((c) => ({ ...c, hsnCode }))}
                style={[styles.input, typography.mono, styles.half, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
              />
              <TextInput
                placeholder="GST % (e.g. 18)"
                placeholderTextColor={colors.muted}
                keyboardType="numeric"
                value={form.gstRate}
                onChangeText={(gstRate) => setForm((c) => ({ ...c, gstRate }))}
                style={[styles.input, typography.mono, styles.half, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
              />
            </View>

            <View style={styles.row2}>
              <TextInput
                placeholder="MRP (INR) *"
                placeholderTextColor={colors.muted}
                keyboardType="numeric"
                value={form.mrp}
                onChangeText={(mrp) => setForm((c) => ({ ...c, mrp }))}
                style={[styles.input, typography.mono, styles.half, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
              />
              <TextInput
                placeholder="Selling Price (INR) *"
                placeholderTextColor={colors.muted}
                keyboardType="numeric"
                value={form.sellingPrice}
                onChangeText={(sellingPrice) => setForm((c) => ({ ...c, sellingPrice }))}
                style={[styles.input, typography.mono, styles.half, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
              />
            </View>

            <View style={styles.row2}>
              <TextInput
                placeholder="Initial Stock Qty"
                placeholderTextColor={colors.muted}
                keyboardType="numeric"
                value={form.stockQuantity}
                onChangeText={(stockQuantity) => setForm((c) => ({ ...c, stockQuantity }))}
                style={[styles.input, typography.mono, styles.half, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
              />
              <TextInput
                placeholder="Reorder Level"
                placeholderTextColor={colors.muted}
                keyboardType="numeric"
                value={form.reorderLevel}
                onChangeText={(reorderLevel) => setForm((c) => ({ ...c, reorderLevel }))}
                style={[styles.input, typography.mono, styles.half, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
              />
            </View>
          </View>
        )}
      </ScrollView>

      <View style={[styles.footer, { borderTopColor: colors.border, backgroundColor: colors.surface }]}>
        {(() => {
          const pdfImportDisabled = activeTab === 'PDF' && isCatalogPdfImportDisabled(pdfPreview);
          const submitDisabled = saving || pdfImportDisabled;
          return (
            <ScalePressable
              onPress={
                activeTab === 'PDF'
                  ? (pdfPreview ? handleConfirmBrandPdfImport : handlePreviewBrandPdf)
                  : handleCreateProduct
              }
              disabled={submitDisabled}
              style={[styles.submitBtn, { backgroundColor: colors.primary, opacity: submitDisabled ? 0.6 : 1 }]}
            >
              {saving ? (
                <ActivityIndicator size="small" color="#FFFFFF" />
              ) : (
                <>
                  {activeTab === 'PDF' ? <UploadCloud size={17} color="#FFFFFF" /> : <PackagePlus size={17} color="#FFFFFF" />}
                  <Text style={styles.submitText}>
                    {activeTab === 'PDF'
                      ? (pdfPreview
                          ? `Import ${(pdfPreview.createCount || 0) + (pdfPreview.updateCount || 0)} Products`
                          : 'Scan & Preview PDF')
                      : 'Save Product to Catalog'}
                  </Text>
                </>
              )}
            </ScalePressable>
          );
        })()}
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
  title: {
    fontSize: 16,
    fontWeight: '900'
  },
  subtitle: {
    fontSize: 11,
    marginTop: 2
  },
  closeBtn: {
    padding: 6
  },
  tabsRow: {
    flexDirection: 'row',
    borderBottomWidth: 1
  },
  tabBtn: {
    flex: 1,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 6,
    paddingVertical: 11,
    borderBottomWidth: 2,
    borderBottomColor: 'transparent'
  },
  tabText: {
    fontSize: 12,
    fontWeight: '800'
  },
  body: {
    padding: 16
  },
  sectionGap: {
    gap: 10
  },
  fieldLabel: {
    fontSize: 11,
    fontWeight: '800',
    textTransform: 'uppercase',
    letterSpacing: 0.4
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
  presetCard: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
    borderWidth: 1,
    borderRadius: 10,
    padding: 12
  },
  presetTitle: {
    fontSize: 13,
    fontWeight: '800'
  },
  presetSub: {
    fontSize: 11,
    marginTop: 2
  },
  imagePickBtn: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
    borderWidth: 1,
    borderRadius: 10,
    padding: 12
  },
  pickedThumb: {
    width: 40,
    height: 40,
    borderRadius: 8
  },
  input: {
    borderWidth: 1,
    borderRadius: 8,
    paddingHorizontal: 10,
    paddingVertical: 9,
    fontSize: 13
  },
  row2: {
    flexDirection: 'row',
    gap: 8
  },
  half: {
    flex: 1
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
  },
  progressCard: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
    borderWidth: 1,
    borderRadius: 10,
    padding: 10
  },
  progressText: {
    flex: 1,
    fontSize: 12,
    fontWeight: '700'
  },
  previewCard: {
    borderWidth: 1,
    borderRadius: 10,
    padding: 12,
    gap: 6
  },
  previewRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
    borderTopWidth: 1,
    paddingTop: 6
  },
  previewSku: {
    fontSize: 11,
    fontWeight: '800',
    width: 74
  },
  previewName: {
    flex: 1,
    fontSize: 12,
    fontWeight: '600'
  },
  previewMrp: {
    fontSize: 11,
    fontWeight: '800'
  }
});

export default AddCatalogModal;
