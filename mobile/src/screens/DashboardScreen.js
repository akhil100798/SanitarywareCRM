import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { useFocusEffect } from '@react-navigation/native';
import {
  RefreshControl,
  ScrollView,
  StyleSheet,
  Text,
  TouchableOpacity,
  View
} from 'react-native';
import {
  AlertTriangle,
  BarChart3,
  Bell,
  Boxes,
  CheckCircle2,
  CreditCard,
  IndianRupee,
  Package,
  ShoppingCart,
  TrendingUp,
  Users,
  Wifi,
  WifiOff,
  Zap
} from 'lucide-react-native';
import { getErrorMessage } from '../api/client';
import { dashboardService, inventoryAnalyticsService, orderService } from '../api/services';
import { AnimatedCounter, ScalePressable, StaggeredFadeSlide } from '../components/AnimatedPrimitives';
import AppHeader from '../components/AppHeader';
import KpiCard from '../components/KpiCard';
import Screen from '../components/Screen';
import { ErrorView, LoadingView } from '../components/StateViews';
import StatusPill from '../components/StatusPill';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';
import { typography } from '../theme/tokens';
import { formatDashboardSalesTrend } from '../utils/distributorInvoice';
import { formatDate, formatMoney } from '../utils/formatters';
import { offlineSyncManager } from '../utils/offlineSyncManager';
import { quickSaleEvents } from '../utils/quickSale';
import { canAccessStockReceive } from '../utils/opsValidation';
import {
  canAccessQuickSale,
  canCreateListResource,
  canViewFinancialReports
} from '../utils/roleAccess';

const DashboardScreen = ({ navigation }) => {
  const { user, logout } = useAuth();
  const { colors } = useTheme();
  const canViewFinancials = canViewFinancialReports(user?.role);
  const canDoQuickSale = canAccessQuickSale(user?.role);
  const canReceiveStock = canAccessStockReceive(user?.role);
  const canViewCustomers = canCreateListResource(user?.role, 'customers');

  const [stats, setStats] = useState(null);
  const [recentOrders, setRecentOrders] = useState([]);
  const [inventoryHealth, setInventoryHealth] = useState(null);
  const [isForcedOffline, setIsForcedOffline] = useState(false);
  const [pendingSyncCount, setPendingSyncCount] = useState(0);
  const [selectedDayIdx, setSelectedDayIdx] = useState(6);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState('');

  const syncOfflineBadge = useCallback(async () => {
    try {
      const [forced, pending] = await Promise.all([
        offlineSyncManager.isForcedOffline(),
        offlineSyncManager.getPendingCount()
      ]);
      setIsForcedOffline(forced);
      setPendingSyncCount(pending);
    } catch {
      // ignore
    }
  }, []);

  const loadStats = useCallback(async () => {
    try {
      setError('');
      const [data, invSummary, ordersData] = await Promise.all([
        dashboardService.getStats(),
        canReceiveStock ? inventoryAnalyticsService.getSummary().catch(() => null) : Promise.resolve(null),
        canDoQuickSale ? orderService.getAll({ size: 80, sort: 'id,desc' }).catch(() => []) : Promise.resolve([])
      ]);
      setStats(data);
      setInventoryHealth(invSummary);
      const mergedOrders = ordersData?.length ? ordersData : (data?.recentOrders || []);
      setRecentOrders(mergedOrders);
      await syncOfflineBadge();
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, [canReceiveStock, canDoQuickSale, syncOfflineBadge]);

  useEffect(() => {
    loadStats();
    const unsub = offlineSyncManager.subscribe(syncOfflineBadge);
    const unsubSales = quickSaleEvents.onSaleCompleted(() => {
      loadStats();
    });
    return () => {
      unsub();
      unsubSales();
    };
  }, [loadStats, syncOfflineBadge]);

  useFocusEffect(
    useCallback(() => {
      loadStats();
    }, [loadStats])
  );

  const salesTrend = useMemo(
    () => (canDoQuickSale ? formatDashboardSalesTrend(recentOrders) : formatDashboardSalesTrend([])),
    [canDoQuickSale, recentOrders]
  );

  const selectedDay = salesTrend.days[selectedDayIdx] || salesTrend.days[salesTrend.days.length - 1];

  if (loading) {
    return <LoadingView label="Loading showroom analytics..." />;
  }

  if (error) {
    return <ErrorView message={error} onRetry={loadStats} onLogout={logout} />;
  }

  const quickActions = [
    canDoQuickSale && {
      key: 'quickSale',
      label: 'Quick Sale',
      icon: Zap,
      onPress: () => navigation.navigate('QuickSale')
    },
    canReceiveStock && {
      key: 'stockIn',
      label: 'Stock In',
      icon: Boxes,
      onPress: () => navigation.navigate('StockReceive')
    },
    canViewCustomers && {
      key: 'customers',
      label: 'Customers',
      icon: Users,
      onPress: () => navigation.navigate('Customers')
    },
    canViewFinancials && {
      key: 'reports',
      label: 'Reports',
      icon: BarChart3,
      onPress: () => navigation.navigate('Reports')
    }
  ].filter(Boolean);

  return (
    <Screen padded={false}>
      <AppHeader
        title="PravahDesk CRM"
        subtitle={`Welcome, ${user?.fullName || user?.username}`}
        brandLogo
        showThemeToggle
        rightIcon={Bell}
        onRightPress={() => navigation?.navigate('Notifications')}
      />

      <ScrollView
        contentContainerStyle={styles.content}
        refreshControl={
          <RefreshControl
            refreshing={refreshing}
            onRefresh={() => {
              setRefreshing(true);
              loadStats();
            }}
          />
        }
        showsVerticalScrollIndicator={false}
      >
        {/* Top Greeting & Live Sync Status Strip */}
        <StaggeredFadeSlide index={0}>
          <View style={styles.greetingBar}>
            <View>
              <Text style={[styles.eyebrow, { color: colors.muted }]}>
                {(user?.storeName || 'STORE OPERATIONS').toUpperCase()}
              </Text>
              <Text style={[styles.showroomHeading, { color: colors.text }]}>
                {canViewFinancials ? 'Executive Command' : 'Warehouse Fulfillment'}
              </Text>
            </View>

            <ScalePressable
              onPress={() => navigation.navigate('OfflineSync')}
              style={[
                styles.syncPill,
                {
                  backgroundColor: isForcedOffline ? colors.warningBg : colors.successBg,
                  borderColor: isForcedOffline ? colors.warningBorder : colors.successBorder
                }
              ]}
            >
              {isForcedOffline ? (
                <WifiOff size={13} color={colors.warning} />
              ) : (
                <Wifi size={13} color={colors.success} />
              )}
              <Text
                style={[
                  styles.syncPillText,
                  { color: isForcedOffline ? colors.warning : colors.success }
                ]}
              >
                {isForcedOffline
                  ? `Offline (${pendingSyncCount})`
                  : pendingSyncCount > 0
                    ? `Sync (${pendingSyncCount})`
                    : 'Live'}
              </Text>
            </ScalePressable>
          </View>
        </StaggeredFadeSlide>

        {/* KPI Cards Row / Grid */}
        <StaggeredFadeSlide index={1}>
          <View style={styles.kpiGrid}>
            {canDoQuickSale ? (
              <>
                <View style={styles.kpiCell}>
                  <KpiCard
                    label="Today's Sales"
                    icon={Zap}
                    tone={colors.primary}
                    subtitle={`${salesTrend.todayOrderCount} bills today`}
                    onPress={() =>
                      navigation.navigate('More', {
                        screen: 'ModuleList',
                        params: { resource: 'orders', title: 'Orders' }
                      })
                    }
                    valueNode={
                      <AnimatedCounter
                        value={salesTrend.todaySales}
                        formatter={formatMoney}
                        style={[styles.kpiVal, typography.tabularNumber, { color: colors.primary }]}
                      />
                    }
                  />
                </View>
                {canViewFinancials ? (
                  <View style={styles.kpiCell}>
                    <KpiCard
                      label="Monthly Revenue"
                      icon={TrendingUp}
                      tone={colors.success}
                      subtitle="Collected this month"
                      onPress={() => navigation.navigate('Reports')}
                      valueNode={
                        <AnimatedCounter
                          value={stats?.totalRevenue ?? 0}
                          formatter={formatMoney}
                          style={[styles.kpiVal, typography.tabularNumber, { color: colors.text }]}
                        />
                      }
                    />
                  </View>
                ) : (
                  <View style={styles.kpiCell}>
                    <KpiCard
                      label="Total Orders"
                      icon={ShoppingCart}
                      tone={colors.success}
                      subtitle="Active pipeline"
                      valueNode={
                        <AnimatedCounter
                          value={stats?.totalOrders ?? 0}
                          style={[styles.kpiVal, typography.tabularNumber, { color: colors.text }]}
                        />
                      }
                    />
                  </View>
                )}
                {canViewFinancials ? (
                  <View style={styles.kpiCell}>
                    <KpiCard
                      label="Receivables"
                      icon={IndianRupee}
                      tone={colors.warning}
                      subtitle="Pending collections"
                      onPress={() => navigation.navigate('PaymentLedger')}
                      valueNode={
                        <AnimatedCounter
                          value={stats?.totalReceivables ?? 0}
                          formatter={formatMoney}
                          style={[styles.kpiVal, typography.tabularNumber, { color: colors.warning }]}
                        />
                      }
                    />
                  </View>
                ) : (
                  <View style={styles.kpiCell}>
                    <KpiCard
                      label="Pending Orders"
                      icon={TrendingUp}
                      tone={colors.warning}
                      subtitle="In fulfillment"
                      valueNode={
                        <AnimatedCounter
                          value={stats?.pendingOrders ?? 0}
                          style={[styles.kpiVal, typography.tabularNumber, { color: colors.warning }]}
                        />
                      }
                    />
                  </View>
                )}
                <View style={styles.kpiCell}>
                  <KpiCard
                    label="Low Stock"
                    icon={AlertTriangle}
                    tone={colors.danger}
                    subtitle="Reorder alerts"
                    onPress={() => navigation.navigate('Products')}
                    valueNode={
                      <AnimatedCounter
                        value={stats?.lowStockProducts ?? 0}
                        style={[styles.kpiVal, typography.tabularNumber, { color: colors.danger }]}
                      />
                    }
                  />
                </View>
              </>
            ) : (
              <>
                <View style={styles.kpiCell}>
                  <KpiCard
                    label="Total Orders"
                    icon={ShoppingCart}
                    tone={colors.primary}
                    subtitle="Dispatch queue"
                    value={stats?.totalOrders ?? 0}
                  />
                </View>
                <View style={styles.kpiCell}>
                  <KpiCard
                    label="Pending Orders"
                    icon={AlertTriangle}
                    tone={colors.warning}
                    subtitle="Ready to pack"
                    value={stats?.pendingOrders ?? 0}
                  />
                </View>
                <View style={styles.kpiCell}>
                  <KpiCard
                    label="Low Stock"
                    icon={Package}
                    tone={colors.danger}
                    subtitle="Needs restock"
                    onPress={() => navigation.navigate('StockReceive')}
                    value={stats?.lowStockProducts ?? 0}
                  />
                </View>
                <View style={styles.kpiCell}>
                  <KpiCard
                    label="Healthy SKUs"
                    icon={CheckCircle2}
                    tone={colors.success}
                    subtitle="In showroom stock"
                    value={inventoryHealth?.healthyStockCount ?? 0}
                  />
                </View>
              </>
            )}
          </View>
        </StaggeredFadeSlide>

        {/* Quick Actions Strip */}
        {quickActions.length > 0 && (
          <StaggeredFadeSlide index={2}>
            <View style={[styles.sectionCard, { backgroundColor: colors.surface, borderColor: colors.border }]}>
              <Text style={[styles.sectionTitle, { color: colors.text }]}>Quick Actions</Text>
              <View style={styles.quickActionsRow}>
                {quickActions.map((act) => {
                  const Icon = act.icon;
                  return (
                    <ScalePressable
                      key={act.key}
                      onPress={act.onPress}
                      style={[
                        styles.quickActionTile,
                        { backgroundColor: colors.primarySubtle, borderColor: colors.primaryBorder }
                      ]}
                    >
                      <Icon size={18} color={colors.primary} />
                      <Text style={[styles.quickActionText, { color: colors.primary }]} numberOfLines={1}>
                        {act.label}
                      </Text>
                    </ScalePressable>
                  );
                })}
              </View>
            </View>
          </StaggeredFadeSlide>
        )}

        {/* Interactive 7-Day Sales Bar Chart (Counter & Executive Roles Only) */}
        {canDoQuickSale && (
          <StaggeredFadeSlide index={3}>
            <View style={[styles.sectionCard, { backgroundColor: colors.surface, borderColor: colors.border }]}>
              <View style={styles.chartHeader}>
                <View>
                  <Text style={[styles.sectionTitle, { color: colors.text }]}>7-Day Retail Sales</Text>
                  <Text style={[styles.chartSub, typography.mono, { color: colors.primary }]}>
                    {selectedDay?.label} ({selectedDay?.date}): {formatMoney(selectedDay?.amount)} ({selectedDay?.orderCount || 0} orders)
                  </Text>
                </View>
                <CreditCard size={18} color={colors.primary} />
              </View>

              <View style={styles.barsContainer}>
                {salesTrend.days.map((day, idx) => {
                  const ratio = salesTrend.maxAmount > 0 ? day.amount / salesTrend.maxAmount : 0;
                  const heightPct = day.amount > 0 ? Math.max(12, Math.round(ratio * 100)) : 4;
                  const isSelected = idx === selectedDayIdx;
                  return (
                    <TouchableOpacity
                      key={day.date}
                      onPress={() => setSelectedDayIdx(idx)}
                      style={styles.barCol}
                      activeOpacity={0.8}
                    >
                      <View style={styles.barTrack}>
                        <View
                          style={[
                            styles.barFill,
                            {
                              height: `${heightPct}%`,
                              backgroundColor: isSelected ? colors.primary : `${colors.primary}55`
                            }
                          ]}
                        />
                      </View>
                      <Text
                        style={[
                          styles.barLabel,
                          { color: isSelected ? colors.primary : colors.muted, fontWeight: isSelected ? '900' : '600' }
                        ]}
                      >
                        {day.label}
                      </Text>
                    </TouchableOpacity>
                  );
                })}
              </View>
            </View>
          </StaggeredFadeSlide>
        )}

        {/* Recent Activity */}
        <StaggeredFadeSlide index={4}>
          <View style={[styles.sectionCard, { backgroundColor: colors.surface, borderColor: colors.border }]}>
            <Text style={[styles.sectionTitle, { color: colors.text, marginBottom: 8 }]}>
              {canDoQuickSale ? 'Recent Activity' : 'Priority Inventory Alerts'}
            </Text>

            {canDoQuickSale ? (
              recentOrders.length ? (
                recentOrders.slice(0, 5).map((ord) => (
                  <TouchableOpacity
                    key={ord.id}
                    onPress={() => navigation.navigate('OrderDetail', { id: ord.id })}
                    style={[styles.activityRow, { borderTopColor: colors.borderLight }]}
                  >
                    <View style={{ flex: 1, marginRight: 8 }}>
                      <Text style={[styles.activityTitle, { color: colors.text }]} numberOfLines={1}>
                        {ord.orderNumber || `Order #${ord.id}`} • {ord.customerName}
                      </Text>
                      <Text style={[styles.activitySub, { color: colors.muted }]}>
                        {formatDate(ord.orderDate)}
                      </Text>
                    </View>
                    <View style={{ alignItems: 'flex-end', gap: 4 }}>
                      <Text style={[styles.activityAmount, typography.tabularNumber, { color: colors.text }]}>
                        {formatMoney(ord.total)}
                      </Text>
                      <StatusPill label={ord.paymentStatus || ord.status} size="sm" />
                    </View>
                  </TouchableOpacity>
                ))
              ) : (
                <Text style={[styles.emptyNotice, { color: colors.muted }]}>No recent billing activity.</Text>
              )
            ) : inventoryHealth?.lowStockAlerts?.length ? (
              inventoryHealth.lowStockAlerts.slice(0, 4).map((alert) => (
                <TouchableOpacity
                  key={alert.productId}
                  onPress={() => navigation.navigate('StockReceive')}
                  style={[styles.activityRow, { borderTopColor: colors.borderLight }]}
                >
                  <View style={{ flex: 1, marginRight: 8 }}>
                    <Text style={[styles.activityTitle, { color: colors.text }]} numberOfLines={1}>
                      {alert.productName}
                    </Text>
                    <Text style={[styles.activitySub, typography.mono, { color: colors.muted }]}>
                      SKU: {alert.sku} • Stock: {alert.stockQuantity} / Min {alert.reorderLevel}
                    </Text>
                  </View>
                  <StatusPill
                    label={`-${alert.deficit}`}
                    type={alert.urgency === 'OUT_OF_STOCK' ? 'danger' : 'warning'}
                    size="sm"
                  />
                </TouchableOpacity>
              ))
            ) : (
              <Text style={[styles.emptyNotice, { color: colors.muted }]}>All warehouse stock levels are healthy.</Text>
            )}
          </View>
        </StaggeredFadeSlide>
      </ScrollView>
    </Screen>
  );
};

const styles = StyleSheet.create({
  content: {
    padding: 14,
    paddingBottom: 32,
    gap: 12
  },
  greetingBar: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between'
  },
  eyebrow: {
    fontSize: 10,
    fontWeight: '800',
    letterSpacing: 0.7
  },
  showroomHeading: {
    fontSize: 19,
    fontWeight: '900',
    letterSpacing: -0.3,
    marginTop: 2
  },
  syncPill: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 5,
    borderWidth: 1,
    borderRadius: 999,
    paddingHorizontal: 10,
    paddingVertical: 5
  },
  syncPillText: {
    fontSize: 11,
    fontWeight: '800'
  },
  kpiGrid: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: 10
  },
  kpiCell: {
    width: '48.4%'
  },
  kpiVal: {
    fontSize: 19,
    fontWeight: '900',
    letterSpacing: -0.3,
    marginBottom: 4
  },
  sectionCard: {
    borderRadius: 12,
    borderWidth: 1,
    padding: 14
  },
  sectionTitle: {
    fontSize: 14,
    fontWeight: '900'
  },
  quickActionsRow: {
    flexDirection: 'row',
    gap: 8,
    marginTop: 10
  },
  quickActionTile: {
    flex: 1,
    borderWidth: 1,
    borderRadius: 10,
    paddingVertical: 10,
    paddingHorizontal: 6,
    alignItems: 'center',
    gap: 5
  },
  quickActionText: {
    fontSize: 11,
    fontWeight: '800'
  },
  chartHeader: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    justifyContent: 'space-between',
    marginBottom: 12
  },
  chartSub: {
    fontSize: 11,
    fontWeight: '700',
    marginTop: 2
  },
  barsContainer: {
    flexDirection: 'row',
    alignItems: 'flex-end',
    justifyContent: 'space-between',
    height: 120,
    paddingTop: 10
  },
  barCol: {
    flex: 1,
    alignItems: 'center',
    height: '100%'
  },
  barTrack: {
    flex: 1,
    width: '56%',
    justifyContent: 'flex-end',
    alignItems: 'center'
  },
  barFill: {
    width: '100%',
    borderTopLeftRadius: 6,
    borderTopRightRadius: 6,
    borderBottomLeftRadius: 2,
    borderBottomRightRadius: 2
  },
  barLabel: {
    fontSize: 10,
    marginTop: 6
  },
  activityRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingVertical: 10,
    borderTopWidth: 1
  },
  activityTitle: {
    fontSize: 13,
    fontWeight: '800'
  },
  activitySub: {
    fontSize: 11,
    marginTop: 2
  },
  activityAmount: {
    fontSize: 13,
    fontWeight: '900'
  },
  emptyNotice: {
    fontSize: 12,
    paddingVertical: 8
  }
});

export default DashboardScreen;
