import React, { useCallback, useEffect, useState } from 'react';
import {
  ActivityIndicator,
  Alert,
  Image,
  ScrollView,
  Share,
  StyleSheet,
  Text,
  TouchableOpacity,
  View
} from 'react-native';
import {
  Camera,
  FileSpreadsheet,
  Package,
  Layers,
  Plus,
  Share2,
  Tag,
  Zap
} from 'lucide-react-native';
import { getErrorMessage } from '../api/client';
import { productService, resolveMediaUrl } from '../api/services';
import AppHeader from '../components/AppHeader';
import Screen from '../components/Screen';
import StatusPill from '../components/StatusPill';
import { ErrorView, LoadingView } from '../components/StateViews';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';
import { colors, spacing } from '../theme/colors';
import { formatMoney } from '../utils/formatters';
import { quickSaleCart } from '../utils/quickSale';
import { canAccessStockReceive } from '../utils/opsValidation';
import { canAddToQuotation, canManageBrandCatalog } from '../utils/roleAccess';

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

const ProductDetailScreen = ({ route, navigation }) => {
  const { user } = useAuth();
  const { colors: themeColors } = useTheme();
  const showAddToQuotation = canAddToQuotation(user?.role);
  const canAdjustStock = canAccessStockReceive(user?.role);
  const canManageImage = canManageBrandCatalog(user?.role);
  const { id } = route.params || {};
  const [product, setProduct] = useState(null);
  const [variants, setVariants] = useState([]);
  const [loading, setLoading] = useState(true);
  const [loadingVariants, setLoadingVariants] = useState(false);
  const [adjustingStock, setAdjustingStock] = useState(false);
  const [uploadingImage, setUploadingImage] = useState(false);
  const [error, setError] = useState('');
  const [imageFailed, setImageFailed] = useState(false);

  const loadProduct = useCallback(async (productId) => {
    try {
      setLoading(true);
      setError('');
      setImageFailed(false);
      const data = await productService.getById(productId);
      setProduct(data);

      // Fetch sibling variants
      if (data.brandId && data.name) {
        setLoadingVariants(true);
        try {
          const siblings = await productService.getVariantsByModel(data.brandId, data.name);
          setVariants(siblings);
        } catch {
          setVariants([data]);
        } finally {
          setLoadingVariants(false);
        }
      }
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    if (id) {
      loadProduct(id);
    }
  }, [id, loadProduct]);

  const handleSelectVariant = (variant) => {
    if (variant.id === product?.id) return;
    setProduct(variant);
    setImageFailed(false);
  };

  const handleShare = async () => {
    if (!product) return;
    try {
      const shareText = `*${product.name}*\n`
        + `Brand: ${product.brandName || '--'}\n`
        + `SKU: ${product.sku}\n`
        + (product.size && product.size !== '--' ? `Size: ${product.size}\n` : '')
        + (product.color ? `Color/Finish: ${product.color}\n` : '')
        + `MRP: ${formatMoney(product.mrp)}\n`
        + `Selling Price: ${formatMoney(product.sellingPrice)}\n`
        + `Stock: ${product.stockQuantity ?? 0} ${product.unit || 'Piece'}\n`
        + (product.hsnCode ? `HSN: ${product.hsnCode}\n` : '')
        + (product.description && product.description !== '--' ? `\nDetails: ${product.description}` : '');

      await Share.share({
        title: product.name,
        message: shareText
      });
    } catch (err) {
      Alert.alert('Share Failed', err.message);
    }
  };

  const handleAddToQuotation = () => {
    if (!product) return;
    navigation.navigate('QuotationForm', { selectedProduct: product }, { merge: true, pop: true });
  };

  const handleAddToQuickSale = () => {
    if (!product) return;
    quickSaleCart.addProduct(product, 1);
    navigation.navigate('Main', { screen: 'QuickSale' });
  };

  const handleQuickStockAdjust = async (delta) => {
    if (!product || adjustingStock) return;
    try {
      setAdjustingStock(true);
      await productService.updateStock(product.id, delta, 'MANUAL_ADJUSTMENT');
      setProduct((curr) =>
        curr ? { ...curr, stockQuantity: Math.max(0, Number(curr.stockQuantity || 0) + delta) } : curr
      );
      Alert.alert('Stock Updated', `Adjusted stock by +${delta} ${product.unit || 'Piece'}.`);
    } catch (err) {
      Alert.alert('Stock Adjust Error', getErrorMessage(err));
    } finally {
      setAdjustingStock(false);
    }
  };

  const handlePickAndUploadImage = async () => {
    if (!product?.id || uploadingImage) return;
    try {
      const perm = await ImagePicker.requestMediaLibraryPermissionsAsync?.();
      if (perm?.status && perm.status !== 'granted') {
        Alert.alert('Permission Needed', 'Allow media library access to upload a product photo.');
        return;
      }
      const picked = await ImagePicker.launchImageLibraryAsync({
        mediaTypes: ['images'],
        quality: 0.85
      });
      if (picked?.canceled || !picked?.assets?.length) return;

      setUploadingImage(true);
      await productService.addImage(product.id, picked.assets[0], true);
      await loadProduct(product.id);
      Alert.alert('Photo Updated', 'Primary fixture photo saved to catalog.');
    } catch (err) {
      Alert.alert('Image Upload Failed', getErrorMessage(err));
    } finally {
      setUploadingImage(false);
    }
  };

  if (loading) return <LoadingView label="Loading product specifications..." />;
  if (error || !product) return <ErrorView message={error || 'Product not found'} onRetry={() => loadProduct(id)} />;

  const rawPrimaryImage = product.images?.find((img) => img.isPrimary)?.imageUrl
    || product.images?.[0]?.imageUrl
    || product.imageUrls?.[0]
    || product.imageUrl;
  const primaryImage = resolveMediaUrl(rawPrimaryImage);

  const inStock = Number(product.stockQuantity || 0) > 0;
  const isLowStock = inStock && Number(product.stockQuantity || 0) <= Number(product.reorderLevel || 10);

  return (
    <Screen padded={false}>
      <AppHeader
        title={product.brandName || 'Product Details'}
        subtitle={product.name}
        onBack={() => navigation.goBack()}
        rightIcon={Share2}
        onRightPress={handleShare}
      />

      <ScrollView contentContainerStyle={styles.scrollContent} showsVerticalScrollIndicator={false}>
        {/* Product Image Area */}
        <View style={[styles.imageBox, { backgroundColor: themeColors.surface, borderColor: themeColors.border }]}>
          {primaryImage && !imageFailed ? (
            <Image
              source={{ uri: primaryImage }}
              style={styles.productImg}
              resizeMode="contain"
              onError={() => setImageFailed(true)}
            />
          ) : (
            <View style={styles.noImagePlaceholder}>
              <Package color={themeColors.primary} size={48} strokeWidth={1.8} />
              <Text style={[styles.noImageText, { color: themeColors.muted }]}>Product Fixture Photo</Text>
            </View>
          )}

          {/* Availability & Featured Badges */}
          <View style={styles.floatingBadges}>
            {product.isFeatured ? (
              <StatusPill label="Featured" type="warning" size="sm" />
            ) : null}
            <StatusPill
              label={product.isAvailable !== false ? 'Catalog Active' : 'Unavailable'}
              type={product.isAvailable !== false ? 'success' : 'neutral'}
              size="sm"
            />
          </View>

          {canManageImage && (
            <TouchableOpacity
              onPress={handlePickAndUploadImage}
              disabled={uploadingImage}
              accessibilityRole="button"
              accessibilityLabel={primaryImage ? 'Change Product Image' : 'Add Product Image'}
              style={{
                position: 'absolute',
                bottom: 10,
                right: 10,
                flexDirection: 'row',
                alignItems: 'center',
                gap: 6,
                paddingHorizontal: 10,
                paddingVertical: 7,
                borderRadius: 8,
                backgroundColor: themeColors.surface,
                borderWidth: 1,
                borderColor: themeColors.border
              }}
              activeOpacity={0.85}
            >
              {uploadingImage ? (
                <ActivityIndicator size="small" color={themeColors.primary} />
              ) : (
                <Camera size={14} color={themeColors.primary} />
              )}
              <Text style={{ color: themeColors.text, fontSize: 11, fontWeight: '800' }}>
                {primaryImage ? 'Change Image' : 'Add Image'}
              </Text>
            </TouchableOpacity>
          )}
        </View>

        {/* Pricing & Stock Card */}
        <View style={[styles.sectionCard, { backgroundColor: themeColors.surface, borderColor: themeColors.border }]}>
          <Text style={[styles.productName, { color: themeColors.text }]}>{product.name}</Text>
          <Text style={[styles.brandSubtitle, { color: themeColors.muted }]}>
            {product.brandName || 'Sanitaryware'} {product.categoryName ? `• ${product.categoryName}` : ''}
          </Text>

          <View style={[styles.priceRow, { borderTopColor: themeColors.borderLight }]}>
            <View>
              <Text style={[styles.sellingPriceLabel, { color: themeColors.muted }]}>Showroom Price</Text>
              <Text style={[styles.sellingPrice, { color: themeColors.primary }]}>{formatMoney(product.sellingPrice)}</Text>
            </View>
            {product.mrp ? (
              <View style={styles.mrpBox}>
                <Text style={[styles.mrpLabel, { color: themeColors.muted }]}>MRP</Text>
                <Text style={[styles.mrpValue, { color: themeColors.muted }]}>{formatMoney(product.mrp)}</Text>
              </View>
            ) : null}
          </View>

          <View style={[styles.stockStatusRow, { backgroundColor: themeColors.background, borderColor: themeColors.border }]}>
            <View style={styles.stockLeft}>
              <Text style={[styles.stockLabel, { color: themeColors.muted }]}>Available Stock:</Text>
              <Text style={[styles.stockQty, { color: themeColors.text }]}>
                {product.stockQuantity ?? 0} {product.unit || 'Piece'}
              </Text>
            </View>
            <StatusPill
              label={
                !inStock
                  ? 'Out of Stock'
                  : isLowStock
                    ? 'Low Stock Alert'
                    : 'In Stock'
              }
              type={
                !inStock
                  ? 'danger'
                  : isLowStock
                    ? 'warning'
                    : 'success'
              }
              size="sm"
            />
          </View>
        </View>

        {/* Sibling Model Variants */}
        {variants.length > 1 ? (
          <View style={[styles.sectionCard, { backgroundColor: themeColors.surface, borderColor: themeColors.border }]}>
            <View style={styles.cardHeader}>
              <Text style={[styles.sectionTitle, { color: themeColors.text }]}>Model Variants ({variants.length})</Text>
              <Layers color={themeColors.primary} size={18} />
            </View>
            {loadingVariants ? (
              <ActivityIndicator size="small" color={themeColors.primary} style={{ marginVertical: 12 }} />
            ) : (
              <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={styles.variantsRow}>
                {variants.map((v) => {
                  const isCurrent = v.id === product.id;
                  return (
                    <TouchableOpacity
                      key={v.id}
                      onPress={() => handleSelectVariant(v)}
                      style={[
                        styles.variantChip,
                        { backgroundColor: themeColors.background, borderColor: themeColors.border },
                        isCurrent && { backgroundColor: themeColors.primarySubtle, borderColor: themeColors.primary }
                      ]}
                    >
                      <Text
                        style={[
                          styles.variantSku,
                          { color: themeColors.text },
                          isCurrent && { color: themeColors.primary }
                        ]}
                      >
                        {v.sku}
                      </Text>
                      <Text
                        style={[
                          styles.variantDetail,
                          { color: themeColors.muted },
                          isCurrent && { color: themeColors.primaryDark }
                        ]}
                      >
                        {v.color || v.size || formatMoney(v.sellingPrice)}
                      </Text>
                    </TouchableOpacity>
                  );
                })}
              </ScrollView>
            )}
          </View>
        ) : null}

        {/* Specifications Table */}
        <View style={[styles.sectionCard, { backgroundColor: themeColors.surface, borderColor: themeColors.border }]}>
          <View style={styles.cardHeader}>
            <Text style={[styles.sectionTitle, { color: themeColors.text }]}>Technical Specifications</Text>
            <FileSpreadsheet color={themeColors.primary} size={18} />
          </View>

          <View style={[styles.specTable, { borderTopColor: themeColors.borderLight }]}>
            <View style={[styles.specRow, { borderBottomColor: themeColors.borderLight }]}>
              <Text style={[styles.specLabel, { color: themeColors.muted }]}>Model / SKU</Text>
              <Text style={[styles.specValue, { color: themeColors.text }]}>{product.sku}</Text>
            </View>
            <View style={[styles.specRow, { borderBottomColor: themeColors.borderLight }]}>
              <Text style={[styles.specLabel, { color: themeColors.muted }]}>Brand</Text>
              <Text style={[styles.specValue, { color: themeColors.text }]}>{product.brandName || '--'}</Text>
            </View>
            <View style={[styles.specRow, { borderBottomColor: themeColors.borderLight }]}>
              <Text style={[styles.specLabel, { color: themeColors.muted }]}>Category</Text>
              <Text style={[styles.specValue, { color: themeColors.text }]}>{product.categoryName || '--'}</Text>
            </View>
            {(product.dimensions || (product.size && product.size !== '--')) ? (
              <View style={[styles.specRow, { borderBottomColor: themeColors.borderLight }]}>
                <Text style={[styles.specLabel, { color: themeColors.muted }]}>Dimensions / Size</Text>
                <Text style={[styles.specValue, { color: themeColors.text }]}>{product.dimensions || product.size}</Text>
              </View>
            ) : null}
            {(product.finish || product.color) ? (
              <View style={[styles.specRow, { borderBottomColor: themeColors.borderLight }]}>
                <Text style={[styles.specLabel, { color: themeColors.muted }]}>Finish / Color</Text>
                <Text style={[styles.specValue, { color: themeColors.text }]}>{product.finish || product.color}</Text>
              </View>
            ) : null}
            {product.material ? (
              <View style={[styles.specRow, { borderBottomColor: themeColors.borderLight }]}>
                <Text style={[styles.specLabel, { color: themeColors.muted }]}>Material</Text>
                <Text style={[styles.specValue, { color: themeColors.text }]}>{product.material}</Text>
              </View>
            ) : null}
            {product.hsnCode ? (
              <View style={[styles.specRow, { borderBottomColor: themeColors.borderLight }]}>
                <Text style={[styles.specLabel, { color: themeColors.muted }]}>HSN Code</Text>
                <Text style={[styles.specValue, { color: themeColors.text }]}>{product.hsnCode}</Text>
              </View>
            ) : null}
            <View style={[styles.specRow, { borderBottomColor: themeColors.borderLight }]}>
              <Text style={[styles.specLabel, { color: themeColors.muted }]}>GST Tax Rate</Text>
              <Text style={[styles.specValue, { color: themeColors.text }]}>{product.gstRate ?? 18}%</Text>
            </View>
            {product.reorderLevel !== undefined ? (
              <View style={[styles.specRow, { borderBottomColor: themeColors.borderLight }]}>
                <Text style={[styles.specLabel, { color: themeColors.muted }]}>Reorder Threshold</Text>
                <Text style={[styles.specValue, { color: themeColors.text }]}>{product.reorderLevel} {product.unit || 'Piece'}</Text>
              </View>
            ) : null}
          </View>

          {product.description && product.description !== '--' ? (
            <View style={[styles.descriptionBox, { backgroundColor: themeColors.background, borderColor: themeColors.border }]}>
              <Text style={[styles.descriptionLabel, { color: themeColors.muted }]}>Product Overview</Text>
              <Text style={[styles.descriptionText, { color: themeColors.textSecondary }]}>{product.description}</Text>
            </View>
          ) : null}
          {canAdjustStock && (
            <View style={{ flexDirection: 'row', gap: 8, marginTop: 12 }}>
              {[1, 5, 10].map((qty) => (
                <TouchableOpacity
                  key={qty}
                  disabled={adjustingStock}
                  onPress={() => handleQuickStockAdjust(qty)}
                  style={{
                    flex: 1,
                    flexDirection: 'row',
                    alignItems: 'center',
                    justifyContent: 'center',
                    gap: 4,
                    paddingVertical: 8,
                    borderRadius: 8,
                    borderWidth: 1,
                    borderColor: themeColors.border,
                    backgroundColor: themeColors.primarySubtle
                  }}
                >
                  <Plus size={13} color={themeColors.primary} />
                  <Text style={{ fontSize: 12, fontWeight: '800', color: themeColors.primary }}>
                    Add {qty} Stock
                  </Text>
                </TouchableOpacity>
              ))}
            </View>
          )}
        </View>
      </ScrollView>

      {/* Bottom Sticky Action Bar */}
      <View style={[styles.footerBar, { backgroundColor: themeColors.surface, borderTopColor: themeColors.border }]}>
        <TouchableOpacity
          onPress={handleShare}
          style={[
            styles.shareActionButton,
            { backgroundColor: themeColors.surface, borderColor: themeColors.border },
            !showAddToQuotation && { flex: 1 }
          ]}
          activeOpacity={0.8}
        >
          <Share2 color={themeColors.primary} size={16} />
          <Text style={[styles.shareActionText, { color: themeColors.text }]}>Share</Text>
        </TouchableOpacity>

        {showAddToQuotation && (
          <>
            <TouchableOpacity
              onPress={handleAddToQuotation}
              style={[
                styles.shareActionButton,
                { flex: 0.9, paddingHorizontal: 10, backgroundColor: themeColors.surface, borderColor: themeColors.primary }
              ]}
              activeOpacity={0.8}
            >
              <Tag color={themeColors.primary} size={15} />
              <Text style={[styles.shareActionText, { color: themeColors.primary }]} numberOfLines={1}>Quote</Text>
            </TouchableOpacity>

            <TouchableOpacity
              onPress={handleAddToQuickSale}
              style={[styles.quoteActionButton, { flex: 1.5, paddingHorizontal: 10 }]}
              activeOpacity={0.8}
            >
              <Zap color={colors.white} size={15} />
              <Text style={styles.quoteActionText} numberOfLines={1} adjustsFontSizeToFit>Add to Quick Sale</Text>
            </TouchableOpacity>
          </>
        )}
      </View>
    </Screen>
  );
};

const styles = StyleSheet.create({
  scrollContent: {
    padding: spacing.md,
    paddingBottom: 100
  },
  imageBox: {
    backgroundColor: colors.surface,
    borderColor: colors.border,
    borderRadius: 12,
    borderWidth: 1,
    height: 240,
    justifyContent: 'center',
    alignItems: 'center',
    marginBottom: spacing.md,
    overflow: 'hidden',
    position: 'relative'
  },
  productImg: {
    width: '90%',
    height: '90%'
  },
  noImagePlaceholder: {
    alignItems: 'center',
    gap: 8
  },
  noImageText: {
    color: colors.muted,
    fontSize: 12,
    fontWeight: '700'
  },
  floatingBadges: {
    position: 'absolute',
    top: 10,
    left: 10,
    flexDirection: 'row',
    gap: 6
  },
  sectionCard: {
    backgroundColor: colors.surface,
    borderColor: colors.border,
    borderRadius: 12,
    borderWidth: 1,
    marginBottom: spacing.md,
    padding: spacing.md
  },
  productName: {
    color: colors.text,
    fontSize: 18,
    fontWeight: '900',
    letterSpacing: -0.2
  },
  brandSubtitle: {
    color: colors.muted,
    fontSize: 12,
    fontWeight: '600',
    marginTop: 2,
    marginBottom: 12
  },
  priceRow: {
    flexDirection: 'row',
    alignItems: 'baseline',
    justifyContent: 'space-between',
    borderTopColor: colors.borderLight,
    borderTopWidth: 1,
    paddingTop: 10,
    marginBottom: 10
  },
  sellingPriceLabel: {
    color: colors.muted,
    fontSize: 10,
    fontWeight: '800',
    textTransform: 'uppercase',
    letterSpacing: 0.4
  },
  sellingPrice: {
    color: colors.primary,
    fontSize: 22,
    fontWeight: '900',
    letterSpacing: -0.5,
    marginTop: 2
  },
  mrpBox: {
    alignItems: 'flex-end'
  },
  mrpLabel: {
    color: colors.muted,
    fontSize: 10,
    fontWeight: '700',
    textTransform: 'uppercase'
  },
  mrpValue: {
    color: colors.muted,
    fontSize: 14,
    fontWeight: '700',
    textDecorationLine: 'line-through'
  },
  stockStatusRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    backgroundColor: colors.background,
    borderColor: colors.border,
    borderWidth: 1,
    borderRadius: 8,
    paddingHorizontal: 12,
    paddingVertical: 8
  },
  stockLeft: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6
  },
  stockLabel: {
    color: colors.muted,
    fontSize: 12,
    fontWeight: '600'
  },
  stockQty: {
    color: colors.text,
    fontSize: 13,
    fontWeight: '800'
  },
  cardHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    marginBottom: spacing.sm
  },
  sectionTitle: {
    color: colors.text,
    fontSize: 14,
    fontWeight: '800'
  },
  variantsRow: {
    gap: 8,
    paddingVertical: 4
  },
  variantChip: {
    backgroundColor: colors.background,
    borderColor: colors.border,
    borderWidth: 1,
    borderRadius: 8,
    paddingHorizontal: 12,
    paddingVertical: 8
  },
  variantChipSelected: {
    backgroundColor: colors.primarySubtle,
    borderColor: colors.primary
  },
  variantSku: {
    color: colors.text,
    fontSize: 12,
    fontWeight: '800'
  },
  variantSkuSelected: {
    color: colors.primary
  },
  variantDetail: {
    color: colors.muted,
    fontSize: 11,
    marginTop: 2
  },
  variantDetailSelected: {
    color: colors.primaryDark
  },
  specTable: {
    borderTopColor: colors.borderLight,
    borderTopWidth: 1
  },
  specRow: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    borderBottomColor: colors.borderLight,
    borderBottomWidth: 1,
    paddingVertical: 8
  },
  specLabel: {
    color: colors.muted,
    fontSize: 12,
    fontWeight: '600'
  },
  specValue: {
    color: colors.text,
    fontSize: 12,
    fontWeight: '800'
  },
  descriptionBox: {
    backgroundColor: colors.background,
    borderColor: colors.border,
    borderWidth: 1,
    borderRadius: 8,
    marginTop: 12,
    padding: 10
  },
  descriptionLabel: {
    color: colors.muted,
    fontSize: 10,
    fontWeight: '800',
    textTransform: 'uppercase',
    marginBottom: 4
  },
  descriptionText: {
    color: colors.textSecondary,
    fontSize: 12,
    lineHeight: 18
  },
  footerBar: {
    backgroundColor: colors.surface,
    borderTopColor: colors.border,
    borderTopWidth: 1,
    bottom: 0,
    flexDirection: 'row',
    gap: 10,
    left: 0,
    padding: 12,
    position: 'absolute',
    right: 0
  },
  shareActionButton: {
    alignItems: 'center',
    backgroundColor: colors.surface,
    borderColor: colors.border,
    borderRadius: 8,
    borderWidth: 1,
    flexDirection: 'row',
    gap: 6,
    justifyContent: 'center',
    paddingHorizontal: 14,
    paddingVertical: 12
  },
  shareActionText: {
    color: colors.text,
    fontSize: 13,
    fontWeight: '800'
  },
  quoteActionButton: {
    alignItems: 'center',
    backgroundColor: colors.primary,
    borderRadius: 8,
    flex: 1,
    flexDirection: 'row',
    gap: 6,
    justifyContent: 'center',
    paddingVertical: 12
  },
  quoteActionText: {
    color: colors.white,
    fontSize: 13,
    fontWeight: '800'
  }
});

export default ProductDetailScreen;
