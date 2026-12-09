import { useState, useEffect } from 'react';
import { Link } from 'react-router-dom';
import { Plus, Search, ShoppingBag, Truck, ChevronRight, Download, X, RotateCcw, AlertCircle, Printer } from 'lucide-react';
import orderService from '../../services/orderService';
import toast from 'react-hot-toast';
import { useAuthStore } from '../../store/authStore';
import { StatusPill } from '../../components/ui/StatusPill';
import { TableSkeleton } from '../../components/ui/TableSkeleton';
import { EmptyState } from '../../components/ui/EmptyState';

const OrderListPage = () => {
    const user = useAuthStore((state) => state.user);
    const canManageOrders = ['ADMIN', 'MANAGER', 'SALES'].includes(user?.role);
    const canUpdateFulfillment = ['ADMIN', 'MANAGER', 'SALES', 'WAREHOUSE'].includes(user?.role);
    const [orders, setOrders] = useState([]);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState(null);
    const [searchQuery, setSearchQuery] = useState('');
    const [selectedStatusTab, setSelectedStatusTab] = useState('ALL');
    const [updatingStatusId, setUpdatingStatusId] = useState(null);

    // BUG-100: Normalize historical order numbers (ORD#12 -> ORD-12)
    const formatOrderNumber = (num) => (num ? num.replace(/^ORD#/, 'ORD-') : 'ORD-UNKNOWN');

    useEffect(() => {
        fetchOrders(false);
    }, []);

    // BUG-105: Background polling preserves scroll position without resetting table container
    const fetchOrders = async (isBackground = false) => {
        try {
            if (!isBackground) setLoading(true);
            setError(null);
            const response = await orderService.getAll({ size: 100 });
            setOrders(response.data.content || response.data || []);
        } catch (err) {
            setError(err);
            toast.error(!navigator.onLine ? 'Network disconnected' : 'Failed to fetch orders');
        } finally {
            if (!isBackground) setLoading(false);
        }
    };

    const handleDownloadInvoice = async (id, orderNumber) => {
        const toastId = toast.loading('Generating invoice PDF...');
        try {
            const response = await orderService.downloadInvoicePdf(id);
            const blob = new Blob([response.data], { type: 'application/pdf' });
            const url = window.URL.createObjectURL(blob);
            const link = document.createElement('a');
            link.href = url;
            link.setAttribute('download', `invoice-${orderNumber}.pdf`);
            document.body.appendChild(link);
            link.click();
            link.remove();
            window.URL.revokeObjectURL(url);
            toast.success('Invoice downloaded successfully', { id: toastId });
        } catch (error) {
            toast.error('Failed to download invoice', { id: toastId });
        }
    };

    // BUG-119: Distinct Print Invoice handler triggering native browser print preview
    const handlePrintInvoice = async (id, _orderNumber) => {
        const toastId = toast.loading('Opening invoice print preview...');
        try {
            const response = await orderService.downloadInvoicePdf(id);
            const blob = new Blob([response.data], { type: 'application/pdf' });
            const url = window.URL.createObjectURL(blob);
            const printWindow = window.open(url, '_blank');
            if (printWindow) {
                printWindow.focus();
                printWindow.onload = () => {
                    printWindow.print();
                };
            }
            toast.success('Print dialog ready', { id: toastId });
        } catch (error) {
            toast.error('Failed to open print preview', { id: toastId });
        }
    };

    const handleStatusChange = async (id, status) => {
        if (status === 'CANCELLED') {
            const confirmed = window.confirm('Are you sure you want to cancel this order? This will cancel the order, release reserved stock, and cannot be undone.');
            if (!confirmed) return;
        }
        try {
            setUpdatingStatusId(id);
            await orderService.updateStatus(id, status);
            setOrders((currentOrders) => currentOrders.map((order) => (
                order.id === id ? { ...order, status } : order
            )));
            toast.success('Order status updated');
        } catch (error) {
            toast.error(error.response?.data?.message || 'Failed to update order status');
        } finally {
            setUpdatingStatusId(null);
        }
    };

    const statusTabs = [
        { id: 'ALL', label: 'All Orders', count: orders.length },
        { id: 'PENDING', label: 'Pending', count: orders.filter(o => o.status === 'PENDING').length },
        { id: 'CONFIRMED', label: 'Confirmed', count: orders.filter(o => o.status === 'CONFIRMED').length },
        { id: 'PROCESSING', label: 'Processing', count: orders.filter(o => o.status === 'PROCESSING').length },
        { id: 'READY_TO_SHIP', label: 'Ready to Ship', count: orders.filter(o => o.status === 'READY_TO_SHIP').length },
        { id: 'SHIPPED', label: 'Shipped', count: orders.filter(o => o.status === 'SHIPPED').length },
        { id: 'DELIVERED', label: 'Delivered', count: orders.filter(o => o.status === 'DELIVERED').length },
        { id: 'CANCELLED', label: 'Cancelled', count: orders.filter(o => o.status === 'CANCELLED').length },
    ];

    const filteredOrders = orders
        .filter(o => selectedStatusTab === 'ALL' || o.status === selectedStatusTab)
        .filter(o => {
            if (!searchQuery.trim()) return true;
            const q = searchQuery.toLowerCase();
            return (o.orderNumber || '').toLowerCase().includes(q) || (o.customerName || '').toLowerCase().includes(q);
        });

    return (
        <div className="space-y-8">
            {/* Page Header */}
            <div className="flex flex-col md:flex-row md:items-center justify-between gap-6">
                <div>
                    <h1 className="text-2xl font-bold text-slate-900 tracking-tight">Customer Orders</h1>
                    <p className="text-slate-500 text-sm">Fulfill confirmed client sales, record invoice payments, and track shipments.</p>
                </div>
                {canManageOrders && <Link to="/orders/new" className="btn-primary text-sm">
                    <Plus size={16} />
                    <span>New Order</span>
                </Link>}
            </div>

            {/* Status Filter Tabs */}
            <div className="w-full min-w-0 overflow-x-auto overscroll-x-contain pb-1">
              <div className="flex w-max min-w-full items-center gap-2">
                {statusTabs.map(tab => (
                    <button
                        key={tab.id}
                        type="button"
                        onClick={() => setSelectedStatusTab(tab.id)}
                        className={`px-3 py-1.5 rounded-xl text-xs font-semibold whitespace-nowrap transition-all flex items-center gap-2 ${
                            selectedStatusTab === tab.id
                                ? 'bg-teal text-white shadow-sm'
                                : 'bg-white text-slate-600 hover:bg-slate-50 border border-slate-200'
                        }`}
                    >
                        <span>{tab.label}</span>
                        <span className={`px-1.5 py-0.5 rounded-full text-[10px] font-bold ${
                            selectedStatusTab === tab.id ? 'bg-white/20 text-white' : 'bg-slate-100 text-slate-500'
                        }`}>
                            {tab.count}
                        </span>
                    </button>
                ))}
              </div>
            </div>

            {/* List Table Container */}
            <div className="bg-white rounded-2xl shadow-sm border border-slate-100 overflow-hidden">
                {/* Search Bar */}
                <div className="p-4 border-b border-slate-100">
                    <form onSubmit={(e) => e.preventDefault()} className="relative max-w-lg">
                        <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 text-slate-400" size={18} />
                        <input
                            type="text"
                            data-search-input="true"
                            aria-label="Search orders"
                            placeholder="Search by order # or customer name... (Press /)"
                            className="input-field pl-10 pr-9 py-2.5 text-sm"
                            value={searchQuery}
                            onChange={(e) => setSearchQuery(e.target.value)}
                        />
                        {searchQuery && searchQuery.length > 0 && (
                            <button
                                type="button"
                                onClick={() => setSearchQuery('')}
                                className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600 p-0.5 rounded transition-colors"
                                title="Clear search"
                                aria-label="Clear search"
                            >
                                <X size={16} />
                            </button>
                        )}
                    </form>
                </div>

                <div className="overflow-x-auto">
                    <table className="w-full text-left border-collapse">
                        <thead>
                            <tr className="bg-slate-50 border-b border-slate-100 text-slate-500 text-xxs font-bold uppercase tracking-wider">
                                <th className="px-6 py-4">Order Details</th>
                                <th className="px-6 py-4">Customer</th>
                                <th className="px-6 py-4">Fulfillment Schedule</th>
                                <th className="px-6 py-4">Order Financials</th>
                                <th className="px-6 py-4">Delivery status</th>
                                <th className="px-6 py-4 text-right">Actions</th>
                            </tr>
                        </thead>
                        <tbody className="divide-y divide-slate-100">
                            {loading ? (
                                <TableSkeleton rows={5} columns={6} label="Fetching order directory..." />
                            ) : error ? (
                                <tr>
                                    <td colSpan="6" className="px-6 py-12 text-center">
                                        <div className="flex flex-col items-center justify-center space-y-3">
                                            <AlertCircle className="w-8 h-8 text-amber-500" aria-hidden="true" />
                                            <div className="text-sm font-semibold text-slate-700">
                                                {!navigator.onLine ? 'Network disconnected. Please check your internet connection.' : 'Failed to fetch order directory.'}
                                            </div>
                                            <button
                                                type="button"
                                                onClick={() => fetchOrders(false)}
                                                className="btn-primary text-xs px-4 py-2"
                                            >
                                                <RotateCcw size={14} aria-hidden="true" /> Retry
                                            </button>
                                        </div>
                                    </td>
                                </tr>
                            ) : filteredOrders.length === 0 ? (
                                <tr>
                                    <td colSpan="6">
                                        <EmptyState
                                            icon={ShoppingBag}
                                            title="No customer orders found"
                                            description={searchQuery || selectedStatusTab !== 'ALL' ? 'No order records match your active search or status tab.' : 'Create a customer order or convert an accepted quotation.'}
                                            actionLabel={canManageOrders ? 'New Order' : undefined}
                                            actionTo={canManageOrders ? '/orders/new' : undefined}
                                            secondaryActionLabel={searchQuery || selectedStatusTab !== 'ALL' ? 'Reset filters' : undefined}
                                            onSecondaryAction={searchQuery || selectedStatusTab !== 'ALL' ? () => {
                                                setSearchQuery('');
                                                setSelectedStatusTab('ALL');
                                            } : undefined}
                                        />
                                    </td>
                                </tr>
                            ) : (
                                filteredOrders.map((o) => (
                                        <tr key={o.id} className="hover:bg-slate-50/50 transition-colors text-sm">
                                            <td className="px-6 py-4 font-bold text-slate-900">
                                                <div className="flex items-center space-x-3.5">
                                                    <div className="w-10 h-10 rounded-xl bg-slate-50 border border-slate-100 flex items-center justify-center text-slate-500">
                                                        <ShoppingBag size={18} />
                                                    </div>
                                                    <div>
                                                        {canManageOrders ? (
                                                            <Link to={`/orders/edit/${o.id}`} className="text-teal hover:underline font-extrabold">{formatOrderNumber(o.orderNumber)}</Link>
                                                        ) : (
                                                            <span className="font-extrabold">{formatOrderNumber(o.orderNumber)}</span>
                                                        )}
                                                        {o.quotationNumber && (
                                                            <div className="text-xxs text-slate-400 font-mono tracking-wider mt-0.5">Ref: {o.quotationNumber}</div>
                                                        )}
                                                    </div>
                                                </div>
                                            </td>
                                            <td className="px-6 py-4 font-bold text-slate-700">
                                                {o.customerName}
                                            </td>
                                            <td className="px-6 py-4 space-y-1">
                                                <div className="flex items-center text-xs text-slate-600 font-medium">
                                                    <ChevronRight size={12} className="mr-1 text-slate-400" />
                                                    Ordered: {o.orderDate}
                                                </div>
                                                <div className="flex items-center text-xxs text-slate-400">
                                                    <Truck size={12} className="mr-1.5" />
                                                    Ship: {o.deliveryDate || 'Unscheduled'}
                                                </div>
                                            </td>
                                            <td className="px-6 py-4">
                                                <div className="font-extrabold text-slate-950 tabular-nums">₹{o.total.toLocaleString()}</div>
                                                {(Number(o.balanceAmount || 0) > 0 || Number(o.paidAmount || 0) > 0 || Number(o.refundedAmount || 0) > 0) && (
                                                    <div className="text-[11px] text-slate-500 mt-0.5 tabular-nums">
                                                        Paid ₹{Number(o.paidAmount || 0).toLocaleString()} • Due ₹{Number(o.balanceAmount ?? o.total ?? 0).toLocaleString()}
                                                        {Number(o.refundedAmount || 0) > 0 ? ` • Refunded ₹${Number(o.refundedAmount).toLocaleString()}` : ''}
                                                    </div>
                                                )}
                                                <div className="inline-block mt-1">
                                                    <StatusPill status={o.paymentStatus} />
                                                </div>
                                            </td>
                                            <td className="px-6 py-4">
                                                <StatusPill status={o.status} />
                                                {canUpdateFulfillment && o.status !== 'CANCELLED' && (
                                                    <select
                                                        aria-label={`Update status for ${o.orderNumber}`}
                                                        className="mt-2 block w-full rounded-lg border border-slate-200 bg-white px-2 py-1 text-xs text-slate-700"
                                                        value={o.status}
                                                        disabled={updatingStatusId === o.id}
                                                        onChange={(event) => handleStatusChange(o.id, event.target.value)}
                                                    >
                                                        {['PENDING', 'CONFIRMED', 'PROCESSING', 'READY_TO_SHIP', 'SHIPPED', 'DELIVERED', 'CANCELLED'].map((status) => (
                                                            <option key={status} value={status}>{status}</option>
                                                        ))}
                                                    </select>
                                                )}
                                            </td>
                                            <td className="px-6 py-4 text-right">
                                                <div className="flex items-center justify-end space-x-1.5">
                                                    {canManageOrders && (
                                                        <>
                                                            <button
                                                                type="button"
                                                                onClick={() => handlePrintInvoice(o.id, o.orderNumber)}
                                                                title="Print Invoice"
                                                                className="p-2 text-slate-400 hover:text-teal hover:bg-slate-50 rounded-xl transition-all"
                                                            >
                                                                <Printer size={16} />
                                                            </button>
                                                            <button
                                                                type="button"
                                                                onClick={() => handleDownloadInvoice(o.id, o.orderNumber)}
                                                                title="Download Invoice PDF"
                                                                className="p-2 text-slate-400 hover:text-teal hover:bg-slate-50 rounded-xl transition-all"
                                                            >
                                                                <Download size={16} />
                                                            </button>
                                                        </>
                                                    )}
                                                    {canManageOrders && <Link
                                                        to={`/orders/edit/${o.id}`}
                                                        className="btn-secondary text-xs px-3.5 py-1.5 hover:text-teal rounded-xl transition-all font-semibold"
                                                    >
                                                        Manage
                                                    </Link>}
                                                </div>
                                            </td>
                                        </tr>
                                    ))
                            )}
                        </tbody>
                    </table>
                </div>
            </div>
        </div>
    );
};

export default OrderListPage;
