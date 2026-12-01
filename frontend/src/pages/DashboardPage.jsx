import { useState, useEffect } from 'react';
import { useNavigate, Link } from 'react-router-dom';
import {
    Users,
    Package,
    ShoppingCart,
    TrendingUp,
    AlertCircle,
    ArrowRight,
    FileText,
    CreditCard,
    ArrowUpRight,
    CheckCircle2,
    RefreshCw
} from 'lucide-react';
import dashboardService from '../services/dashboardService';
import toast from 'react-hot-toast';
import { useAuthStore } from '../store/authStore';

const fallbackName = {
    ADMIN: 'Administrator',
    MANAGER: 'Manager',
    SALES: 'Sales Staff',
    WAREHOUSE: 'Warehouse Staff'
};

const DashboardLink = ({ allowed = true, to, children, ...props }) => allowed
    ? <Link to={to} {...props}>{children}</Link>
    : <div {...props}>{children}</div>;

const DashboardPage = () => {
    const navigate = useNavigate();
    const user = useAuthStore((state) => state.user);
    const canManageSales = ['ADMIN', 'MANAGER', 'SALES'].includes(user?.role);
    const canManageSuppliers = ['ADMIN', 'MANAGER'].includes(user?.role);
    const canViewCustomerData = ['ADMIN', 'MANAGER', 'SALES'].includes(user?.role);
    const canViewFinancials = ['ADMIN', 'MANAGER', 'SALES'].includes(user?.role);
    const displayName = user?.fullName?.trim()
        || user?.name?.trim()
        || fallbackName[user?.role]
        || 'User';
    const [loading, setLoading] = useState(true);
    const [refreshing, setRefreshing] = useState(false);
    const [stats, setStats] = useState(null);
    const [dbHealthy, setDbHealthy] = useState(true);

    useEffect(() => {
        fetchDashboardStats();
        checkHealth();
        const interval = setInterval(checkHealth, 30000);
        return () => clearInterval(interval);
    }, []);

    const checkHealth = async () => {
        try {
            const res = await fetch('/api/health');
            const data = await res.json();
            setDbHealthy(data.database === 'UP' && data.status === 'UP');
        } catch (err) {
            setDbHealthy(false);
        }
    };

    const handleRefresh = async () => {
        if (refreshing) return;
        setRefreshing(true);
        try {
            await Promise.all([fetchDashboardStats(), checkHealth()]);
            toast.success('Dashboard refreshed');
        } finally {
            setTimeout(() => setRefreshing(false), 500);
        }
    };

    const fetchDashboardStats = async () => {
        try {
            setLoading(true);
            const res = await dashboardService.getStats();
            setStats(res.data);
        } catch (error) {
            toast.error('Failed to load dashboard statistics');
        } finally {
            setLoading(false);
        }
    };

    if (loading && !stats) {
        return (
            <div className="flex flex-col justify-center items-center h-96 space-y-4">
                <div className="w-10 h-10 border-4 border-teal border-t-transparent rounded-full animate-spin"></div>
                <p className="text-slate-700 font-semibold text-sm animate-pulse">Assembling business analytics...</p>
            </div>
        );
    }

    const lowStockAlert = stats?.lowStockProducts > 0;

    return (
        <div className="space-y-8">
            {/* Top Banner Hero */}
            <div className="relative bg-slate-900 rounded-3xl p-8 overflow-hidden shadow-md border border-slate-800">
                <div className="absolute top-0 right-0 w-64 h-64 bg-teal/10 rounded-full blur-3xl -mr-20 -mt-20"></div>
                <div className="absolute bottom-0 left-1/3 w-96 h-96 bg-blue-500/5 rounded-full blur-3xl"></div>
                <div className="relative z-10 flex flex-col md:flex-row md:items-center md:justify-between gap-6">
                    <div className="space-y-2">
                        <div className="flex items-center gap-3">
                            <div className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-bold border transition-colors ${dbHealthy
                                        ? 'bg-slate-800/80 text-teal-400 border-slate-700'
                                        : 'bg-red-950/80 text-red-400 border-red-800'
                            }`}>
                                <span className={`w-2 h-2 rounded-full ${dbHealthy ? 'bg-teal-400 animate-pulse' : 'bg-red-500'}`} />
                                <span>{dbHealthy ? 'Database Connected: Healthy' : 'Database Disconnected / Offline'}</span>
                            </div>
                            <button
                                onClick={handleRefresh}
                                disabled={refreshing}
                                title="Refresh Analytics"
                                className="inline-flex items-center gap-1.5 px-3 py-1 bg-slate-800/80 hover:bg-slate-700 rounded-full text-xs font-bold text-slate-300 border border-slate-700 transition-all cursor-pointer disabled:opacity-50"
                            >
                                <RefreshCw size={12} className={refreshing ? 'animate-spin text-teal-400' : ''} />
                                <span>{refreshing ? 'Refreshing...' : 'Refresh'}</span>
                            </button>
                        </div>
                        <h1 className="text-3xl font-extrabold tracking-tight text-white">Hello, {displayName}</h1>
                        <p className="text-slate-400 text-sm max-w-lg">
                            Monitor catalog changes, track purchase orders, analyze customer conversions, and record payments in real-time.
                        </p>
                    </div>
                    {lowStockAlert && (
                        <div className="flex items-center gap-4 bg-red-950/30 border border-red-900/50 rounded-2xl p-4.5 max-w-sm md:self-center">
                            <div className="p-2.5 bg-red-900/30 text-red-400 rounded-xl">
                                <AlertCircle size={22} className="animate-bounce" />
                            </div>
                            <div>
                                <h4 className="font-bold text-red-200 text-sm">Low Stock Alert!</h4>
                                <p className="text-red-300 text-xs mt-0.5">
                                    There are <span className="font-extrabold">{stats?.lowStockProducts}</span> items below reorder levels.
                                </p>
                            </div>
                        </div>
                    )}
                </div>
            </div>

            {/* KPI Cards Grid */}
            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-6">
                {/* Customers */}
                {canViewCustomerData && <DashboardLink allowed={canManageSales} to="/customers" className="card-container flex flex-col justify-between group">
                    <div className="flex justify-between items-start">
                        <div>
                            <span className="text-slate-600 text-xs font-bold uppercase tracking-wider">Total Customers</span>
                            <h3 className="text-3xl font-extrabold text-slate-900 mt-1">{(stats?.totalCustomers || 0).toLocaleString()}</h3>
                        </div>
                        <div className="bg-blue-50 text-blue-600 p-3 rounded-xl shadow-sm group-hover:scale-110 transition-transform">
                            <Users size={20} />
                        </div>
                    </div>
                    <div className="mt-4 pt-3 border-t border-slate-50 flex items-center gap-1 text-xs text-blue-600 font-semibold">
                        <span>{canManageSales ? 'View Directory' : 'Customer count'}</span>
                        <ArrowUpRight size={14} className="group-hover:translate-x-0.5 group-hover:-translate-y-0.5 transition-transform" />
                    </div>
                </DashboardLink>}

                {/* Orders */}
                <Link to="/orders" className="card-container flex flex-col justify-between group">
                    <div className="flex justify-between items-start">
                        <div>
                            <span className="text-slate-600 text-xs font-bold uppercase tracking-wider">Total Orders</span>
                            <h3 className="text-3xl font-extrabold text-slate-900 mt-1">{(stats?.totalOrders || 0).toLocaleString()}</h3>
                        </div>
                        <div className="bg-purple-50 text-purple-600 p-3 rounded-xl shadow-sm group-hover:scale-110 transition-transform">
                            <ShoppingCart size={20} />
                        </div>
                    </div>
                    <div className="mt-4 pt-3 border-t border-slate-50 text-slate-500 text-xs font-medium">
                        <span className="text-purple-600 font-bold">{stats?.pendingOrders}</span> pending deliveries
                    </div>
                </Link>

                {/* Revenue */}
                {canViewFinancials && <DashboardLink allowed={canManageSales} to="/payments" className="card-container flex flex-col justify-between group">
                    <div className="flex justify-between items-start">
                        <div>
                            <span className="text-slate-600 text-xs font-bold uppercase tracking-wider">Gross Revenue</span>
                            {loading || !stats ? (
                                <div className="h-9 w-32 bg-slate-200 animate-pulse rounded-lg mt-1" />
                            ) : (
                                <h3 className="text-3xl font-extrabold text-slate-900 mt-1">₹{(stats?.totalRevenue || 0).toLocaleString('en-IN')}</h3>
                            )}
                        </div>
                        <div className="bg-emerald-50 text-emerald-600 p-3 rounded-xl shadow-sm group-hover:scale-110 transition-transform">
                            <TrendingUp size={20} />
                        </div>
                    </div>
                        <div className="mt-4 pt-3 border-t border-slate-50 flex items-center gap-1 text-xs text-emerald-700 font-semibold">
                            <span>Recorded Payments</span>
                            <ArrowUpRight size={14} className="group-hover:translate-x-0.5 group-hover:-translate-y-0.5 transition-transform" />
                        </div>
                </DashboardLink>}

                {/* Payables */}
                {canViewFinancials && <DashboardLink allowed={canManageSuppliers} to="/distributor-payments" className="card-container flex flex-col justify-between group">
                    <div className="flex justify-between items-start">
                        <div>
                            <span className="text-slate-600 text-xs font-bold uppercase tracking-wider">Supplier Payments</span>
                            <h3 className="text-3xl font-extrabold text-slate-900 mt-1">₹{(stats?.distributorPaymentsTotal || 0).toLocaleString('en-IN')}</h3>
                        </div>
                        <div className="bg-amber-50 text-amber-600 p-3 rounded-xl shadow-sm group-hover:scale-110 transition-transform">
                            <CreditCard size={20} />
                        </div>
                    </div>
                        <div className="mt-4 pt-3 border-t border-slate-50 text-slate-600 text-xs font-medium">
                            To pay: <span className="text-amber-700 font-bold">₹{(stats?.totalPayables || 0).toLocaleString('en-IN')}</span>
                        </div>
                </DashboardLink>}
            </div>

            {/* Financial Overview & Interactive charts */}
            {canViewFinancials && <div className="grid grid-cols-1 lg:grid-cols-3 gap-8">
                {/* Payables vs Receivables */}
                <div className="card-container flex flex-col justify-between space-y-6">
                    <div>
                        <h3 className="text-lg font-bold text-slate-900">Financial Ledger</h3>
                        <p className="text-slate-600 text-xs">Outstanding credit summary</p>
                    </div>
                    <div className="space-y-4">
                        <div>
                            <div className="flex justify-between text-xs font-semibold text-slate-500 mb-1">
                                <span>Receivables (Customers)</span>
                                <span className="text-slate-900 font-extrabold">₹{(stats?.totalReceivables || 0).toLocaleString('en-IN')}</span>
                            </div>
                            <div className="w-full bg-slate-100 h-2.5 rounded-full overflow-hidden">
                                <div
                                    className="bg-emerald-500 h-full rounded-full transition-all duration-1000"
                                    style={{ width: `${(stats?.totalReceivables || 0) + (stats?.totalPayables || 0) > 0 ? ((stats?.totalReceivables || 0) / ((stats?.totalReceivables || 0) + (stats?.totalPayables || 0))) * 100 : 50}%` }}
                                ></div>
                            </div>
                        </div>
                        <div>
                            <div className="flex justify-between text-xs font-semibold text-slate-500 mb-1">
                                <span>Payables (Distributors)</span>
                                <span className="text-slate-900 font-extrabold">₹{(stats?.totalPayables || 0).toLocaleString('en-IN')}</span>
                            </div>
                            <div className="w-full bg-slate-100 h-2.5 rounded-full overflow-hidden">
                                <div
                                    className="bg-rose-500 h-full rounded-full transition-all duration-1000"
                                    style={{ width: `${(stats?.totalReceivables || 0) + (stats?.totalPayables || 0) > 0 ? ((stats?.totalPayables || 0) / ((stats?.totalReceivables || 0) + (stats?.totalPayables || 0))) * 100 : 50}%` }}
                                ></div>
                            </div>
                        </div>
                    </div>
                    <div className="pt-4 border-t border-slate-50 flex items-center justify-between text-xs">
                            <span className="text-slate-600 font-medium">Net Working Bal.</span>
                            <span className={`font-bold ${((stats?.totalReceivables || 0) - (stats?.totalPayables || 0)) >= 0 ? 'text-emerald-700' : 'text-rose-700'}`}>
                                ₹{((stats?.totalReceivables || 0) - (stats?.totalPayables || 0)).toLocaleString('en-IN')}
                            </span>
                    </div>
                </div>

                {/* Monthly Revenue Chart */}
                <div className="card-container lg:col-span-2 flex flex-col justify-between space-y-6">
                    <div className="flex justify-between items-center">
                        <div>
                            <h3 className="text-lg font-bold text-slate-900">Revenue Analytics</h3>
                            <p className="text-slate-600 text-xs">Monthly recorded turnover comparison</p>
                        </div>
                        <span className="text-xs px-2.5 py-1 bg-slate-100 text-slate-600 font-semibold rounded-lg">Turnover</span>
                    </div>

                    {/* Visual Bar Chart */}
                    <div className="overflow-x-auto">
                        <div className="flex items-end justify-between h-40 pt-4 border-b border-slate-100 px-4 min-w-[360px]" role="region" aria-label="Monthly Revenue Comparison Chart">
                            {!stats?.monthlyRevenue || Object.keys(stats.monthlyRevenue).length === 0 ? (
                                <div className="w-full text-center text-slate-300 text-sm py-12">No monthly breakdown available</div>
                            ) : (
                                (() => {
                                    const entries = Object.entries(stats.monthlyRevenue);
                                    const maxVal = Math.max(...entries.map(([_, v]) => Math.abs(Number(v) || 0)), 1000);
                                    return entries.map(([month, val]) => {
                                        const numVal = Number(val) || 0;
                                        const isNegative = numVal < 0;
                                        const pct = (Math.abs(numVal) / maxVal) * 100;
                                        const labelText = isNegative
                                            ? `${month}: -₹${Math.abs(numVal).toLocaleString('en-IN')} (Net Return Adjustment)`
                                            : `${month}: ₹${numVal.toLocaleString('en-IN')}`;
                                        return (
                                            <div
                                                key={month}
                                                className="flex flex-col items-center justify-end flex-1 h-full group relative focus:outline-none focus-visible:ring-2 focus-visible:ring-teal rounded"
                                                tabIndex={0}
                                                role="img"
                                                aria-label={labelText}
                                            >
                                                <div className={`absolute bottom-full mb-2 bg-slate-900 text-white text-xs font-bold px-2.5 py-1 rounded shadow-lg opacity-0 group-hover:opacity-100 group-focus:opacity-100 group-focus-visible:opacity-100 transition-opacity whitespace-nowrap pointer-events-none z-20 ${isNegative ? 'border border-rose-500 text-rose-200' : ''}`}>
                                                    {labelText}
                                                </div>
                                                <div
                                                    className={`w-8 rounded-t-lg transition-all duration-1000 cursor-pointer ${isNegative
                                                            ? 'bg-gradient-to-t from-rose-500/70 to-rose-500 hover:from-rose-500 hover:to-rose-400'
                                                            : 'bg-gradient-to-t from-teal/60 to-teal rounded-t-lg hover:from-teal hover:to-teal-400'
                                                        }`}
                                                    style={{ height: `${Math.max(pct, 5)}%` }}
                                                ></div>
                                                <span className={`text-[10px] font-bold uppercase mt-2 ${isNegative ? 'text-rose-600' : 'text-slate-600'}`}>{month.slice(0, 3)}</span>
                                            </div>
                                        );
                                    });
                                })()
                            )}
                        </div>
                    </div>
                </div>
            </div>}

            {/* Quick Actions Hub & Tables */}
            <div className="grid grid-cols-1 lg:grid-cols-3 gap-8">
                {/* Quick actions Panel */}
                <div className="card-container flex flex-col justify-between space-y-6">
                    <div>
                        <h3 className="text-lg font-bold text-slate-900">Quick Actions</h3>
                        <p className="text-slate-600 text-xs">Instantly initialize CRM transactions</p>
                    </div>
                    <div className="grid grid-cols-1 gap-3 flex-1">
                        {canManageSales && (<button
                            onClick={() => navigate('/customers/new')}
                            className="flex items-center justify-between p-4 bg-slate-50 hover:bg-slate-100/80 active:bg-slate-200/50 rounded-xl transition-all group text-left"
                        >
                            <div className="flex items-center gap-3">
                                <div className="p-2 bg-white text-slate-700 rounded-lg border border-slate-100 group-hover:text-teal group-hover:border-teal/20 transition-colors">
                                    <Users size={16} />
                                </div>
                                <span className="font-semibold text-slate-700 text-sm">Add New Customer</span>
                            </div>
                            <ArrowRight size={16} className="text-slate-600 group-hover:text-teal transition-colors" />
                        </button>)}
                        {canManageSales && (<button
                            onClick={() => navigate('/quotations/new')}
                            className="flex items-center justify-between p-4 bg-slate-50 hover:bg-slate-100/80 active:bg-slate-200/50 rounded-xl transition-all group text-left"
                        >
                            <div className="flex items-center gap-3">
                                <div className="p-2 bg-white text-slate-700 rounded-lg border border-slate-100 group-hover:text-teal group-hover:border-teal/20 transition-colors">
                                    <FileText size={16} />
                                </div>
                                <span className="font-semibold text-slate-700 text-sm">Create Quotation</span>
                            </div>
                            <ArrowRight size={16} className="text-slate-600 group-hover:text-teal transition-colors" />
                        </button>)}
                        {canManageSales && (<button
                            onClick={() => navigate('/orders/new')}
                            className="flex items-center justify-between p-4 bg-slate-50 hover:bg-slate-100/80 active:bg-slate-200/50 rounded-xl transition-all group text-left"
                        >
                            <div className="flex items-center gap-3">
                                <div className="p-2 bg-white text-slate-700 rounded-lg border border-slate-100 group-hover:text-teal group-hover:border-teal/20 transition-colors">
                                    <ShoppingCart size={16} />
                                </div>
                                <span className="font-semibold text-slate-700 text-sm">Create Customer Order</span>
                            </div>
                            <ArrowRight size={16} className="text-slate-600 group-hover:text-teal transition-colors" />
                        </button>)}
                        {canManageSuppliers && (<button
                            onClick={() => navigate('/purchase-orders/new')}
                            className="flex items-center justify-between p-4 bg-slate-50 hover:bg-slate-100/80 active:bg-slate-200/50 rounded-xl transition-all group text-left"
                        >
                            <div className="flex items-center gap-3">
                                <div className="p-2 bg-white text-slate-700 rounded-lg border border-slate-100 group-hover:text-teal group-hover:border-teal/20 transition-colors">
                                    <Package size={16} />
                                </div>
                                <span className="font-semibold text-slate-700 text-sm">Create Purchase Order</span>
                            </div>
                            <ArrowRight size={16} className="text-slate-600 group-hover:text-teal transition-colors" />
                        </button>)}
                    </div>
                </div>

                {/* Recent Orders List Table */}
                {canViewCustomerData && <div className="card-container lg:col-span-2 flex flex-col justify-between space-y-6">
                    <div className="flex items-center justify-between">
                        <div>
                            <h3 className="text-lg font-bold text-slate-900">Recent Customer Orders</h3>
                            <p className="text-slate-600 text-xs">Latest transactions pipeline status</p>
                        </div>
                        <Link to="/orders" className="text-teal hover:text-teal-800 text-xs font-bold flex items-center gap-1">
                            <span>View All</span>
                            <ArrowRight size={14} />
                        </Link>
                    </div>
                    <div className="space-y-3.5 flex-1">
                        {!stats?.recentOrders || stats.recentOrders.length === 0 ? (
                            <div className="text-center py-12 text-slate-300 flex flex-col items-center">
                                <CheckCircle2 size={36} className="opacity-20 mb-2" />
                                <p className="text-xs font-semibold">No recent orders placed</p>
                            </div>
                        ) : (
                            stats.recentOrders.slice(0, 4).map((order) => (
                                <button
                                    key={order.id}
                                    type="button"
                                    className="w-full flex items-center justify-between p-3.5 border border-slate-100 rounded-2xl hover:bg-slate-50/50 transition-colors text-left focus:outline-none focus-visible:ring-2 focus-visible:ring-teal cursor-pointer"
                                    onClick={() => navigate(canManageSales ? `/orders/edit/${order.id}` : '/orders')}
                                >
                                    <div className="flex items-center space-x-3.5">
                                        <div className="bg-slate-50 border border-slate-100 p-2.5 rounded-xl text-slate-700">
                                            <ShoppingCart size={16} />
                                        </div>
                                        <div className="overflow-hidden">
                                            <p className="font-bold text-slate-900 text-sm">{order.orderNumber}</p>
                                            <p className="text-xs text-slate-600 truncate max-w-[120px]">{order.customerName}</p>
                                        </div>
                                    </div>
                                    <div className="text-right">
                                        <p className="font-extrabold text-slate-900 text-sm">₹{Number(order.total ?? 0).toLocaleString('en-IN')}</p>
                                        <span className={`inline-block mt-1 text-[10px] px-2 py-0.5 rounded-full font-bold uppercase ${order.status === 'DELIVERED'
                                                ? 'bg-emerald-50 text-emerald-700'
                                                : order.status === 'CONFIRMED'
                                                    ? 'bg-blue-50 text-blue-700'
                                                    : 'bg-amber-50 text-amber-700'
                                            }`}>
                                            {order.status}
                                        </span>
                                    </div>
                                </button>
                            ))
                        )}
                    </div>
                </div>}
            </div>

            {/* Top Selling Products */}
            {stats?.topProducts && stats.topProducts.length > 0 && (
                <div className="card-container space-y-6">
                    <div>
                        <h3 className="text-lg font-bold text-slate-900">Product Sales Leaderboard</h3>
                        <p className="text-slate-600 text-xs">Top performing products by revenue</p>
                    </div>
                    <div className="overflow-x-auto">
                        <table className="w-full text-left border-collapse">
                            <thead>
                                    <tr className="border-b border-slate-100 text-slate-600 text-xs font-bold uppercase tracking-wider">
                                        <th className="py-3 font-semibold">Product Name</th>
                                        <th className="py-3 font-semibold text-right">Units Sold</th>
                                        {canViewFinancials && <th className="py-3 font-semibold text-right">Total Revenue</th>}
                                    </tr>
                            </thead>
                            <tbody>
                                {stats.topProducts.map((prod, index) => (
                                    <tr key={index} className="border-b border-slate-50 hover:bg-slate-50/30 transition-colors text-sm">
                                        <td className="py-3.5 font-semibold text-slate-950">
                                            <Link to={prod.productId ? `/products?selectedId=${prod.productId}` : `/products?query=${encodeURIComponent(prod.productName)}`} className="text-teal hover:underline font-bold">
                                                {prod.productName}
                                            </Link>
                                        </td>
                                        <td className="py-3.5 text-right font-bold text-slate-600">{prod.quantitySold}</td>
                                        {canViewFinancials && <td className="py-3.5 text-right font-extrabold text-slate-950">{prod.totalRevenue != null ? `₹${Number(prod.totalRevenue).toLocaleString()}` : '—'}</td>}
                                    </tr>
                                ))}
                            </tbody>
                        </table>
                    </div>
                </div>
            )}
        </div>
    );
};

export default DashboardPage;
