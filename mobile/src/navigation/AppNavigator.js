import React, { useEffect, useState } from 'react';
import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';
import { createBottomTabNavigator } from '@react-navigation/bottom-tabs';
import { createNativeStackNavigator } from '@react-navigation/native-stack';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import {
  Home,
  LayoutGrid,
  Package,
  Users,
  Zap
} from 'lucide-react-native';
import BrandDetailScreen from '../screens/BrandDetailScreen';
import CustomerDetailScreen from '../screens/CustomerDetailScreen';
import CustomerFormScreen from '../screens/CustomerFormScreen';
import CustomersScreen from '../screens/CustomersScreen';
import DashboardScreen from '../screens/DashboardScreen';
import DistributorsScreen from '../screens/DistributorsScreen';
import ListScreen from '../screens/ListScreen';
import LoginScreen from '../screens/LoginScreen';
import ModuleMenuScreen from '../screens/ModuleMenuScreen';
import NotificationsScreen from '../screens/NotificationsScreen';
import OfflineSyncScreen from '../screens/OfflineSyncScreen';
import OrderDetailScreen from '../screens/OrderDetailScreen';
import OrderFormScreen from '../screens/OrderFormScreen';
import PaymentFormScreen from '../screens/PaymentFormScreen';
import PaymentLedgerScreen from '../screens/PaymentLedgerScreen';
import ProductDetailScreen from '../screens/ProductDetailScreen';
import ProductPickerScreen from '../screens/ProductPickerScreen';
import ProductsScreen from '../screens/ProductsScreen';
import ProfileSettingsScreen from '../screens/ProfileSettingsScreen';
import QuickSaleScreen from '../screens/QuickSaleScreen';
import QuotationDetailScreen from '../screens/QuotationDetailScreen';
import QuotationFormScreen from '../screens/QuotationFormScreen';
import ReportsScreen from '../screens/ReportsScreen';
import StockReceiveScreen from '../screens/StockReceiveScreen';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';
import { quickSaleCart } from '../utils/quickSale';
import { canAccessQuickSale, canCreateListResource } from '../utils/roleAccess';

const Stack = createNativeStackNavigator();
const Tab = createBottomTabNavigator();
const MoreStack = createNativeStackNavigator();

const tabIcon = (Icon) =>
  function IconRenderer({ color, size }) {
    return <Icon color={color} size={size} />;
  };

const QuickSaleTabIcon = ({ focused, cartCount, colors }) => (
  <View
    style={[
      styles.quickSalePill,
      {
        backgroundColor: focused ? colors.primaryDark : colors.primary,
        borderColor: colors.primarySubtle
      }
    ]}
  >
    <Zap color="#FFFFFF" size={18} strokeWidth={2.4} />
    {cartCount > 0 ? (
      <View style={[styles.badge, { backgroundColor: colors.danger }]}>
        <Text style={styles.badgeText}>{cartCount > 99 ? '99+' : cartCount}</Text>
      </View>
    ) : null}
  </View>
);

const MainTabs = () => {
  const { user } = useAuth();
  const { colors } = useTheme();
  const insets = useSafeAreaInsets();
  const showQuickSaleTab = canAccessQuickSale(user?.role);
  const showCustomersTab = canCreateListResource(user?.role, 'customers');
  const [cartCount, setCartCount] = useState(() => quickSaleCart.getItemCount());

  useEffect(() => {
    const update = () => setCartCount(quickSaleCart.getItemCount());
    const unsub = quickSaleCart.subscribe(update);
    return () => unsub();
  }, []);

  return (
    <Tab.Navigator
      screenOptions={{
        headerShown: false,
        tabBarActiveTintColor: colors.primary,
        tabBarInactiveTintColor: colors.muted,
        tabBarStyle: [
          styles.tabBar,
          {
            backgroundColor: colors.tabBarBg,
            borderTopColor: colors.tabBarBorder,
            height: 66 + insets.bottom,
            paddingBottom: 8 + insets.bottom
          }
        ],
        tabBarLabelStyle: styles.tabLabel
      }}
    >
      <Tab.Screen
        name="Home"
        component={DashboardScreen}
        options={{ tabBarLabel: 'Home', tabBarIcon: tabIcon(Home) }}
      />
      {showQuickSaleTab ? (
        <Tab.Screen
          name="QuickSale"
          component={QuickSaleScreen}
          options={{
            tabBarLabel: 'Quick Sale',
            tabBarIcon: ({ focused }) => (
              <QuickSaleTabIcon focused={focused} cartCount={cartCount} colors={colors} />
            )
          }}
        />
      ) : null}
      <Tab.Screen
        name="Products"
        component={ProductsScreen}
        options={{ tabBarLabel: 'Products', tabBarIcon: tabIcon(Package) }}
      />
      {showCustomersTab ? (
        <Tab.Screen
          name="Customers"
          component={CustomersScreen}
          options={{ tabBarLabel: 'Customers', tabBarIcon: tabIcon(Users) }}
        />
      ) : null}
      <Tab.Screen
        name="More"
        component={MoreNavigator}
        options={{ tabBarLabel: 'More', tabBarIcon: tabIcon(LayoutGrid) }}
        listeners={({ navigation }) => ({
          tabPress: () => {
            navigation.navigate('More', { screen: 'MoreMenu' });
          }
        })}
      />
    </Tab.Navigator>
  );
};

const MoreNavigator = () => {
  const { colors } = useTheme();
  return (
    <MoreStack.Navigator
      screenOptions={{
        headerStyle: { backgroundColor: colors.primary },
        headerTintColor: colors.white,
        headerTitleStyle: { fontWeight: '900', color: colors.white }
      }}
    >
      <MoreStack.Screen name="MoreMenu" component={ModuleMenuScreen} options={{ headerShown: false }} />
      <MoreStack.Screen name="ModuleList" component={ListScreen} options={{ headerShown: false }} />
      <MoreStack.Screen name="Distributors" component={DistributorsScreen} options={{ headerShown: false }} />
      <MoreStack.Screen name="Notifications" component={NotificationsScreen} options={{ headerShown: false }} />
      <MoreStack.Screen name="Reports" component={ReportsScreen} options={{ headerShown: false }} />
      <MoreStack.Screen name="StockReceive" component={StockReceiveScreen} options={{ headerShown: false }} />
      <MoreStack.Screen name="PaymentLedger" component={PaymentLedgerScreen} options={{ headerShown: false }} />
      <MoreStack.Screen name="ProfileSettings" component={ProfileSettingsScreen} options={{ headerShown: false }} />
      <MoreStack.Screen name="OfflineSync" component={OfflineSyncScreen} options={{ headerShown: false }} />
    </MoreStack.Navigator>
  );
};

const AppNavigator = () => {
  const { bootstrapping, isAuthenticated } = useAuth();
  const { colors } = useTheme();

  if (bootstrapping) {
    return (
      <View style={[styles.loading, { backgroundColor: colors.background }]}>
        <ActivityIndicator color={colors.primary} size="large" />
      </View>
    );
  }

  return (
    <Stack.Navigator screenOptions={{ headerShown: false }}>
      {isAuthenticated ? (
        <>
          <Stack.Screen name="Main" component={MainTabs} />
          <Stack.Screen name="CustomerDetail" component={CustomerDetailScreen} />
          <Stack.Screen name="CustomerForm" component={CustomerFormScreen} />
          <Stack.Screen name="BrandDetail" component={BrandDetailScreen} />
          <Stack.Screen name="QuotationForm" component={QuotationFormScreen} />
          <Stack.Screen name="OrderForm" component={OrderFormScreen} />
          <Stack.Screen name="Notifications" component={NotificationsScreen} />
          <Stack.Screen name="Reports" component={ReportsScreen} />
          <Stack.Screen name="Distributors" component={DistributorsScreen} />
          <Stack.Screen name="ProductPicker" component={ProductPickerScreen} />
          <Stack.Screen name="QuotationDetail" component={QuotationDetailScreen} />
          <Stack.Screen name="ProductDetail" component={ProductDetailScreen} />
          <Stack.Screen name="OrderDetail" component={OrderDetailScreen} />
          <Stack.Screen name="PaymentForm" component={PaymentFormScreen} />
          <Stack.Screen name="StockReceive" component={StockReceiveScreen} />
          <Stack.Screen name="PaymentLedger" component={PaymentLedgerScreen} />
          <Stack.Screen name="ProfileSettings" component={ProfileSettingsScreen} />
          <Stack.Screen name="OfflineSync" component={OfflineSyncScreen} />
        </>
      ) : (
        <Stack.Screen name="Login" component={LoginScreen} />
      )}
    </Stack.Navigator>
  );
};

const styles = StyleSheet.create({
  loading: {
    alignItems: 'center',
    flex: 1,
    justifyContent: 'center'
  },
  tabBar: {
    borderTopWidth: 1,
    paddingTop: 6
  },
  tabLabel: {
    fontSize: 11,
    fontWeight: '800'
  },
  quickSalePill: {
    alignItems: 'center',
    borderRadius: 16,
    borderWidth: 2,
    height: 36,
    justifyContent: 'center',
    position: 'relative',
    width: 48
  },
  badge: {
    alignItems: 'center',
    borderRadius: 999,
    minWidth: 18,
    paddingHorizontal: 4,
    paddingVertical: 1,
    position: 'absolute',
    right: -6,
    top: -6
  },
  badgeText: {
    color: '#FFFFFF',
    fontSize: 10,
    fontWeight: '900'
  }
});

export default AppNavigator;
