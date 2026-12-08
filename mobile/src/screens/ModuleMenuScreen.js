import React, { useEffect, useState } from 'react';
import { ScrollView, StyleSheet, Text, View } from 'react-native';
import {
  BarChart3,
  Bell,
  Boxes,
  ChevronRight,
  CloudOff,
  CreditCard,
  FileText,
  FolderTree,
  ReceiptIndianRupee,
  Settings,
  ShoppingCart,
  Tags,
  Truck,
  UserCheck,
  Zap
} from 'lucide-react-native';
import { ScalePressable, StaggeredFadeSlide } from '../components/AnimatedPrimitives';
import AppHeader from '../components/AppHeader';
import Screen from '../components/Screen';
import StatusPill from '../components/StatusPill';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';
import { offlineSyncManager } from '../utils/offlineSyncManager';

const SECTIONS = [
  {
    title: 'Sales & Billing',
    items: [
      {
        key: 'quickSale',
        title: 'Quick Sale POS',
        subtitle: 'Counter GST billing & WhatsApp receipts',
        icon: Zap,
        isTab: true,
        screen: 'QuickSale',
        roles: ['SUPER_ADMIN', 'ADMIN', 'MANAGER', 'SALES']
      },
      {
        key: 'orders',
        resource: 'orders',
        title: 'Orders & Fulfillment',
        subtitle: 'Strict state tracking & GST tax invoices',
        icon: ShoppingCart,
        roles: ['SUPER_ADMIN', 'ADMIN', 'MANAGER', 'SALES', 'WAREHOUSE']
      },
      {
        key: 'quotations',
        resource: 'quotations',
        title: 'Quotations & BOQ Scanner',
        subtitle: 'Estimates, OCR contractor note matching',
        icon: FileText,
        roles: ['SUPER_ADMIN', 'ADMIN', 'MANAGER', 'SALES']
      },
      {
        key: 'paymentLedger',
        title: 'Payment Ledger',
        subtitle: 'Collections, UTR receipts & aging buckets',
        icon: CreditCard,
        isDirectScreen: true,
        screen: 'PaymentLedger',
        roles: ['SUPER_ADMIN', 'ADMIN', 'MANAGER', 'SALES']
      }
    ]
  },
  {
    title: 'Supply Chain & Catalog',
    items: [
      {
        key: 'distributors',
        title: 'Distributors & Invoices',
        subtitle: 'Supplier directory, POs & stock-in invoices',
        icon: Truck,
        isDirectScreen: true,
        screen: 'Distributors',
        roles: ['SUPER_ADMIN', 'ADMIN', 'MANAGER', 'WAREHOUSE']
      },
      {
        key: 'stockReceive',
        title: 'Stock Receiving',
        subtitle: 'Warehouse PO receiving & manual adjustments',
        icon: Boxes,
        isDirectScreen: true,
        screen: 'StockReceive',
        roles: ['SUPER_ADMIN', 'ADMIN', 'MANAGER', 'WAREHOUSE']
      },
      {
        key: 'brands',
        resource: 'brands',
        title: 'Brands & PDF Catalogs',
        subtitle: 'Showroom brand portfolio & pricelists',
        icon: Tags,
        roles: ['SUPER_ADMIN', 'ADMIN', 'MANAGER', 'SALES']
      },
      {
        key: 'categories',
        resource: 'categories',
        title: 'Categories',
        subtitle: 'Product taxonomy & tree',
        icon: FolderTree,
        roles: ['SUPER_ADMIN', 'ADMIN', 'MANAGER', 'SALES']
      },
      {
        key: 'distributorPayments',
        resource: 'distributorPayments',
        title: 'Distributor Payments',
        subtitle: 'Settlements made to suppliers',
        icon: ReceiptIndianRupee,
        roles: ['SUPER_ADMIN', 'ADMIN', 'MANAGER']
      }
    ]
  },
  {
    title: 'Analytics, Sync & System',
    items: [
      {
        key: 'reports',
        title: 'Reports & Analytics',
        subtitle: 'GST summary, aging, dead stock & brand margins',
        icon: BarChart3,
        isDirectScreen: true,
        screen: 'Reports',
        roles: ['SUPER_ADMIN', 'ADMIN', 'MANAGER']
      },
      {
        key: 'offlineSync',
        title: 'Offline Outbox & Sync',
        subtitle: 'Manage queued drafts & cached catalog',
        icon: CloudOff,
        isDirectScreen: true,
        screen: 'OfflineSync',
        roles: ['SUPER_ADMIN', 'ADMIN', 'MANAGER', 'SALES']
      },
      {
        key: 'notifications',
        title: 'Notifications & Alerts',
        subtitle: 'Dispatch logs & manual reminder triggers',
        icon: Bell,
        isDirectScreen: true,
        screen: 'Notifications',
        roles: ['SUPER_ADMIN', 'ADMIN', 'MANAGER']
      },
      {
        key: 'settings',
        resource: 'settings',
        title: 'Company Settings',
        subtitle: 'Showroom profile & tax configuration',
        icon: Settings,
        roles: ['SUPER_ADMIN', 'ADMIN', 'MANAGER']
      },
      {
        key: 'profileSettings',
        title: 'Profile, Theme & Role Info',
        subtitle: 'Dark mode switch, API status & sign out',
        icon: UserCheck,
        isDirectScreen: true,
        screen: 'ProfileSettings',
        roles: ['SUPER_ADMIN', 'ADMIN', 'MANAGER', 'SALES', 'WAREHOUSE']
      }
    ]
  }
];

const ModuleMenuScreen = ({ navigation }) => {
  const { user } = useAuth();
  const { colors } = useTheme();
  const [pendingCount, setPendingCount] = useState(0);

  useEffect(() => {
    const updateCount = async () => {
      try {
        setPendingCount(await offlineSyncManager.getPendingCount());
      } catch {
        // ignore
      }
    };
    updateCount();
    const unsub = offlineSyncManager.subscribe(updateCount);
    return () => unsub();
  }, []);

  const visibleSections = SECTIONS.map((sec) => ({
    ...sec,
    items: sec.items.filter((item) => !item.roles || item.roles.includes(user?.role))
  })).filter((sec) => sec.items.length > 0);

  const handleOpenItem = (item) => {
    if (item.isTab) {
      navigation.navigate('Main', { screen: item.screen });
    } else if (item.isDirectScreen) {
      navigation.navigate(item.screen);
    } else {
      navigation.navigate('ModuleList', { resource: item.resource });
    }
  };

  return (
    <Screen padded={false}>
      <AppHeader
        title="More & Operations"
        subtitle="PravahDesk CRM Modules"
        brandLogo
        showThemeToggle
      />
      <ScrollView contentContainerStyle={styles.list} showsVerticalScrollIndicator={false}>
        {visibleSections.map((section, secIdx) => (
          <StaggeredFadeSlide key={section.title} index={secIdx}>
            <Text style={[styles.sectionHeader, { color: colors.muted }]}>{section.title}</Text>
            <View style={styles.sectionGroup}>
              {section.items.map((item) => {
                const Icon = item.icon;
                const isOfflineItem = item.key === 'offlineSync';
                return (
                  <ScalePressable
                    key={item.key}
                    onPress={() => handleOpenItem(item)}
                    style={[styles.card, { backgroundColor: colors.surface, borderColor: colors.border }]}
                  >
                    <View
                      style={[
                        styles.iconWrap,
                        {
                          backgroundColor: isOfflineItem && pendingCount > 0 ? colors.warningBg : colors.primarySubtle,
                          borderColor: isOfflineItem && pendingCount > 0 ? colors.warningBorder : colors.primaryBorder
                        }
                      ]}
                    >
                      <Icon
                        color={isOfflineItem && pendingCount > 0 ? colors.warning : colors.primary}
                        size={19}
                        strokeWidth={2.2}
                      />
                    </View>
                    <View style={styles.textWrap}>
                      <View style={styles.titleRow}>
                        <Text style={[styles.cardTitle, { color: colors.text }]}>{item.title}</Text>
                        {isOfflineItem && pendingCount > 0 && (
                          <StatusPill label={`${pendingCount} queued`} type="warning" size="sm" />
                        )}
                      </View>
                      <Text style={[styles.cardSubtitle, { color: colors.muted }]}>{item.subtitle}</Text>
                    </View>
                    <ChevronRight size={17} color={colors.muted} />
                  </ScalePressable>
                );
              })}
            </View>
          </StaggeredFadeSlide>
        ))}
      </ScrollView>
    </Screen>
  );
};

const styles = StyleSheet.create({
  list: {
    padding: 14,
    paddingBottom: 32
  },
  sectionHeader: {
    fontSize: 11,
    fontWeight: '800',
    letterSpacing: 0.6,
    textTransform: 'uppercase',
    marginBottom: 8,
    marginTop: 6
  },
  sectionGroup: {
    gap: 8,
    marginBottom: 14
  },
  card: {
    alignItems: 'center',
    borderRadius: 12,
    borderWidth: 1,
    flexDirection: 'row',
    gap: 12,
    padding: 12
  },
  iconWrap: {
    alignItems: 'center',
    borderWidth: 1,
    borderRadius: 9,
    height: 40,
    justifyContent: 'center',
    width: 40
  },
  textWrap: {
    flex: 1
  },
  titleRow: {
    alignItems: 'center',
    flexDirection: 'row',
    justifyContent: 'space-between',
    gap: 8
  },
  cardTitle: {
    fontSize: 14,
    fontWeight: '800'
  },
  cardSubtitle: {
    fontSize: 11,
    marginTop: 2
  }
});

export default ModuleMenuScreen;
