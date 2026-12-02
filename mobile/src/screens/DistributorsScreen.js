import React, { useCallback, useEffect, useState } from 'react';
import {
  ActivityIndicator,
  Alert,
  Linking,
  RefreshControl,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  TouchableOpacity,
  View
} from 'react-native';
import AsyncStorage from '@react-native-async-storage/async-storage';
import {
  AlertTriangle,
  FileText,
  PackageCheck,
  Phone,
  Plus,
  Receipt,
  Search,
  Truck
} from 'lucide-react-native';
import { getErrorMessage } from '../api/client';
import { distributorService, purchaseOrderService } from '../api/services';
import { AnimatedBottomSheet, ScalePressable, StaggeredFadeSlide } from '../components/AnimatedPrimitives';
import AppHeader from '../components/AppHeader';
import DistributorInvoiceModal, { DIST_INVOICE_HISTORY_KEY } from '../components/DistributorInvoiceModal';
import FormErrorBanner from '../components/FormErrorBanner';
import Screen from '../components/Screen';
import { EmptyView, ErrorView, LoadingView } from '../components/StateViews';
import StatusPill from '../components/StatusPill';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';
import { typography } from '../theme/tokens';
import { formatDate, formatMoney } from '../utils/formatters';
import { canAddDistributorInvoice, canViewFinancialReports } from '../utils/roleAccess';

const TABS = [
  { key: 'DIRECTORY', label: 'Distributors', icon: Truck },
  { key: 'POS', label: 'Purchase Orders', icon: Receipt },
  { key: 'INVOICES', label: 'Dist. Invoices', icon: FileText }
];

const DistributorsScreen = ({ navigation }) => {
  const { user } = useAuth();
  const { colors } = useTheme();
  const isExecutive = canViewFinancialReports(user?.role);
  const canRecordInvoice = canAddDistributorInvoice(user?.role);

  const [activeTab, setActiveTab] = useState(isExecutive ? 'DIRECTORY' : 'INVOICES');
  const [distributors, setDistributors] = useState([]);
  const [purchaseOrders, setPurchaseOrders] = useState([]);
  const [invoiceHistory, setInvoiceHistory] = useState([]);
  const [search, setSearch] = useState('');
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [receivingPoId, setReceivingPoId] = useState(null);
  const [error, setError] = useState('');

  const [showInvoiceModal, setShowInvoiceModal] = useState(false);
  const [showAddDistModal, setShowAddDistModal] = useState(false);
  const [distForm, setDistForm] = useState({ name: '', contactPerson: '', phoneNumber: '', city: '', gstNumber: '' });
  const [savingDist, setSavingDist] = useState(false);
  const [distError, setDistError] = useState('');

  const loadData = useCallback(async () => {
    try {
      setError('');
      const [dists, pos, rawHistory] = await Promise.all([
        isExecutive ? distributorService.getAll({ size: 100 }) : Promise.resolve([]),
        isExecutive ? purchaseOrderService.getAll({ size: 50, sort: 'id,desc' }) : Promise.resolve([]),
        AsyncStorage.getItem(DIST_INVOICE_HISTORY_KEY)
      ]);
      setDistributors(Array.isArray(dists) ? dists : []);
      setPurchaseOrders(Array.isArray(pos) ? pos : []);
      setInvoiceHistory(rawHistory ? JSON.parse(rawHistory) : []);
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, [isExecutive]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const handleReceivePo = async (po) => {
    try {
      setReceivingPoId(po.id);
      await purchaseOrderService.receive(po.id);
      Alert.alert('PO Received', `Inventory incremented from ${po.poNumber || `PO #${po.id}`}.`);
      await loadData();
    } catch (err) {
      Alert.alert('Receive Failed', getErrorMessage(err));
    } finally {
      setReceivingPoId(null);
    }
  };

  const handleCreateDistributor = async () => {
    if (!distForm.name.trim() || !distForm.phoneNumber.trim()) {
      setDistError('Distributor name and phone number are required.');
      return;
    }
    try {
      setSavingDist(true);
      setDistError('');
      await distributorService.create({
        name: distForm.name.trim(),
        contactPerson: distForm.contactPerson.trim() || undefined,
        phoneNumber: distForm.phoneNumber.trim(),
        city: distForm.city.trim() || undefined,
        gstNumber: distForm.gstNumber.trim() ? distForm.gstNumber.trim().toUpperCase() : undefined,
        isActive: true
      });
      setShowAddDistModal(false);
      setDistForm({ name: '', contactPerson: '', phoneNumber: '', city: '', gstNumber: '' });
      await loadData();
    } catch (err) {
      setDistError(getErrorMessage(err));
    } finally {
      setSavingDist(false);
    }
  };

  if (!isExecutive && !canRecordInvoice) {
    return (
      <Screen padded={false}>
        <AppHeader title="Distributors" onBack={() => navigation?.goBack()} />
        <EmptyView
          icon={AlertTriangle}
          title="Access Restricted"
          message="Distributor management is restricted to ADMIN, MANAGER, and WAREHOUSE roles."
        />
      </Screen>
    );
  }

  const visibleTabs = isExecutive ? TABS : TABS.filter((t) => t.key === 'INVOICES');
  const q = search.trim().toLowerCase();
  const filteredDists = distributors.filter(
    (d) =>
      !q ||
      String(d.name || '').toLowerCase().includes(q) ||
      String(d.city || '').toLowerCase().includes(q)
  );

  return (
    <Screen padded={false}>
      <AppHeader
        title="Distributors Hub"
        subtitle="Suppliers, Purchase Orders & Invoices"
        onBack={() => navigation?.goBack()}
        rightAction={
          canRecordInvoice ? (
            <TouchableOpacity
              onPress={() => (activeTab === 'DIRECTORY' && isExecutive ? setShowAddDistModal(true) : setShowInvoiceModal(true))}
              style={[styles.headerBtn, { backgroundColor: colors.white }]}
            >
              <Plus size={14} color={colors.primary} />
              <Text style={[styles.headerBtnText, { color: colors.primary }]}>
                {activeTab === 'DIRECTORY' && isExecutive ? 'Distributor' : 'Dist. Invoice'}
              </Text>
            </TouchableOpacity>
          ) : null
        }
      />

      <View style={[styles.tabsRow, { backgroundColor: colors.surface, borderBottomColor: colors.border }]}>
        {visibleTabs.map((tab) => {
          const Icon = tab.icon;
          const active = activeTab === tab.key;
          return (
            <TouchableOpacity
              key={tab.key}
              onPress={() => setActiveTab(tab.key)}
              style={[styles.tabBtn, active && { borderBottomColor: colors.primary }]}
            >
              <Icon size={14} color={active ? colors.primary : colors.muted} />
              <Text style={[styles.tabText, { color: active ? colors.primary : colors.muted }]}>
                {tab.label}
              </Text>
            </TouchableOpacity>
          );
        })}
      </View>

      {loading ? (
        <LoadingView label="Loading distributor hub..." />
      ) : error ? (
        <ErrorView message={error} onRetry={loadData} />
      ) : (
        <ScrollView
          contentContainerStyle={styles.content}
          refreshControl={
            <RefreshControl
              refreshing={refreshing}
              onRefresh={() => {
                setRefreshing(true);
                loadData();
              }}
            />
          }
        >
          {activeTab === 'DIRECTORY' && (
            <>
              <View style={[styles.searchBox, { backgroundColor: colors.surface, borderColor: colors.border }]}>
                <Search size={15} color={colors.muted} />
                <TextInput
                  placeholder="Filter distributors by name or city..."
                  placeholderTextColor={colors.muted}
                  value={search}
                  onChangeText={setSearch}
                  style={[styles.searchInput, { color: colors.text }]}
                />
              </View>

              {filteredDists.length === 0 ? (
                <EmptyView title="No distributors found" message="Add a supplier to track purchases and stock-in." />
              ) : (
                filteredDists.map((dist, idx) => (
                  <StaggeredFadeSlide key={dist.id} index={idx} delayStep={30}>
                    <View style={[styles.card, { backgroundColor: colors.surface, borderColor: colors.border }]}>
                      <View style={styles.cardTop}>
                        <View style={{ flex: 1 }}>
                          <Text style={[styles.cardTitle, { color: colors.text }]}>{dist.name}</Text>
                          <Text style={[styles.cardSub, { color: colors.muted }]}>
                            {[dist.contactPerson, dist.city, dist.state].filter(Boolean).join(' • ') || 'Verified Supplier'}
                          </Text>
                        </View>
                        <StatusPill label={dist.isActive === false ? 'Inactive' : 'Active'} size="sm" />
                      </View>
                      <View style={[styles.cardBottom, { borderTopColor: colors.borderLight }]}>
                        <Text style={[styles.balanceText, typography.tabularNumber, { color: colors.warning }]}>
                          Payable: {formatMoney(dist.outstandingBalance)}
                        </Text>
                        {dist.phoneNumber ? (
                          <TouchableOpacity
                            onPress={() => Linking.openURL(`tel:${dist.phoneNumber}`).catch(() => {})}
                            style={[styles.callBtn, { borderColor: colors.primaryBorder, backgroundColor: colors.primarySubtle }]}
                          >
                            <Phone size={12} color={colors.primary} />
                            <Text style={[styles.callText, { color: colors.primary }]}>{dist.phoneNumber}</Text>
                          </TouchableOpacity>
                        ) : null}
                      </View>
                    </View>
                  </StaggeredFadeSlide>
                ))
              )}
            </>
          )}

          {activeTab === 'POS' && (
            <>
              {purchaseOrders.length === 0 ? (
                <EmptyView title="No purchase orders" message="Purchase orders created with suppliers appear here." />
              ) : (
                purchaseOrders.map((po, idx) => {
                  const canReceive = !['RECEIVED', 'CANCELLED'].includes(String(po.status || '').toUpperCase());
                  return (
                    <StaggeredFadeSlide key={po.id} index={idx} delayStep={30}>
                      <View style={[styles.card, { backgroundColor: colors.surface, borderColor: colors.border }]}>
                        <View style={styles.cardTop}>
                          <View style={{ flex: 1 }}>
                            <Text style={[styles.cardTitle, typography.mono, { color: colors.text }]}>
                              {po.poNumber || `PO #${po.id}`}
                            </Text>
                            <Text style={[styles.cardSub, { color: colors.muted }]}>
                              {po.distributorName} • {formatDate(po.orderDate)}
                            </Text>
                          </View>
                          <StatusPill label={po.status} size="sm" />
                        </View>
                        <View style={[styles.cardBottom, { borderTopColor: colors.borderLight }]}>
                          <Text style={[styles.balanceText, typography.tabularNumber, { color: colors.text }]}>
                            Total: {formatMoney(po.total)}
                          </Text>
                          {canReceive && (
                            <ScalePressable
                              onPress={() => handleReceivePo(po)}
                              disabled={receivingPoId === po.id}
                              style={[styles.receiveBtn, { backgroundColor: colors.primary }]}
                            >
                              {receivingPoId === po.id ? (
                                <ActivityIndicator size="small" color="#FFFFFF" />
                              ) : (
                                <>
                                  <PackageCheck size={13} color="#FFFFFF" />
                                  <Text style={styles.receiveBtnText}>Receive Stock</Text>
                                </>
                              )}
                            </ScalePressable>
                          )}
                        </View>
                      </View>
                    </StaggeredFadeSlide>
                  );
                })
              )}
            </>
          )}

          {activeTab === 'INVOICES' && (
            <>
              {canRecordInvoice && (
                <ScalePressable
                  onPress={() => setShowInvoiceModal(true)}
                  style={[styles.recordBanner, { backgroundColor: colors.primarySubtle, borderColor: colors.primaryBorder }]}
                >
                  <Truck size={18} color={colors.primary} />
                  <View style={{ flex: 1 }}>
                    <Text style={[styles.recordTitle, { color: colors.primary }]}>Record Distributor Invoice Stock-In</Text>
                    <Text style={[styles.recordSub, { color: colors.muted }]}>
                      Increment inventory directly from supplier bill line items
                    </Text>
                  </View>
                  <Plus size={18} color={colors.primary} />
                </ScalePressable>
              )}

              {invoiceHistory.length === 0 ? (
                <EmptyView
                  title="No distributor invoices recorded"
                  message="Tap above or use Add Dist. Invoice on Products to record stock arrivals."
                />
              ) : (
                invoiceHistory.map((inv, idx) => (
                  <StaggeredFadeSlide key={inv.id} index={idx} delayStep={30}>
                    <View style={[styles.card, { backgroundColor: colors.surface, borderColor: colors.border }]}>
                      <View style={styles.cardTop}>
                        <View style={{ flex: 1 }}>
                          <Text style={[styles.cardTitle, typography.mono, { color: colors.text }]}>
                            {inv.invoiceNumber}
                          </Text>
                          <Text style={[styles.cardSub, { color: colors.muted }]}>
                            {inv.distributorName} • {inv.receivedDate}
                          </Text>
                        </View>
                        <StatusPill label={`+${inv.totalUnits} units`} type="success" size="sm" />
                      </View>
                      <View style={[styles.cardBottom, { borderTopColor: colors.borderLight }]}>
                        <Text style={[styles.cardSub, { color: colors.muted }]}>
                          {inv.lineCount} SKUs • By {inv.receivedBy}
                        </Text>
                        <Text style={[styles.balanceText, typography.tabularNumber, { color: colors.primary }]}>
                          {formatMoney(inv.totalAmount)}
                        </Text>
                      </View>
                    </View>
                  </StaggeredFadeSlide>
                ))
              )}
            </>
          )}
        </ScrollView>
      )}

      <DistributorInvoiceModal
        visible={showInvoiceModal}
        onClose={() => setShowInvoiceModal(false)}
        onSuccess={() => loadData()}
      />

      <AnimatedBottomSheet visible={showAddDistModal} onClose={() => setShowAddDistModal(false)} maxHeight="82%">
        <View style={[styles.modalHead, { borderBottomColor: colors.border }]}>
          <Text style={[styles.cardTitle, { color: colors.text }]}>New Distributor</Text>
        </View>
        <ScrollView contentContainerStyle={{ padding: 16, gap: 10 }}>
          <FormErrorBanner message={distError} />
          <TextInput
            placeholder="Distributor Company Name *"
            placeholderTextColor={colors.muted}
            value={distForm.name}
            onChangeText={(name) => setDistForm((f) => ({ ...f, name }))}
            style={[styles.input, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
          />
          <TextInput
            placeholder="Contact Person"
            placeholderTextColor={colors.muted}
            value={distForm.contactPerson}
            onChangeText={(contactPerson) => setDistForm((f) => ({ ...f, contactPerson }))}
            style={[styles.input, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
          />
          <TextInput
            placeholder="Phone Number *"
            placeholderTextColor={colors.muted}
            keyboardType="phone-pad"
            value={distForm.phoneNumber}
            onChangeText={(phoneNumber) => setDistForm((f) => ({ ...f, phoneNumber }))}
            style={[styles.input, typography.mono, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
          />
          <TextInput
            placeholder="City"
            placeholderTextColor={colors.muted}
            value={distForm.city}
            onChangeText={(city) => setDistForm((f) => ({ ...f, city }))}
            style={[styles.input, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
          />
          <TextInput
            placeholder="GSTIN (Optional)"
            placeholderTextColor={colors.muted}
            autoCapitalize="characters"
            value={distForm.gstNumber}
            onChangeText={(gstNumber) => setDistForm((f) => ({ ...f, gstNumber }))}
            style={[styles.input, typography.mono, { borderColor: colors.border, backgroundColor: colors.background, color: colors.text }]}
          />
          <ScalePressable
            onPress={handleCreateDistributor}
            disabled={savingDist}
            style={[styles.saveBtn, { backgroundColor: colors.primary }]}
          >
            {savingDist ? (
              <ActivityIndicator size="small" color="#FFFFFF" />
            ) : (
              <Text style={styles.saveBtnText}>Save Distributor</Text>
            )}
          </ScalePressable>
        </ScrollView>
      </AnimatedBottomSheet>
    </Screen>
  );
};

const styles = StyleSheet.create({
  headerBtn: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 4,
    borderRadius: 8,
    paddingHorizontal: 10,
    paddingVertical: 6
  },
  headerBtnText: {
    fontSize: 12,
    fontWeight: '800'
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
    gap: 5,
    paddingVertical: 11,
    borderBottomWidth: 2,
    borderBottomColor: 'transparent'
  },
  tabText: {
    fontSize: 12,
    fontWeight: '800'
  },
  content: {
    padding: 12,
    paddingBottom: 28,
    gap: 10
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
  card: {
    borderWidth: 1,
    borderRadius: 12,
    padding: 12,
    gap: 10
  },
  cardTop: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    justifyContent: 'space-between',
    gap: 8
  },
  cardTitle: {
    fontSize: 15,
    fontWeight: '800'
  },
  cardSub: {
    fontSize: 12,
    marginTop: 2
  },
  cardBottom: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingTop: 8,
    borderTopWidth: 1
  },
  balanceText: {
    fontSize: 13,
    fontWeight: '800'
  },
  callBtn: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 5,
    borderWidth: 1,
    borderRadius: 8,
    paddingHorizontal: 8,
    paddingVertical: 4
  },
  callText: {
    fontSize: 11,
    fontWeight: '700'
  },
  receiveBtn: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 5,
    borderRadius: 8,
    paddingHorizontal: 10,
    paddingVertical: 6
  },
  receiveBtnText: {
    color: '#FFFFFF',
    fontSize: 12,
    fontWeight: '800'
  },
  recordBanner: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
    borderWidth: 1,
    borderRadius: 12,
    padding: 12
  },
  recordTitle: {
    fontSize: 13,
    fontWeight: '900'
  },
  recordSub: {
    fontSize: 11,
    marginTop: 1
  },
  modalHead: {
    padding: 14,
    borderBottomWidth: 1
  },
  input: {
    borderWidth: 1,
    borderRadius: 8,
    paddingHorizontal: 10,
    paddingVertical: 9,
    fontSize: 13
  },
  saveBtn: {
    marginTop: 6,
    borderRadius: 10,
    paddingVertical: 13,
    alignItems: 'center'
  },
  saveBtnText: {
    color: '#FFFFFF',
    fontSize: 14,
    fontWeight: '900'
  }
});

export default DistributorsScreen;
