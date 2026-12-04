import React, { lazy, Suspense } from 'react';
import { BrowserRouter as Router, Routes, Route, Navigate } from 'react-router-dom';
import { Toaster, ToastBar, toast, useToasterStore } from 'react-hot-toast';
import { X } from 'lucide-react';
import ProtectedRoute from './components/ProtectedRoute';
import ErrorBoundary from './components/ErrorBoundary';
import { useAuthStore } from './store/authStore';

// Distributor Module Imports

const LoginPage = lazy(() => import('./pages/LoginPage'));
const RegisterPage = lazy(() => import('./pages/RegisterPage'));
const ForgotPasswordPage = lazy(() => import('./pages/ForgotPasswordPage'));
const ResetPasswordPage = lazy(() => import('./pages/ResetPasswordPage'));
const DashboardPage = lazy(() => import('./pages/DashboardPage'));
const CustomerListPage = lazy(() => import('./pages/customers/CustomerListPage'));
const CustomerFormPage = lazy(() => import('./pages/customers/CustomerFormPage'));
const QuotationListPage = lazy(() => import('./pages/quotations/QuotationListPage'));
const OrderListPage = lazy(() => import('./pages/orders/OrderListPage'));
const PaymentListPage = lazy(() => import('./pages/payments/PaymentListPage'));
const PaymentFormPage = lazy(() => import('./pages/payments/PaymentFormPage'));
const BrandListPage = lazy(() => import('./pages/brands/BrandListPage'));
const CategoryListPage = lazy(() => import('./pages/categories/CategoryListPage'));
const DiscountsPage = lazy(() => import('./pages/discounts/DiscountsPage'));
const SettingsPage = lazy(() => import('./pages/settings/SettingsPage'));
const ProfilePage = lazy(() => import('./pages/ProfilePage'));
const NotFoundPage = lazy(() => import('./pages/NotFoundPage'));
const DistributorListPage = lazy(() => import('./pages/distributors/DistributorListPage'));
const DistributorFormPage = lazy(() => import('./pages/distributors/DistributorFormPage'));
const PurchaseOrderListPage = lazy(() => import('./pages/purchase-orders/PurchaseOrderListPage'));
const DistributorPaymentListPage = lazy(() => import('./pages/distributor-payments/DistributorPaymentListPage'));
const DistributorPaymentFormPage = lazy(() => import('./pages/distributor-payments/DistributorPaymentFormPage'));
const ProductListPage = lazy(() => import('./pages/products/ProductListPage'));
const ReportsPage = lazy(() => import('./pages/reports/ReportsPage'));
const AuditLogsPage = lazy(() => import('./pages/audit/AuditLogsPage'));
import './index.css';

const ProductFormPage = lazy(() => import('./pages/products/ProductFormPage'));
const QuotationFormPage = lazy(() => import('./pages/quotations/QuotationFormPage'));
const OrderFormPage = lazy(() => import('./pages/orders/OrderFormPage'));
const PurchaseOrderFormPage = lazy(() => import('./pages/purchase-orders/PurchaseOrderFormPage'));
const UserManagementPage = lazy(() => import('./pages/users/UserManagementPage'));
const CustomerPortalPage = lazy(() => import('./pages/portal/CustomerPortalPage'));
const PlatformStoresPage = lazy(() => import('./pages/platform/PlatformStoresPage'));

const HomeRedirect = () => {
    const user = useAuthStore((state) => state.user);
    return <Navigate to={user?.role === 'SUPER_ADMIN' ? '/platform/stores' : '/dashboard'} replace />;
};

const managementRoles = ['ADMIN', 'MANAGER'];
const orderAccessRoles = ['ADMIN', 'MANAGER', 'SALES', 'WAREHOUSE'];

const ToastLimiter = ({ limit = 3 }) => {
    const { toasts } = useToasterStore();
    React.useEffect(() => {
        toasts
            .filter((t) => t.visible)
            .filter((_, i) => i >= limit)
            .forEach((t) => toast.dismiss(t.id));
    }, [toasts, limit]);
    return null;
};

function App() {
    return (
        <>
            <Router future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
                <ErrorBoundary>
                    <Suspense fallback={<div role="status" className="p-8 text-center text-slate-500">Loading page...</div>}>
                        <Routes>
                    <Route path="/login" element={<LoginPage />} />
                    <Route path="/register" element={<RegisterPage />} />
                    <Route path="/forgot-password" element={<ForgotPasswordPage />} />
                    <Route path="/reset-password" element={<ResetPasswordPage />} />
                    <Route path="/portal/quotations/:token" element={<CustomerPortalPage />} />
                    <Route
                        path="/dashboard"
                        element={
                            <ProtectedRoute allowedRoles={orderAccessRoles}>
                                <DashboardPage />
                            </ProtectedRoute>
                        }
                    />
                    <Route
                        path="/customers"
                        element={
                            <ProtectedRoute allowedRoles={['ADMIN', 'MANAGER', 'SALES']}>
                                <CustomerListPage />
                            </ProtectedRoute>
                        }
                    />
                    <Route
                        path="/customers/new"
                        element={
                            <ProtectedRoute allowedRoles={['ADMIN', 'MANAGER', 'SALES']}>
                                <CustomerFormPage />
                            </ProtectedRoute>
                        }
                    />
                    <Route
                        path="/customers/edit/:id"
                        element={
                            <ProtectedRoute allowedRoles={['ADMIN', 'MANAGER', 'SALES']}>
                                <CustomerFormPage />
                            </ProtectedRoute>
                        }
                    />
                    <Route
                        path="/products"
                        element={
                            <ProtectedRoute allowedRoles={orderAccessRoles}>
                                <ProductListPage />
                            </ProtectedRoute>
                        }
                    />
                    <Route
                        path="/brands"
                        element={
                            <ProtectedRoute allowedRoles={managementRoles}>
                                <BrandListPage />
                            </ProtectedRoute>
                        }
                    />
                    <Route path="/discounts" element={<ProtectedRoute allowedRoles={managementRoles}><DiscountsPage /></ProtectedRoute>} />
                    <Route
                        path="/products/new"
                        element={
                            <ProtectedRoute allowedRoles={managementRoles}>
                                <ProductFormPage />
                            </ProtectedRoute>
                        }
                    />
                    <Route
                        path="/products/edit/:id"
                        element={
                            <ProtectedRoute allowedRoles={managementRoles}>
                                <ProductFormPage />
                            </ProtectedRoute>
                        }
                    />
                    <Route
                        path="/quotations"
                        element={
                            <ProtectedRoute allowedRoles={['ADMIN', 'MANAGER', 'SALES']}>
                                <QuotationListPage />
                            </ProtectedRoute>
                        }
                    />
                    <Route
                        path="/quotations/new"
                        element={
                            <ProtectedRoute allowedRoles={['ADMIN', 'MANAGER', 'SALES']}>
                                <QuotationFormPage />
                            </ProtectedRoute>
                        }
                    />
                    <Route
                        path="/quotations/edit/:id"
                        element={
                            <ProtectedRoute allowedRoles={['ADMIN', 'MANAGER', 'SALES']}>
                                <QuotationFormPage />
                            </ProtectedRoute>
                        }
                    />
                    <Route
                        path="/orders"
                        element={
                            <ProtectedRoute allowedRoles={orderAccessRoles}>
                                <OrderListPage />
                            </ProtectedRoute>
                        }
                    />
                    <Route
                        path="/orders/new"
                        element={
                            <ProtectedRoute allowedRoles={['ADMIN', 'MANAGER', 'SALES']}>
                                <OrderFormPage />
                            </ProtectedRoute>
                        }
                    />
                    <Route
                        path="/orders/edit/:id"
                        element={
                            <ProtectedRoute allowedRoles={['ADMIN', 'MANAGER', 'SALES']}>
                                <OrderFormPage />
                            </ProtectedRoute>
                        }
                    />
                    <Route
                        path="/payments"
                        element={
                            <ProtectedRoute allowedRoles={['ADMIN', 'MANAGER', 'SALES']}>
                                <PaymentListPage />
                            </ProtectedRoute>
                        }
                    />
                    <Route
                        path="/payments/new"
                        element={
                            <ProtectedRoute allowedRoles={['ADMIN', 'MANAGER', 'SALES']}>
                                <PaymentFormPage />
                            </ProtectedRoute>
                        }
                    />
                    <Route
                        path="/settings"
                        element={
                            <ProtectedRoute allowedRoles={managementRoles}>
                                <SettingsPage />
                            </ProtectedRoute>
                        }
                    />
                    <Route
                        path="/categories"
                        element={
                            <ProtectedRoute allowedRoles={['ADMIN', 'MANAGER', 'SALES']}>
                                <CategoryListPage />
                            </ProtectedRoute>
                        }
                    />

                    {/* Distributor Module Routes */}
                    <Route path="/distributors" element={<ProtectedRoute allowedRoles={managementRoles}><DistributorListPage /></ProtectedRoute>} />
                    <Route path="/distributors/new" element={<ProtectedRoute allowedRoles={managementRoles}><DistributorFormPage /></ProtectedRoute>} />
                    <Route path="/distributors/edit/:id" element={<ProtectedRoute allowedRoles={managementRoles}><DistributorFormPage /></ProtectedRoute>} />

                    <Route path="/purchase-orders" element={<ProtectedRoute allowedRoles={managementRoles}><PurchaseOrderListPage /></ProtectedRoute>} />
                    <Route path="/purchase-orders/new" element={<ProtectedRoute allowedRoles={managementRoles}><PurchaseOrderFormPage /></ProtectedRoute>} />
                    <Route path="/purchase-orders/edit/:id" element={<ProtectedRoute allowedRoles={managementRoles}><PurchaseOrderFormPage /></ProtectedRoute>} />

                    <Route path="/distributor-payments" element={<ProtectedRoute allowedRoles={managementRoles}><DistributorPaymentListPage /></ProtectedRoute>} />
                    <Route path="/distributor-payments/new" element={<ProtectedRoute allowedRoles={managementRoles}><DistributorPaymentFormPage /></ProtectedRoute>} />
                    <Route path="/distributor-payments/edit/:id" element={<ProtectedRoute allowedRoles={managementRoles}><DistributorPaymentFormPage /></ProtectedRoute>} />

                    <Route path="/reports" element={<ProtectedRoute allowedRoles={managementRoles}><ReportsPage /></ProtectedRoute>} />
                    <Route path="/audit-logs" element={<ProtectedRoute allowedRoles={managementRoles}><AuditLogsPage /></ProtectedRoute>} />
                    <Route path="/users" element={<ProtectedRoute allowedRoles={['ADMIN']}><UserManagementPage /></ProtectedRoute>} />
                    <Route path="/platform/stores" element={<ProtectedRoute allowedRoles={['SUPER_ADMIN']}><PlatformStoresPage /></ProtectedRoute>} />

                    <Route
                        path="/profile"
                        element={
                            <ProtectedRoute>
                                <ProfilePage />
                            </ProtectedRoute>
                        }
                    />
                    <Route path="/" element={<HomeRedirect />} />
                    <Route path="*" element={<NotFoundPage />} />
                    </Routes>
                    </Suspense>
                </ErrorBoundary>
            </Router>
            <ToastLimiter limit={3} />
            <Toaster
                position="top-right"
                toastOptions={{
                    duration: 4000,
                    style: {
                        borderRadius: '12px',
                        background: '#0f172a',
                        color: '#f8fafc',
                        fontSize: '13px',
                        boxShadow: '0 10px 25px -5px rgba(0, 0, 0, 0.2), 0 8px 10px -6px rgba(0, 0, 0, 0.2)',
                        padding: '12px 16px',
                        maxWidth: '420px',
                    },
                }}
            >
                {(t) => (
                    <ToastBar toast={t}>
                        {({ icon, message }) => (
                            <div
                                className="flex items-center gap-2 cursor-pointer select-none w-full"
                                onClick={() => toast.dismiss(t.id)}
                                role="alert"
                            >
                                <span className="shrink-0">{icon}</span>
                                <div className="text-xs font-medium leading-snug flex-1">{message}</div>
                                {t.type !== 'loading' && (
                                    <button
                                        type="button"
                                        onClick={(e) => {
                                            e.stopPropagation();
                                            toast.dismiss(t.id);
                                        }}
                                        className="ml-2 p-1 text-slate-400 hover:text-white rounded transition-colors shrink-0"
                                        aria-label="Dismiss toast"
                                    >
                                        <X size={14} />
                                    </button>
                                )}
                            </div>
                        )}
                    </ToastBar>
                )}
            </Toaster>
        </>
    );
}

export default App;
