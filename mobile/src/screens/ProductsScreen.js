import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  FlatList,
  Image,
  RefreshControl,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  TouchableOpacity,
  View
} from 'react-native';
import { useFocusEffect } from '@react-navigation/native';
import { FilePlus2, Package, Search, Tag, Truck } from 'lucide-react-native';
import { getErrorMessage } from '../api/client';
import { brandService, categoryService, productService, resolveMediaUrl } from '../api/services';
import AddCatalogModal from '../components/AddCatalogModal';
import { ScalePressable, StaggeredFadeSlide } from '../components/AnimatedPrimitives';
import AppHeader from '../components/AppHeader';
import CreateBrandModal from '../components/CreateBrandModal';
import DistributorInvoiceModal from '../components/DistributorInvoiceModal';
import Screen from '../components/Screen';
import { EmptyView, ErrorView, LoadingView } from '../components/StateViews';
import StatusPill from '../components/StatusPill';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';
import { typography } from '../theme/tokens';
import { formatMoney } from '../utils/formatters';
import { createLatestRequestRunner } from '../utils/latestRequest';
import { canAddDistributorInvoice, canCreateListResource, canManageBrandCatalog } from '../utils/roleAccess';
import { buildProductCatalogFilterParams } from '../utils/distributorInvoice';

const ProductCard = ({ item, index, onPress }) => {
  const { colors } = useTheme();
  const [imgErr, setImgErr] = useState(false);

  const rawImg =
    item.images?.find((img) => img.isPrimary)?.imageUrl ||
    item.images?.[0]?.imageUrl ||
    item.imageUrls?.[0] ||
    item.imageUrl;
  const imageUri = resolveMediaUrl(rawImg);

  const stock = Number(item.stockQuantity ?? 0);
  const reorder = Number(item.reorderLevel ?? 10);
  const stockBadge = stock <= 0 ? 'Out of Stock' : stock <= reorder ? 'Low Stock' : 'In Stock';
  const stockType = stock <= 0 ? 'danger' : stock <= reorder ? 'warning' : 'success';

  const dimensionsLabel = item.dimensions || (item.size && item.size !== '--' ? item.size : '--');
  const finishLabel = item.finish || item.color || item.material || '--';
  const gstLabel = `${item.gstRate ?? 18}% GST`;

  return (
    <StaggeredFadeSlide index={index} delayStep={30}>
      <ScalePressable
        onPress={onPress}
        style={[styles.card, { backgroundColor: colors.surface, borderColor: colors.border }]}
      >
        <View style={styles.cardTop}>
          <View style={[styles.thumbBox, { backgroundColor: colors.background, borderColor: colors.border }]}>
            {imageUri && !imgErr ? (
              <Image
                source={{ uri: imageUri }}
                style={styles.thumbImg}
                resizeMode="cover"
                onError={() => setImgErr(true)}
              />
            ) : (
              <Package size={24} color={colors.primary} strokeWidth={1.8} />
            )}
          </View>

          <View style={styles.cardInfo}>
            <View style={styles.brandRow}>
              <StatusPill label={item.brandName || 'Catalog'} type="info" size="sm" />
              {item.categoryName ? <StatusPill label={item.categoryName} type="neutral" size="sm" /> : null}
              <StatusPill label={`${stockBadge} (${stock})`} type={stockType} size="sm" />
            </View>
            <Text style={[styles.productName, { color: colors.text }]} numberOfLines={2}>
              {item.name}
            </Text>
            <Text style={[styles.skuText, typography.mono, { color: colors.muted }]} numberOfLines={1}>
              SKU: {item.sku || '--'}
            </Text>
          </View>
        </View>

        <View style={[styles.specsStrip, { borderTopColor: colors.borderLight, borderBottomColor: colors.borderLight }]}>
          <View style={styles.specCol}>
            <Text style={[styles.specLabel, { color: colors.muted }]}>Size / Dim.</Text>
            <Text style={[styles.specVal, typography.mono, { color: colors.text }]} numberOfLines={1}>
              {dimensionsLabel}
            </Text>
          </View>
          <View style={[styles.specCol, { flex: 1.35 }]}>
            <Text style={[styles.specLabel, { color: colors.muted }]}>HSN & Tax</Text>
            <Text style={[styles.specVal, typography.mono, { color: colors.text }]} numberOfLines={2}>
              {item.hsnCode || '--'} • {gstLabel}
            </Text>
          </View>
          <View style={styles.specCol}>
            <Text style={[styles.specLabel, { color: colors.muted }]}>Finish</Text>
            <Text style={[styles.specVal, { color: colors.text }]} numberOfLines={1}>
              {finishLabel}
            </Text>
          </View>
        </View>

        <View style={styles.priceFooter}>
          <View style={styles.priceLeft}>
            <Text style={[styles.sellingPrice, typography.tabularNumber, { color: colors.primary }]}>
              {formatMoney(item.sellingPrice)}
            </Text>
            {Number(item.mrp || 0) > Number(item.sellingPrice || 0) ? (
              <Text style={[styles.mrpText, typography.tabularNumber, { color: colors.muted }]}>
                MRP {formatMoney(item.mrp)}
              </Text>
            ) : null}
          </View>
          <Text style={[styles.unitText, { color: colors.muted }]}>per {item.unit || 'Piece'}</Text>
        </View>
      </ScalePressable>
    </StaggeredFadeSlide>
  );
};

const ProductsScreen = ({ navigation }) => {
  const { user } = useAuth();
  const { colors } = useTheme();
  const canAddBrand = canCreateListResource(user?.role, 'brands');
  const canAddCatalog = canManageBrandCatalog(user?.role);
  const canAddDistInvoice = canAddDistributorInvoice(user?.role);

  const [products, setProducts] = useState([]);
  const [totalCount, setTotalCount] = useState(0);
  const [brands, setBrands] = useState([]);
  const [categories, setCategories] = useState([]);
  const [selectedBrandId, setSelectedBrandId] = useState(null);
  const [selectedCategoryId, setSelectedCategoryId] = useState(null);
  const [query, setQuery] = useState('');
  const [stockFilter, setStockFilter] = useState('DEALT');
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState('');

  const [showAddBrand, setShowAddBrand] = useState(false);
  const [showAddCatalog, setShowAddCatalog] = useState(false);
  const [showDistInvoice, setShowDistInvoice] = useState(false);

  const runner = useRef(null);
  if (!runner.current) runner.current = createLatestRequestRunner();

  const loadFilters = useCallback(async (brandId = selectedBrandId) => {
    try {
      const catParams = brandId ? { brandId } : {};
      const [brandList, categoryList] = await Promise.all([
        brandService.getActive().catch(() => brandService.getAll()),
        categoryService.getActive(catParams).catch(() => categoryService.getAll(catParams))
      ]);
      setBrands(Array.isArray(brandList) ? brandList : []);
      const safeCats = Array.isArray(categoryList) ? categoryList : [];
      setCategories(safeCats);
      setSelectedCategoryId((curr) =>
        curr && !safeCats.some((c) => c.id === curr) ? null : curr
      );
    } catch {
      // Keep existing filter chips if metadata fetch temporarily fails
    }
  }, [selectedBrandId]);

  const loadProducts = useCallback(async (
    nextQuery = query,
    brandId = selectedBrandId,
    categoryId = selectedCategoryId,
    nextStock = stockFilter
  ) => {
    setError('');
    const params = buildProductCatalogFilterParams({
      stockFilter: nextStock,
      brandId,
      categoryId,
      size: 80
    });
    await runner.current.run(() => productService.getFilteredPage(nextQuery, params), {
      onSuccess: (pageData) => {
        setProducts(Array.isArray(pageData?.content) ? pageData.content : []);
        setTotalCount(pageData?.totalElements ?? 0);
      },
      onError: (err) => setError(getErrorMessage(err)),
      onFinally: () => {
        setLoading(false);
        setRefreshing(false);
      }
    });
  }, [query, selectedBrandId, selectedCategoryId, stockFilter]);

  useEffect(() => {
    loadFilters(selectedBrandId);
  }, [loadFilters, selectedBrandId]);

  useEffect(() => {
    const timer = setTimeout(
      () => loadProducts(query, selectedBrandId, selectedCategoryId, stockFilter),
      query.trim() ? 300 : 0
    );
    const r = runner.current;
    return () => {
      clearTimeout(timer);
      r.invalidate();
    };
  }, [loadProducts, query, selectedBrandId, selectedCategoryId, stockFilter]);

  useFocusEffect(
    useCallback(() => {
      loadFilters(selectedBrandId);
      loadProducts(query, selectedBrandId, selectedCategoryId, stockFilter);
    }, [loadFilters, loadProducts, query, selectedBrandId, selectedCategoryId, stockFilter])
  );

  const visibleProducts = useMemo(() => {
    if (stockFilter === 'LOW') {
      return products.filter((p) => Number(p.stockQuantity ?? 0) <= Number(p.reorderLevel ?? 10));
    }
    if (stockFilter === 'IN_STOCK') {
      return products.filter((p) => Number(p.stockQuantity ?? 0) > 0);
    }
    return products;
  }, [products, stockFilter]);

  if (loading) return <LoadingView label="Loading product catalog..." />;
  if (error) return <ErrorView message={error} onRetry={() => loadProducts(query, selectedBrandId, selectedCategoryId, stockFilter)} />;

  return (
    <Screen padded={false}>
      <AppHeader
        title="Products Catalog"
        subtitle={`${totalCount || visibleProducts.length} ${stockFilter === 'CATALOG' ? 'catalogue-only' : 'dealt store'} SKUs`}
        showThemeToggle
      />

      {/* 3-Action Header Bar + Search */}
      <View style={[styles.controlsWrap, { backgroundColor: colors.surface, borderBottomColor: colors.border }]}>
        {(canAddBrand || canAddCatalog || canAddDistInvoice) && (
          <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={styles.actionsBar}>
            {canAddBrand && (
              <ScalePressable
                onPress={() => setShowAddBrand(true)}
                style={[styles.actionBtn, { backgroundColor: colors.primarySubtle, borderColor: colors.primaryBorder }]}
              >
                <Tag size={14} color={colors.primary} />
                <Text style={[styles.actionBtnText, { color: colors.primary }]}>Add Brand</Text>
              </ScalePressable>
            )}
            {canAddCatalog && (
              <ScalePressable
                onPress={() => setShowAddCatalog(true)}
                style={[styles.actionBtn, { backgroundColor: colors.primary, borderColor: colors.primary }]}
              >
                <FilePlus2 size={14} color="#FFFFFF" />
                <Text style={[styles.actionBtnText, { color: '#FFFFFF' }]}>Add Catalogue</Text>
              </ScalePressable>
            )}
            {canAddDistInvoice && (
              <ScalePressable
                onPress={() => setShowDistInvoice(true)}
                style={[styles.actionBtn, { backgroundColor: colors.background, borderColor: colors.border }]}
              >
                <Truck size={14} color={colors.text} />
                <Text style={[styles.actionBtnText, { color: colors.text }]}>Add Dist. Invoice</Text>
              </ScalePressable>
            )}
          </ScrollView>
        )}

        <View style={[styles.searchBox, { backgroundColor: colors.background, borderColor: colors.border }]}>
          <Search size={15} color={colors.muted} />
          <TextInput
            placeholder="Search SKU, name, HSN, or brand..."
            placeholderTextColor={colors.muted}
            value={query}
            onChangeText={setQuery}
            style={[styles.searchInput, { color: colors.text }]}
            autoCapitalize="none"
          />
        </View>

        {brands.length > 0 && (
          <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={styles.filterChips}>
            <TouchableOpacity
              onPress={() => {
                setSelectedBrandId(null);
                setSelectedCategoryId(null);
              }}
              style={[
                styles.filterChip,
                {
                  backgroundColor: selectedBrandId === null ? colors.primarySubtle : colors.background,
                  borderColor: selectedBrandId === null ? colors.primary : colors.border
                }
              ]}
            >
              <Text style={[styles.filterChipText, { color: selectedBrandId === null ? colors.primary : colors.muted }]}>
                All Brands
              </Text>
            </TouchableOpacity>
            {brands.map((b) => {
              const active = selectedBrandId === b.id;
              return (
                <TouchableOpacity
                  key={`brand-${b.id}`}
                  onPress={() => setSelectedBrandId(active ? null : b.id)}
                  style={[
                    styles.filterChip,
                    {
                      backgroundColor: active ? colors.primarySubtle : colors.background,
                      borderColor: active ? colors.primary : colors.border
                    }
                  ]}
                >
                  <Text style={[styles.filterChipText, { color: active ? colors.primary : colors.muted }]}>
                    {b.name}
                  </Text>
                </TouchableOpacity>
              );
            })}
          </ScrollView>
        )}

        {categories.length > 0 && (
          <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={styles.filterChips}>
            <TouchableOpacity
              onPress={() => setSelectedCategoryId(null)}
              style={[
                styles.filterChip,
                {
                  backgroundColor: selectedCategoryId === null ? colors.primarySubtle : colors.background,
                  borderColor: selectedCategoryId === null ? colors.primary : colors.border
                }
              ]}
            >
              <Text style={[styles.filterChipText, { color: selectedCategoryId === null ? colors.primary : colors.muted }]}>
                All Categories
              </Text>
            </TouchableOpacity>
            {categories.map((cat) => {
              const active = selectedCategoryId === cat.id;
              return (
                <TouchableOpacity
                  key={`cat-${cat.id}`}
                  onPress={() => setSelectedCategoryId(active ? null : cat.id)}
                  style={[
                    styles.filterChip,
                    {
                      backgroundColor: active ? colors.primarySubtle : colors.background,
                      borderColor: active ? colors.primary : colors.border
                    }
                  ]}
                >
                  <Text style={[styles.filterChipText, { color: active ? colors.primary : colors.muted }]}>
                    {cat.name}
                  </Text>
                </TouchableOpacity>
              );
            })}
          </ScrollView>
        )}

        <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={styles.filterChips}>
          {[
            { key: 'DEALT', label: 'Dealt SKUs' },
            { key: 'IN_STOCK', label: 'In Stock' },
            { key: 'LOW', label: 'Low Stock' },
            { key: 'CATALOG', label: 'Brand Catalogue' }
          ].map((f) => {
            const active = stockFilter === f.key;
            return (
              <TouchableOpacity
                key={f.key}
                onPress={() => setStockFilter(f.key)}
                style={[
                  styles.filterChip,
                  {
                    backgroundColor: active ? colors.primarySubtle : colors.background,
                    borderColor: active ? colors.primary : colors.border
                  }
                ]}
              >
                <Text style={[styles.filterChipText, { color: active ? colors.primary : colors.muted }]}>
                  {f.label}
                </Text>
              </TouchableOpacity>
            );
          })}
          {(selectedBrandId || selectedCategoryId || stockFilter !== 'DEALT' || query.trim()) && (
            <TouchableOpacity
              onPress={() => {
                setSelectedBrandId(null);
                setSelectedCategoryId(null);
                setStockFilter('DEALT');
                setQuery('');
              }}
              style={[styles.filterChip, { backgroundColor: colors.background, borderColor: colors.border }]}
            >
              <Text style={[styles.filterChipText, { color: colors.text }]}>Clear</Text>
            </TouchableOpacity>
          )}
        </ScrollView>
      </View>

      <FlatList
        data={visibleProducts}
        keyExtractor={(item) => String(item.id)}
        contentContainerStyle={styles.listContent}
        refreshControl={
          <RefreshControl
            refreshing={refreshing}
            onRefresh={() => {
              setRefreshing(true);
              loadFilters(selectedBrandId);
              loadProducts(query, selectedBrandId, selectedCategoryId, stockFilter);
            }}
          />
        }
        ListEmptyComponent={
          <EmptyView
            title={stockFilter === 'CATALOG' ? 'No brand catalogue SKUs' : 'No dealt products yet'}
            message={
              stockFilter === 'CATALOG'
                ? 'Upload a brand PDF catalogue to keep reference SKUs ready for distributor invoices.'
                : 'Stock in products via Add Dist. Invoice or add a SKU to display items you deal in.'
            }
          />
        }
        renderItem={({ item, index }) => (
          <ProductCard
            item={item}
            index={index}
            onPress={() => navigation.navigate('ProductDetail', { id: item.id })}
          />
        )}
      />

      {canAddBrand && (
        <CreateBrandModal
          visible={showAddBrand}
          onClose={() => setShowAddBrand(false)}
          onSuccess={(newBrand) => {
            setShowAddBrand(false);
            loadFilters(selectedBrandId);
            loadProducts(query, selectedBrandId, selectedCategoryId, stockFilter);
            if (newBrand?.id) {
              navigation.navigate('BrandDetail', { id: newBrand.id, initialBrand: newBrand });
            }
          }}
        />
      )}

      {canAddCatalog && (
        <AddCatalogModal
          visible={showAddCatalog}
          onClose={() => setShowAddCatalog(false)}
          onSuccess={() => {
            loadFilters(selectedBrandId);
            loadProducts(query, selectedBrandId, selectedCategoryId, stockFilter);
          }}
        />
      )}

      {canAddDistInvoice && (
        <DistributorInvoiceModal
          visible={showDistInvoice}
          onClose={() => setShowDistInvoice(false)}
          onSuccess={() => loadProducts(query, selectedBrandId, selectedCategoryId, stockFilter)}
        />
      )}
    </Screen>
  );
};

const styles = StyleSheet.create({
  controlsWrap: {
    paddingHorizontal: 12,
    paddingVertical: 10,
    borderBottomWidth: 1,
    gap: 8
  },
  actionsBar: {
    gap: 8
  },
  actionBtn: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6,
    borderWidth: 1,
    borderRadius: 8,
    paddingHorizontal: 11,
    paddingVertical: 8
  },
  actionBtnText: {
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
  filterChips: {
    flexDirection: 'row',
    gap: 8
  },
  filterChip: {
    borderWidth: 1,
    borderRadius: 999,
    paddingHorizontal: 10,
    paddingVertical: 4
  },
  filterChipText: {
    fontSize: 11,
    fontWeight: '800'
  },
  listContent: {
    padding: 12,
    paddingBottom: 28,
    gap: 10
  },
  card: {
    borderRadius: 12,
    borderWidth: 1,
    padding: 12,
    gap: 10
  },
  cardTop: {
    flexDirection: 'row',
    gap: 12
  },
  thumbBox: {
    width: 68,
    height: 68,
    borderRadius: 10,
    borderWidth: 1,
    alignItems: 'center',
    justifyContent: 'center',
    overflow: 'hidden'
  },
  thumbImg: {
    width: '100%',
    height: '100%'
  },
  cardInfo: {
    flex: 1,
    gap: 4
  },
  brandRow: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: 6
  },
  productName: {
    fontSize: 14,
    fontWeight: '800'
  },
  skuText: {
    fontSize: 11,
    fontWeight: '700'
  },
  specsStrip: {
    flexDirection: 'row',
    borderTopWidth: 1,
    borderBottomWidth: 1,
    paddingVertical: 8,
    gap: 8
  },
  specCol: {
    flex: 1
  },
  specLabel: {
    fontSize: 10,
    fontWeight: '700',
    textTransform: 'uppercase'
  },
  specVal: {
    fontSize: 11,
    fontWeight: '700',
    marginTop: 2
  },
  priceFooter: {
    flexDirection: 'row',
    alignItems: 'baseline',
    justifyContent: 'space-between'
  },
  priceLeft: {
    flexDirection: 'row',
    alignItems: 'baseline',
    gap: 8
  },
  sellingPrice: {
    fontSize: 16,
    fontWeight: '900'
  },
  mrpText: {
    fontSize: 12,
    textDecorationLine: 'line-through'
  },
  unitText: {
    fontSize: 11,
    fontWeight: '600'
  }
});

export default ProductsScreen;
