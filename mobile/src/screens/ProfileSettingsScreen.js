import React, { useEffect, useState } from 'react';
import {
  Alert,
  Platform,
  ScrollView,
  StyleSheet,
  Switch,
  Text,
  TouchableOpacity,
  View
} from 'react-native';
import {
  Activity,
  ArrowRight,
  CheckCircle2,
  CloudOff,
  Globe,
  Info,
  LogOut,
  Mail,
  Moon,
  Shield,
  Smartphone,
  Sun,
  User
} from 'lucide-react-native';
import { API_BASE_URL } from '../api/config';
import AppHeader from '../components/AppHeader';
import Screen from '../components/Screen';
import StatusPill from '../components/StatusPill';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';
import { colors, spacing } from '../theme/colors';
import { offlineSyncManager } from '../utils/offlineSyncManager';
import appConfig from '../../app.json';

const APP_VERSION = appConfig?.expo?.version ? `v${appConfig.expo.version}` : 'v0.1.0';

const ProfileSettingsScreen = ({ navigation }) => {
  const { user, logout } = useAuth();
  const { colors: themeColors, isDark, toggleTheme } = useTheme();
  const [pendingQueueCount, setPendingQueueCount] = useState(0);
  const [apiHealth, setApiHealth] = useState('checking');

  useEffect(() => {
    let mounted = true;
    const controller = typeof globalThis.AbortController === 'function'
      ? new globalThis.AbortController()
      : null;
    const timer = controller ? setTimeout(() => controller.abort(), 8000) : null;
    fetch(`${API_BASE_URL}/health`, controller ? { signal: controller.signal } : undefined)
      .then((res) => {
        if (mounted) setApiHealth(res.ok ? 'up' : 'down');
      })
      .catch(() => {
        if (mounted) setApiHealth('down');
      })
      .finally(() => {
        if (timer) clearTimeout(timer);
      });
    return () => {
      mounted = false;
      if (timer) clearTimeout(timer);
      if (controller) controller.abort();
    };
  }, []);

  useEffect(() => {
    let mounted = true;
    const fetchPending = async () => {
      try {
        const count = await offlineSyncManager.getPendingCount();
        if (mounted) setPendingQueueCount(count);
      } catch {
        // ignore
      }
    };
    fetchPending();
    const unsub = offlineSyncManager.subscribe(fetchPending);
    return () => {
      mounted = false;
      unsub();
    };
  }, []);

  const handleSignOut = () => {
    if (Platform.OS === 'web') {
      const confirmed = typeof window !== 'undefined'
        ? window.confirm('Are you sure you want to sign out?')
        : true;
      if (confirmed) {
        logout();
      }
      return;
    }

    Alert.alert(
      'Sign Out',
      'Are you sure you want to sign out of your account? Local cached sessions will be securely cleared.',
      [
        { text: 'Cancel', style: 'cancel' },
        { text: 'Sign Out', style: 'destructive', onPress: () => logout() }
      ]
    );
  };

  const role = user?.role || 'USER';

  return (
    <Screen padded={false}>
      <AppHeader
        title="Profile & Settings"
        subtitle="Account & System Details"
      />
      <ScrollView contentContainerStyle={styles.container}>
        {/* User Profile Card */}
        <View style={[styles.card, { backgroundColor: themeColors.surface, borderColor: themeColors.border }]}>
          <View style={styles.userCardRow}>
            <View style={[styles.avatarWrap, { backgroundColor: themeColors.primarySubtle, borderColor: themeColors.infoBorder || themeColors.border }]}>
              <User color={themeColors.primary} size={28} strokeWidth={2.2} />
            </View>
            <View style={styles.userInfo}>
              <Text style={[styles.userName, { color: themeColors.text }]}>
                {user?.fullName || user?.username || 'Authenticated User'}
              </Text>
              <View style={styles.emailRow}>
                <Mail color={themeColors.muted} size={13} />
                <Text style={[styles.userEmail, { color: themeColors.muted }]}>{user?.email || user?.username || 'No email'}</Text>
              </View>
              <View style={styles.roleWrap}>
                <StatusPill label={role} status={role} type="info" size="sm" />
              </View>
              {user?.storeName ? (
                <Text style={[styles.userEmail, { color: themeColors.primary, fontWeight: '700' }]}>
                  Active store: {user.storeName}{user.storeId ? ` (#${user.storeId})` : ''}
                </Text>
              ) : null}
            </View>
          </View>
        </View>

        {/* Appearance / Dark Mode Toggle Card */}
        <View style={[styles.card, { backgroundColor: themeColors.surface, borderColor: themeColors.border }]}>
          <View style={styles.cardHeaderRow}>
            <View style={[styles.iconWrap, { backgroundColor: themeColors.primarySubtle, borderColor: themeColors.primaryBorder }]}>
              {isDark ? (
                <Moon color={themeColors.primary} size={20} />
              ) : (
                <Sun color={themeColors.primary} size={20} />
              )}
            </View>
            <View style={styles.cardHeaderTextWrap}>
              <Text style={[styles.cardSectionTitle, { color: themeColors.text }]}>
                Swiss Ceramic Appearance
              </Text>
              <Text style={[styles.cardSectionSub, { color: themeColors.muted }]}>
                {isDark ? 'Obsidian Slate Dark Mode active' : 'Porcelain & Ceramic Light Mode active'}
              </Text>
            </View>
            <Switch
              value={isDark}
              onValueChange={toggleTheme}
              thumbColor={isDark ? themeColors.primary : '#FFFFFF'}
              trackColor={{ false: themeColors.border, true: themeColors.primarySubtle }}
              accessibilityLabel="Toggle dark theme"
            />
          </View>
        </View>

        {/* Offline Outbox & Sync Quick Link Card */}
        <TouchableOpacity
          activeOpacity={0.75}
          onPress={() => navigation.navigate('OfflineSync')}
          style={[
            styles.card,
            styles.interactiveCard,
            { backgroundColor: themeColors.surface, borderColor: themeColors.border }
          ]}
        >
          <View style={styles.cardHeaderRow}>
            <View
              style={[
                styles.iconWrap,
                { backgroundColor: themeColors.primarySubtle, borderColor: themeColors.border },
                pendingQueueCount > 0 && { backgroundColor: themeColors.warningBg || colors.warningBg, borderColor: themeColors.warningBorder || colors.warningBorder }
              ]}
            >
              <CloudOff
                color={pendingQueueCount > 0 ? (themeColors.warning || colors.warning) : themeColors.primary}
                size={20}
              />
            </View>
            <View style={styles.cardHeaderTextWrap}>
              <View style={styles.titleWithBadge}>
                <Text style={[styles.cardSectionTitle, { color: themeColors.text }]}>Offline Outbox & Sync</Text>
                {pendingQueueCount > 0 && (
                  <StatusPill label={`${pendingQueueCount} queued`} type="warning" size="sm" />
                )}
              </View>
              <Text style={[styles.cardSectionSub, { color: themeColors.muted }]}>
                {pendingQueueCount > 0
                  ? 'Pending quotations awaiting network connection'
                  : 'All offline records synchronized with server'}
              </Text>
            </View>
            <ArrowRight color={themeColors.muted} size={16} />
          </View>
        </TouchableOpacity>

        {/* API Connection & Network Status Card */}
        <View style={[styles.card, { backgroundColor: themeColors.surface, borderColor: themeColors.border }]}>
          <View style={styles.cardHeaderRow}>
            <View style={[styles.iconWrap, { backgroundColor: themeColors.primarySubtle, borderColor: themeColors.border }]}>
              <Activity color={themeColors.primary} size={20} />
            </View>
            <View style={styles.cardHeaderTextWrap}>
              <Text style={[styles.cardSectionTitle, { color: themeColors.text }]}>API Connection Status</Text>
              <Text style={[styles.cardSectionSub, { color: themeColors.muted }]}>Active REST endpoint gateway</Text>
            </View>
            <View style={[
              styles.connectedBadge,
              apiHealth === 'down' && { backgroundColor: '#FEF2F2', borderColor: '#FECACA' },
              apiHealth === 'checking' && { backgroundColor: '#F1F5F9', borderColor: '#CBD5E1' },
              apiHealth === 'up' && isDark && { backgroundColor: 'rgba(16,185,129,0.16)', borderColor: 'rgba(16,185,129,0.4)' }
            ]}>
              <CheckCircle2
                color={
                  apiHealth === 'up'
                    ? (themeColors.success || colors.success)
                    : apiHealth === 'down'
                      ? '#DC2626'
                      : themeColors.muted
                }
                size={12}
              />
              <Text style={[
                styles.connectedBadgeText,
                {
                  color: apiHealth === 'up'
                    ? (themeColors.success || colors.success)
                    : apiHealth === 'down'
                      ? '#DC2626'
                      : themeColors.muted
                }
              ]}>
                {apiHealth === 'up' ? 'UP' : apiHealth === 'down' ? 'DOWN' : 'Checking...'}
              </Text>
            </View>
          </View>

          <View style={[styles.infoRow, { borderTopColor: themeColors.borderLight, alignItems: 'flex-start' }]}>
            <Globe color={themeColors.muted} size={14} style={{ marginTop: 2 }} />
            <Text numberOfLines={1} style={[styles.infoLabel, { color: themeColors.muted }]}>Endpoint Base URL:</Text>
            <Text numberOfLines={2} style={[styles.infoValue, { color: themeColors.text }]}>
              {API_BASE_URL}
            </Text>
          </View>
        </View>

        {/* App Version & Build Information Card */}
        <View style={[styles.card, { backgroundColor: themeColors.surface, borderColor: themeColors.border }]}>
          <View style={styles.cardHeaderRow}>
            <View style={[styles.iconWrap, { backgroundColor: themeColors.primarySubtle, borderColor: themeColors.border }]}>
              <Info color={themeColors.primary} size={20} />
            </View>
            <View style={styles.cardHeaderTextWrap}>
              <Text style={[styles.cardSectionTitle, { color: themeColors.text }]}>Application Details</Text>
              <Text style={[styles.cardSectionSub, { color: themeColors.muted }]}>PravahDesk CRM Mobile Edition</Text>
            </View>
          </View>

          <View style={[styles.metaGrid, { borderTopColor: themeColors.borderLight }]}>
            <View style={styles.metaRow}>
              <Smartphone color={themeColors.muted} size={14} />
              <Text style={[styles.metaLabel, { color: themeColors.muted }]}>Platform:</Text>
              <Text style={[styles.metaValue, { color: themeColors.text }]}>{Platform.OS.toUpperCase()}</Text>
            </View>

            <View style={styles.metaRow}>
              <Shield color={themeColors.muted} size={14} />
              <Text style={[styles.metaLabel, { color: themeColors.muted }]}>Release Version:</Text>
              <StatusPill label={APP_VERSION} type="neutral" size="sm" />
            </View>

            <View style={styles.metaRow}>
              <CheckCircle2 color={themeColors.muted} size={14} />
              <Text style={[styles.metaLabel, { color: themeColors.muted }]}>Security:</Text>
              <Text style={[styles.metaValue, { color: themeColors.text }]}>JWT + Secure Storage</Text>
            </View>
          </View>
        </View>

        {/* Sign Out Button */}
        <TouchableOpacity
          activeOpacity={0.8}
          onPress={handleSignOut}
          style={[
            styles.signOutBtn,
            isDark && { backgroundColor: 'rgba(239,68,68,0.14)', borderColor: 'rgba(239,68,68,0.45)' }
          ]}
        >
          <LogOut color={themeColors.danger || colors.danger} size={16} />
          <Text style={[styles.signOutBtnText, { color: themeColors.danger || colors.danger }]}>Sign Out</Text>
        </TouchableOpacity>
      </ScrollView>
    </Screen>
  );
};

const styles = StyleSheet.create({
  container: {
    paddingBottom: spacing.xl
  },
  card: {
    backgroundColor: colors.surface,
    borderColor: colors.border,
    borderRadius: 12,
    borderWidth: 1,
    marginHorizontal: spacing.md,
    marginTop: spacing.md,
    padding: spacing.md
  },
  interactiveCard: {
    borderColor: colors.infoBorder
  },
  userCardRow: {
    alignItems: 'center',
    flexDirection: 'row'
  },
  avatarWrap: {
    alignItems: 'center',
    backgroundColor: colors.primarySubtle,
    borderColor: colors.infoBorder,
    borderWidth: 1,
    borderRadius: 28,
    height: 56,
    justifyContent: 'center',
    marginRight: spacing.md,
    width: 56
  },
  userInfo: {
    flex: 1
  },
  userName: {
    color: colors.text,
    fontSize: 17,
    fontWeight: '900'
  },
  emailRow: {
    alignItems: 'center',
    flexDirection: 'row',
    gap: 4,
    marginTop: 2
  },
  userEmail: {
    color: colors.muted,
    fontSize: 12
  },
  roleWrap: {
    marginTop: 6
  },
  cardHeaderRow: {
    alignItems: 'center',
    flexDirection: 'row'
  },
  iconWrap: {
    alignItems: 'center',
    backgroundColor: colors.primarySubtle,
    borderColor: colors.infoBorder,
    borderWidth: 1,
    borderRadius: 8,
    height: 38,
    justifyContent: 'center',
    marginRight: spacing.md,
    width: 38
  },
  iconWrapPending: {
    backgroundColor: colors.warningBg,
    borderColor: colors.warningBorder
  },
  cardHeaderTextWrap: {
    flex: 1
  },
  titleWithBadge: {
    alignItems: 'center',
    flexDirection: 'row',
    gap: 8
  },
  cardSectionTitle: {
    color: colors.text,
    fontSize: 14,
    fontWeight: '800'
  },
  cardSectionSub: {
    color: colors.muted,
    fontSize: 11,
    marginTop: 2
  },
  connectedBadge: {
    alignItems: 'center',
    backgroundColor: colors.successBg,
    borderColor: colors.successBorder,
    borderWidth: 1,
    borderRadius: 12,
    flexDirection: 'row',
    gap: 4,
    paddingHorizontal: 8,
    paddingVertical: 3
  },
  connectedBadgeText: {
    color: colors.success,
    fontSize: 11,
    fontWeight: '800'
  },
  infoRow: {
    alignItems: 'center',
    borderTopColor: colors.borderLight,
    borderTopWidth: 1,
    flexDirection: 'row',
    gap: 6,
    marginTop: spacing.md,
    paddingTop: spacing.sm
  },
  infoLabel: {
    color: colors.muted,
    fontSize: 11,
    fontWeight: '700'
  },
  infoValue: {
    color: colors.text,
    flex: 1,
    fontFamily: Platform.OS === 'ios' ? 'Courier' : 'monospace',
    fontSize: 11
  },
  metaGrid: {
    borderTopColor: colors.borderLight,
    borderTopWidth: 1,
    gap: 8,
    marginTop: spacing.md,
    paddingTop: spacing.sm
  },
  metaRow: {
    alignItems: 'center',
    flexDirection: 'row',
    justifyContent: 'space-between'
  },
  metaLabel: {
    color: colors.muted,
    fontSize: 12,
    fontWeight: '600'
  },
  metaValue: {
    color: colors.text,
    fontSize: 12,
    fontWeight: '700'
  },
  signOutBtn: {
    alignItems: 'center',
    backgroundColor: '#fef2f2',
    borderColor: '#fca5a5',
    borderRadius: 8,
    borderWidth: 1,
    flexDirection: 'row',
    gap: 6,
    justifyContent: 'center',
    marginHorizontal: spacing.md,
    marginTop: spacing.lg,
    paddingVertical: 12
  },
  signOutBtnText: {
    color: colors.danger,
    fontSize: 14,
    fontWeight: '800'
  }
});

export default ProfileSettingsScreen;
