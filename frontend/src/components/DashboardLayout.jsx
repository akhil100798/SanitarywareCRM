import React from 'react';
import { Link, useNavigate, useLocation } from 'react-router-dom';
import { useAuthStore } from '../store/authStore';
import toast from 'react-hot-toast';
import checkDatabaseHealth from '../services/healthService';
import useKeyboardShortcuts from '../hooks/useKeyboardShortcuts';
import { StatusPill } from './ui/StatusPill';
import PravahDeskLogo from './ui/PravahDeskLogo';
import {
    LayoutDashboard,
    Users,
    Package,
    Tag,
    FolderTree,
    FileText,
    ShoppingCart,
    BarChart3,
    Settings,
    LogOut,
    Menu,
    X,
    Truck,
    ShoppingCart as ShoppingCartIcon,
    CreditCard,
    ShieldCheck,
    Building2,
    Percent,
} from 'lucide-react';

const Sidebar = ({ isOpen, setIsOpen }) => {
    const { user, logout } = useAuthStore();
    const navigate = useNavigate();
    const location = useLocation();

    useKeyboardShortcuts({
        onEscape: () => {
            if (isOpen) setIsOpen(false);
        },
    });

    const handleLogout = async () => {
        try {
            await logout();
        } finally {
            toast.success('Logged out successfully');
            navigate('/login');
        }
    };

    const menuItems = [
        { icon: Building2, label: 'Platform Stores', path: '/platform/stores', roles: ['SUPER_ADMIN'] },
        { icon: LayoutDashboard, label: 'Dashboard', path: '/dashboard', roles: ['ADMIN', 'MANAGER', 'SALES', 'WAREHOUSE'] },
        { icon: Users, label: 'Customers', path: '/customers', roles: ['ADMIN', 'MANAGER', 'SALES'] },
        { icon: Package, label: 'Products', path: '/products', roles: ['ADMIN', 'MANAGER', 'SALES', 'WAREHOUSE'] },
        { icon: Tag, label: 'Brands', path: '/brands', roles: ['ADMIN', 'MANAGER'] },
        { icon: Percent, label: 'Discounts', path: '/discounts', roles: ['ADMIN', 'MANAGER'] },
        { icon: FolderTree, label: 'Categories', path: '/categories', roles: ['ADMIN', 'MANAGER', 'SALES'] },
        { icon: Truck, label: 'Distributors', path: '/distributors', roles: ['ADMIN', 'MANAGER'] },
        { icon: ShoppingCartIcon, label: 'Purchase Orders', path: '/purchase-orders', roles: ['ADMIN', 'MANAGER'] },
        { icon: CreditCard, label: 'Distributor Payments', path: '/distributor-payments', roles: ['ADMIN', 'MANAGER'] },
        { icon: FileText, label: 'Quotations', path: '/quotations', roles: ['ADMIN', 'MANAGER', 'SALES'] },
        { icon: ShoppingCart, label: 'Orders', path: '/orders', roles: ['ADMIN', 'MANAGER', 'SALES', 'WAREHOUSE'] },
        { icon: CreditCard, label: 'Payments', path: '/payments', roles: ['ADMIN', 'MANAGER', 'SALES'] },
        { icon: BarChart3, label: 'Reports', path: '/reports', roles: ['ADMIN', 'MANAGER'] },
        { icon: ShieldCheck, label: 'Audit Logs', path: '/audit-logs', roles: ['ADMIN', 'MANAGER'] },
        { icon: Users, label: 'User Management', path: '/users', roles: ['ADMIN'] },
        { icon: Settings, label: 'Settings', path: '/settings', roles: ['ADMIN', 'MANAGER'] },
    ];

    const visibleMenuItems = menuItems.filter(
        (item) => !item.roles || item.roles.includes(user?.role)
    );

    return (
        <>
            {/* Mobile overlay */}
            {isOpen && (
                <div
                    className="fixed inset-0 bg-slate-900/40 backdrop-blur-sm z-40 lg:hidden transition-all duration-300"
                    onClick={() => setIsOpen(false)}
                    aria-hidden="true"
                />
            )}

            {/* Sidebar — Swiss Ceramic Pure Surface */}
            <aside
                id="mobile-sidebar-drawer"
                role={isOpen ? 'dialog' : undefined}
                aria-modal={isOpen ? 'true' : undefined}
                aria-label={isOpen ? 'Navigation drawer' : 'Sidebar navigation'}
                className={`fixed top-0 left-0 z-50 h-full w-64 bg-white text-slate-800 border-r border-slate-200 transform transition-transform duration-300 ease-in-out lg:translate-x-0 ${
                    isOpen ? 'translate-x-0' : '-translate-x-full'
                }`}
            >
                <div className="flex flex-col h-full">
                    {/* Brand Header */}
                    <div className="flex items-center justify-between px-5 py-4 border-b border-slate-200">
                        <Link to={user?.role === 'SUPER_ADMIN' ? '/platform/stores' : '/dashboard'} className="flex items-center space-x-2.5 focus:outline-none focus-visible:ring-2 focus-visible:ring-[#0F766E] rounded-lg">
                            <PravahDeskLogo size={36} badge className="shrink-0 shadow-sm" />
                            <div>
                                <span className="font-extrabold text-base tracking-tight text-slate-900 block leading-tight">
                                    PravahDesk CRM
                                </span>
                                <span className="text-[10px] font-bold uppercase tracking-wider text-slate-500">
                                    CRM &amp; Store Management
                                </span>
                            </div>
                        </Link>
                        <button
                            type="button"
                            onClick={() => setIsOpen(false)}
                            aria-label="Close navigation menu"
                            aria-expanded={isOpen}
                            aria-controls="mobile-sidebar-drawer"
                            className="lg:hidden p-1.5 rounded-xl hover:bg-slate-100 text-slate-500 hover:text-slate-900 transition-all"
                        >
                            <X size={20} aria-hidden="true" />
                        </button>
                    </div>

                    {/* User info */}
                    <Link
                        to="/profile"
                        className="block px-5 py-4 border-b border-slate-200 hover:bg-[#F8FAFC] transition-colors cursor-pointer"
                    >
                        <div className="flex items-center space-x-3">
                            <div className="w-10 h-10 rounded-xl bg-[#0F766E] text-white flex items-center justify-center font-bold text-base shadow-sm shrink-0">
                                {user?.fullName?.charAt(0) || 'U'}
                            </div>
                            <div className="overflow-hidden">
                                <p className="font-semibold text-slate-900 truncate text-sm">{user?.fullName}</p>
                                <StatusPill label={user?.role} type="info" size="sm" className="mt-1" />
                            </div>
                        </div>
                    </Link>

                    {/* Navigation */}
                    <nav className="flex-1 p-3 overflow-y-auto space-y-1" aria-label="Primary CRM Navigation">
                        <ul className="space-y-1">
                            {visibleMenuItems.map((item) => {
                                const isActive = location.pathname === item.path
                                    || (item.path !== '/dashboard' && location.pathname.startsWith(`${item.path}/`));
                                return (
                                    <li key={item.path} className="relative">
                                        <Link
                                            to={item.path}
                                            aria-current={isActive ? 'page' : undefined}
                                            className={`relative flex items-center space-x-3 px-3.5 py-2.5 rounded-xl transition-all font-semibold text-sm group focus:outline-none focus-visible:ring-2 focus-visible:ring-[#0F766E] ${
                                                isActive
                                                    ? 'bg-[#0F766E] text-white shadow-sm'
                                                    : 'text-slate-600 hover:bg-[#F0FDFA] hover:text-[#0F766E]'
                                            }`}
                                            onClick={() => setIsOpen(false)}
                                        >
                                            <item.icon
                                                size={18}
                                                aria-hidden="true"
                                                className={isActive ? 'text-white' : 'text-slate-500 group-hover:text-[#0F766E]'}
                                            />
                                            <span>{item.label}</span>
                                        </Link>
                                    </li>
                                );
                            })}
                        </ul>
                    </nav>

                    {/* Logout */}
                    <div className="p-3 border-t border-slate-200 bg-[#F8FAFC]">
                        <button
                            type="button"
                            onClick={handleLogout}
                            aria-label="Logout from CRM"
                            className="flex items-center space-x-3 px-3.5 py-2.5 rounded-xl hover:bg-red-50 text-[#B91C1C] font-semibold text-sm transition-all w-full active:scale-[0.98]"
                        >
                            <LogOut size={18} aria-hidden="true" />
                            <span>Logout</span>
                        </button>
                    </div>
                </div>
            </aside>
        </>
    );
};

const DashboardLayout = ({ children }) => {
    const [sidebarOpen, setSidebarOpen] = React.useState(false);
    const [dbHealthy, setDbHealthy] = React.useState(true);
    const { user } = useAuthStore();
    const location = useLocation();

    React.useEffect(() => {
        setSidebarOpen(false);
    }, [location.pathname]);

    React.useEffect(() => {
        const handleResize = () => {
            if (window.innerWidth <= 1024) {
                setSidebarOpen(false);
            }
        };
        window.addEventListener('resize', handleResize);
        return () => window.removeEventListener('resize', handleResize);
    }, []);

    React.useEffect(() => {
        const checkHealth = async () => {
            try {
                setDbHealthy(await checkDatabaseHealth());
            } catch {
                setDbHealthy(false);
            }
        };
        checkHealth();
        const timer = setInterval(checkHealth, 30000);
        return () => clearInterval(timer);
    }, []);

    const getPageTitle = () => {
        const path = location.pathname;
        if (path.startsWith('/platform/stores')) return 'Platform Stores';
        if (path === '/dashboard') return 'Dashboard Overview';
        if (path.startsWith('/customers')) return 'Customer Directory';
        if (path.startsWith('/products')) return 'Product Catalog';
        if (path.startsWith('/categories')) return 'Inventory Categories';
        if (path.startsWith('/brands')) return 'Brand Management';
        if (path.startsWith('/discounts')) return 'Discount Matrix';
        if (path.startsWith('/distributors')) return 'Supplier Directory';
        if (path.startsWith('/purchase-orders')) return 'Purchase Orders';
        if (path.startsWith('/distributor-payments')) return 'Supplier Payments';
        if (path.startsWith('/quotations')) return 'Sales Quotations';
        if (path.startsWith('/orders')) return 'Customer Orders';
        if (path.startsWith('/payments')) return 'Payments & Receipts';
        if (path.startsWith('/reports')) return 'Financial Reports';
        if (path.startsWith('/audit-logs')) return 'Audit Logs';
        if (path.startsWith('/users')) return 'User Management';
        if (path.startsWith('/settings')) return 'System Settings';
        if (path.startsWith('/profile')) return 'My Account';
        return 'CRM Panel';
    };

    return (
        <div className="min-h-screen bg-[#F8FAFC] text-slate-900">
            <Sidebar isOpen={sidebarOpen} setIsOpen={setSidebarOpen} />

            {/* Main content */}
            <div className="lg:ml-64 flex flex-col min-h-screen">
                {/* Top bar — Pure Ceramic Hairline Surface */}
                <header className="glass-header">
                    <div className="flex items-center justify-between px-6 py-4">
                        <div className="flex items-center space-x-3">
                            <button
                                type="button"
                                onClick={() => setSidebarOpen(true)}
                                aria-label="Open navigation menu"
                                aria-expanded={sidebarOpen}
                                aria-controls="mobile-sidebar-drawer"
                                className="lg:hidden p-2 rounded-xl hover:bg-slate-100 text-slate-600 transition-all active:scale-95"
                            >
                                <Menu size={20} aria-hidden="true" />
                            </button>
                            <h2 className="text-lg font-bold text-slate-900 tracking-tight">{getPageTitle()}</h2>
                        </div>
                        <div className="flex items-center space-x-3">
                            {user?.role !== 'SUPER_ADMIN' && user?.storeName && (
                                <span
                                    data-testid="active-store-badge"
                                    className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-semibold border border-[#99F6E4] bg-[#F0FDFA] text-[#0F766E]"
                                >
                                    <Building2 size={13} aria-hidden="true" />
                                    <span>{user.storeName}</span>
                                </span>
                            )}
                            {user?.role === 'SUPER_ADMIN' && (
                                <span
                                    data-testid="platform-admin-badge"
                                    className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-semibold border border-slate-200 bg-slate-100 text-slate-700"
                                >
                                    <ShieldCheck size={13} aria-hidden="true" />
                                    <span>Platform Control Plane</span>
                                </span>
                            )}
                            <span className="hidden md:inline-flex items-center gap-1.5 text-[11px] font-medium text-slate-500 border border-slate-200 bg-[#F8FAFC] px-2.5 py-1 rounded-lg">
                                <kbd className="font-mono font-bold text-slate-700">/</kbd>
                                <span>Search</span>
                            </span>
                            <div
                                role="status"
                                aria-live="polite"
                                className={`hidden sm:inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-semibold border ${
                                    dbHealthy
                                        ? 'bg-[#ECFDF5] text-[#047857] border-[#A7F3D0]'
                                        : 'bg-[#FEF2F2] text-[#B91C1C] border-[#FECACA]'
                                }`}
                            >
                                <span className={`w-1.5 h-1.5 rounded-full ${dbHealthy ? 'bg-[#047857] animate-pulse' : 'bg-[#B91C1C]'}`} />
                                <span>{dbHealthy ? 'Live Database Connection' : 'Database Disconnected / Offline'}</span>
                            </div>
                            <span className="hidden sm:inline text-xs font-semibold text-slate-500">Operations workspace</span>
                        </div>
                    </div>
                </header>

                {/* Page content */}
                <main className="p-6 flex-1 max-w-7xl w-full mx-auto">
                    {children}
                </main>
            </div>
        </div>
    );
};

export default DashboardLayout;
