import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  Alert,
  FlatList,
  Linking,
  RefreshControl,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  TouchableOpacity,
  View
} from 'react-native';
import { useFocusEffect } from '@react-navigation/native';
import { MessageCircle, Phone, Plus, Search, Users } from 'lucide-react-native';
import { getErrorMessage } from '../api/client';
import { customerService } from '../api/services';
import { ScalePressable, StaggeredFadeSlide } from '../components/AnimatedPrimitives';
import AppHeader from '../components/AppHeader';
import CreateCustomerModal from '../components/CreateCustomerModal';
import Screen from '../components/Screen';
import { EmptyView, ErrorView, LoadingView } from '../components/StateViews';
import StatusPill from '../components/StatusPill';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';
import { typography } from '../theme/tokens';
import { createLatestRequestRunner } from '../utils/latestRequest';
import { normalizeIndianWhatsAppDigits } from '../utils/quickSale';
import { canCreateListResource } from '../utils/roleAccess';

const TYPE_CHIPS = [
  { key: 'ALL', label: 'All' },
  { key: 'RETAIL', label: 'Retail' },
  { key: 'CONTRACTOR', label: 'Contractor' },
  { key: 'BUILDER', label: 'Builder' },
  { key: 'WHOLESALE', label: 'Wholesale' }
];

const CustomersScreen = ({ navigation }) => {
  const { user } = useAuth();
  const { colors } = useTheme();
  const canCreate = canCreateListResource(user?.role, 'customers');

  const [customers, setCustomers] = useState([]);
  const [query, setQuery] = useState('');
  const [typeFilter, setTypeFilter] = useState('ALL');
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState('');
  const [showAddModal, setShowAddModal] = useState(false);

  const runner = useRef(null);
  if (!runner.current) runner.current = createLatestRequestRunner();

  const loadCustomers = useCallback(async (nextQuery = '') => {
    setError('');
    await runner.current.run(() => customerService.search(nextQuery, { size: 100, sort: 'id,desc' }), {
      onSuccess: (list) => setCustomers(Array.isArray(list) ? list : []),
      onError: (err) => setError(getErrorMessage(err)),
      onFinally: () => {
        setLoading(false);
        setRefreshing(false);
      }
    });
  }, []);

  useEffect(() => {
    const timer = setTimeout(() => loadCustomers(query), query.trim() ? 300 : 0);
    const r = runner.current;
    return () => {
      clearTimeout(timer);
      r.invalidate();
    };
  }, [loadCustomers, query]);

  useFocusEffect(
    useCallback(() => {
      loadCustomers(query);
    }, [loadCustomers, query])
  );

  const visibleCustomers = useMemo(() => {
    if (typeFilter === 'ALL') return customers;
    return customers.filter((c) => String(c.customerType || '').toUpperCase() === typeFilter);
  }, [customers, typeFilter]);

  const handleCall = async (phone) => {
    if (!phone) return;
    try {
      await Linking.openURL(`tel:${phone}`);
    } catch {
      Alert.alert('Dialer Unavailable', `Could not start call to ${phone}`);
    }
  };

  const handleWhatsApp = async (customer) => {
    const digits = normalizeIndianWhatsAppDigits(customer.phoneNumber);
    if (!digits) return;
    const storeName = user?.storeName || 'Sanitaryware CRM';
    const text = encodeURIComponent(`Hello ${customer.name || ''}, greetings from ${storeName}!`);
    try {
      await Linking.openURL(`https://wa.me/${digits}?text=${text}`);
    } catch {
      Alert.alert('WhatsApp Unavailable', 'WhatsApp could not be opened on this device.');
    }
  };

  if (loading) return <LoadingView label="Loading customers..." />;
  if (error) return <ErrorView message={error} onRetry={() => loadCustomers(query)} />;

  return (
    <Screen padded={false}>
      <AppHeader
        title="Customers"
        subtitle={`${visibleCustomers.length} CRM accounts`}
        showThemeToggle
        rightAction={
          canCreate ? (
            <TouchableOpacity
              onPress={() => setShowAddModal(true)}
              style={[styles.addBtn, { backgroundColor: colors.white }]}
              accessibilityLabel="Add Customer"
            >
              <Plus size={15} color={colors.primary} />
              <Text style={[styles.addBtnText, { color: colors.primary }]}>Add</Text>
            </TouchableOpacity>
          ) : null
        }
      />

      <View style={[styles.controlsWrap, { backgroundColor: colors.surface, borderBottomColor: colors.border }]}>
        <View style={[styles.searchBox, { backgroundColor: colors.background, borderColor: colors.border }]}>
          <Search size={15} color={colors.muted} />
          <TextInput
            placeholder="Search name, company, phone, city..."
            placeholderTextColor={colors.muted}
            value={query}
            onChangeText={setQuery}
            style={[styles.searchInput, { color: colors.text }]}
            autoCapitalize="none"
          />
        </View>

        <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={styles.chipsRow}>
          {TYPE_CHIPS.map((chip) => {
            const active = typeFilter === chip.key;
            return (
              <TouchableOpacity
                key={chip.key}
                onPress={() => setTypeFilter(chip.key)}
                style={[
                  styles.chip,
                  {
                    backgroundColor: active ? colors.primarySubtle : colors.background,
                    borderColor: active ? colors.primary : colors.border
                  }
                ]}
              >
                <Text style={[styles.chipText, { color: active ? colors.primary : colors.muted }]}>
                  {chip.label}
                </Text>
              </TouchableOpacity>
            );
          })}
        </ScrollView>
      </View>

      <FlatList
        data={visibleCustomers}
        keyExtractor={(item) => String(item.id)}
        contentContainerStyle={styles.listContent}
        refreshControl={
          <RefreshControl
            refreshing={refreshing}
            onRefresh={() => {
              setRefreshing(true);
              loadCustomers(query);
            }}
          />
        }
        ListEmptyComponent={
          <EmptyView
            icon={Users}
            title="No customers found"
            message="Adjust filters or tap + Add to register a new showroom customer."
          />
        }
        renderItem={({ item, index }) => (
          <StaggeredFadeSlide index={index} delayStep={28}>
            <ScalePressable
              onPress={() => navigation.navigate('CustomerDetail', { id: item.id })}
              style={[styles.card, { backgroundColor: colors.surface, borderColor: colors.border }]}
            >
              <View style={styles.cardHeader}>
                <View style={{ flex: 1, marginRight: 8 }}>
                  <Text style={[styles.name, { color: colors.text }]} numberOfLines={1}>
                    {item.name}
                  </Text>
                  <Text style={[styles.sub, { color: colors.muted }]} numberOfLines={1}>
                    {[item.company, item.city, item.state].filter(Boolean).join(' • ') || 'Showroom Account'}
                  </Text>
                </View>
                <StatusPill label={item.customerType || 'RETAIL'} type="info" size="sm" />
              </View>

              <View style={[styles.cardFooter, { borderTopColor: colors.borderLight }]}>
                <Text style={[styles.phoneText, typography.mono, { color: colors.textSecondary }]}>
                  {item.phoneNumber || '--'}
                </Text>

                {item.phoneNumber ? (
                  <View style={styles.actionIcons}>
                    <TouchableOpacity
                      onPress={() => handleCall(item.phoneNumber)}
                      style={[styles.iconPill, { backgroundColor: colors.primarySubtle, borderColor: colors.primaryBorder }]}
                      accessibilityLabel={`Call ${item.name}`}
                    >
                      <Phone size={13} color={colors.primary} />
                      <Text style={[styles.iconPillText, { color: colors.primary }]}>Call</Text>
                    </TouchableOpacity>
                    {canCreate && (
                      <TouchableOpacity
                        onPress={() => handleWhatsApp(item)}
                        style={[styles.iconPill, { backgroundColor: colors.successBg, borderColor: colors.successBorder }]}
                        accessibilityLabel={`WhatsApp ${item.name}`}
                      >
                        <MessageCircle size={13} color={colors.success} />
                        <Text style={[styles.iconPillText, { color: colors.success }]}>WhatsApp</Text>
                      </TouchableOpacity>
                    )}
                  </View>
                ) : null}
              </View>
            </ScalePressable>
          </StaggeredFadeSlide>
        )}
      />

      {canCreate && (
        <CreateCustomerModal
          visible={showAddModal}
          onClose={() => setShowAddModal(false)}
          onSuccess={(created) => {
            setShowAddModal(false);
            loadCustomers(query);
            if (created?.id) {
              navigation.navigate('CustomerDetail', { id: created.id });
            }
          }}
        />
      )}
    </Screen>
  );
};

const styles = StyleSheet.create({
  addBtn: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 4,
    borderRadius: 8,
    paddingHorizontal: 10,
    paddingVertical: 6
  },
  addBtnText: {
    fontSize: 12,
    fontWeight: '800'
  },
  controlsWrap: {
    paddingHorizontal: 12,
    paddingVertical: 10,
    borderBottomWidth: 1,
    gap: 8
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
  chipsRow: {
    gap: 8
  },
  chip: {
    borderWidth: 1,
    borderRadius: 999,
    paddingHorizontal: 12,
    paddingVertical: 5
  },
  chipText: {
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
  cardHeader: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    justifyContent: 'space-between'
  },
  name: {
    fontSize: 15,
    fontWeight: '800'
  },
  sub: {
    fontSize: 12,
    marginTop: 2
  },
  cardFooter: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingTop: 8,
    borderTopWidth: 1
  },
  phoneText: {
    fontSize: 12,
    fontWeight: '700'
  },
  actionIcons: {
    flexDirection: 'row',
    gap: 8
  },
  iconPill: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 4,
    borderWidth: 1,
    borderRadius: 8,
    paddingHorizontal: 8,
    paddingVertical: 5
  },
  iconPillText: {
    fontSize: 11,
    fontWeight: '800'
  }
});

export default CustomersScreen;
