import { useState, useEffect } from 'react';
import { Link } from 'react-router-dom';
import { Plus, Search, Edit, Trash2, Truck, X, AlertCircle, RotateCcw, Download } from 'lucide-react';
import purchaseOrderService from '../../services/purchaseOrderService';
import toast from 'react-hot-toast';
import useKeyboardShortcuts from '../../hooks/useKeyboardShortcuts';
import { StatusPill } from '../../components/ui/StatusPill';
import { TableSkeleton } from '../../components/ui/TableSkeleton';
import { EmptyState } from '../../components/ui/EmptyState';

const PurchaseOrderListPage = () => {
    const [orders, setOrders] = useState([]);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState(null);
    const [searchQuery, setSearchQuery] = useState('');
    const [selectedDistributor, setSelectedDistributor] = useState('');
    const [receivingOrder, setReceivingOrder] = useState(null);
    const [isReceiving, setIsReceiving] = useState(false);

    useKeyboardShortcuts({
        onEscape: receivingOrder ? () => setReceivingOrder(null) : undefined,
    });

    useEffect(() => {
        fetchOrders();
    }, []);

    const fetchOrders = async () => {
        try {
            setLoading(true);
            setError(null);
            const response = await purchaseOrderService.getAllPurchaseOrders(0, 100);
            setOrders(response.content || response || []);
        } catch (err) {
            const message = err.response?.data?.message || 'Failed to fetch purchase orders. Please try again.';
            setError(message);
            setOrders([]);
            toast.error(message);
            console.error(err);
        } finally {
            setLoading(false);
        }
    };

    const handleDownloadPdf = async (order) => {
        try {
            const blobData = await purchaseOrderService.downloadPdf(order.id);
            const url = window.URL.createObjectURL(new Blob([blobData], { type: 'application/pdf' }));
            const link = document.createElement('a');
            link.href = url;
            link.setAttribute('download', `po-${order.poNumber || order.id}.pdf`);
            document.body.appendChild(link);
            link.click();
            link.remove();
            window.URL.revokeObjectURL(url);
            toast.success('Purchase Order PDF downloaded');
        } catch (err) {
            toast.error(err.response?.data?.message || 'Failed to download PO PDF');
        }
    };

    const handleDelete = async (id) => {
        if (window.confirm('Are you sure you want to delete this purchase order?')) {
            try {
                await purchaseOrderService.deletePurchaseOrder(id);
                toast.success('Purchase order deleted successfully');
                fetchOrders();
            } catch (error) {
                toast.error('Failed to delete purchase order');
            }
        }
    };

    const handleOpenReceiveModal = (order) => {
        setReceivingOrder(order);
    };

    const handleConfirmReceive = async () => {
        if (!receivingOrder) return;
        try {
            setIsReceiving(true);
            await purchaseOrderService.receivePurchaseOrder(receivingOrder.id);
            toast.success(`Purchase Order ${receivingOrder.poNumber} received and inventory updated successfully!`);
            setReceivingOrder(null);
            fetchOrders();
        } catch (error) {
            toast.error(error.response?.data?.message || 'Failed to receive purchase order');
        } finally {
            setIsReceiving(false);
        }
    };

    const getPaymentStatusText = (balanceAmount, totalAmount) => {
        if (totalAmount === 0) return 'Unpaid';
        if (balanceAmount === 0) return 'Paid';
        if (balanceAmount > 0 && balanceAmount < totalAmount) return 'Partial';
        return 'Unpaid';
    };

    const uniqueDistributors = Array.from(new Set(orders.map(o => o.distributorName).filter(Boolean))).sort();

    const filteredOrders = orders.filter(order => {
        const matchesSearch = !searchQuery.trim() || (
            (order.poNumber && order.poNumber.toLowerCase().includes(searchQuery.toLowerCase())) ||
            (order.distributorName && order.distributorName.toLowerCase().includes(searchQuery.toLowerCase()))
        );
        const matchesDistributor = !selectedDistributor || order.distributorName === selectedDistributor;
        return matchesSearch && matchesDistributor;
    });

    return (
        <div className="space-y-6">
            <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
                <div>
                    <h1 className="text-2xl font-bold text-gray-900">Purchase Orders</h1>
                    <p className="text-gray-500">Manage your orders to distributors and inventory receiving.</p>
                </div>
                <Link
                    to="/purchase-orders/new"
                    aria-label="Create Purchase Order"
                    className="btn-primary text-sm"
                >
                    <Plus size={18} aria-hidden="true" />
                    <span>Create Full PO</span>
                </Link>
            </div>

            <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
                <div className="p-4 border-b border-slate-200 flex flex-col sm:flex-row gap-4 justify-between items-center">
                    <div className="relative flex-1 w-full">
                        <Search className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-400" size={18} aria-hidden="true" />
                        <input
                            type="text"
                            data-search-input="true"
                            aria-label="Search purchase orders"
                            placeholder="Search by PO Number or Distributor... (Press /)"
                            className="input-field pl-10 pr-9 py-2 text-sm"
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
                                <X size={16} aria-hidden="true" />
                            </button>
                        )}
                    </div>
                    <div className="flex items-center gap-2 w-full sm:w-auto">
                        <span className="text-xs font-medium text-slate-600 whitespace-nowrap">Distributor:</span>
                        <select
                            value={selectedDistributor}
                            aria-label="Filter purchase orders by distributor"
                            onChange={(e) => setSelectedDistributor(e.target.value)}
                            className="px-3 py-2 border border-slate-200 rounded-xl text-xs font-medium bg-white outline-none focus:ring-2 focus:ring-[#0F766E]/25 focus:border-[#0F766E]"
                        >
                            <option value="">All Distributors</option>
                            {uniqueDistributors.map((d) => (
                                <option key={d} value={d}>{d}</option>
                            ))}
                        </select>
                    </div>
                </div>

                <div className="overflow-x-auto">
                    <table className="w-full text-left">
                        <thead className="bg-[#F8FAFC] text-slate-600 text-xs font-bold uppercase tracking-wider border-b border-slate-200">
                            <tr>
                                <th className="px-6 py-4">PO Details</th>
                                <th className="px-6 py-4">Distributor</th>
                                <th className="px-6 py-4">Status</th>
                                <th className="px-6 py-4">Payment</th>
                                <th className="px-6 py-4">Amount</th>
                                <th className="px-6 py-4 text-right">Actions</th>
                            </tr>
                        </thead>
                        <tbody className="divide-y divide-slate-100">
                            {loading ? (
                                <TableSkeleton rows={5} columns={6} label="Loading purchase orders..." />
                            ) : error ? (
                                <tr>
                                    <td colSpan="6" className="px-6 py-12 text-center">
                                        <div role="alert" className="flex flex-col items-center justify-center space-y-3">
                                            <AlertCircle className="w-8 h-8 text-rose-500" aria-hidden="true" />
                                            <div className="text-sm font-semibold text-slate-800">{error}</div>
                                            <button
                                                type="button"
                                                onClick={fetchOrders}
                                                className="btn-primary text-xs px-4 py-2 inline-flex items-center gap-1.5"
                                            >
                                                <RotateCcw size={14} aria-hidden="true" />
                                                <span>Retry</span>
                                            </button>
                                        </div>
                                    </td>
                                </tr>
                            ) : filteredOrders.length === 0 ? (
                                <tr>
                                    <td colSpan="6">
                                        <EmptyState
                                            icon={Truck}
                                            title="No purchase orders found"
                                            description={searchQuery || selectedDistributor ? 'No purchase orders matched your active filters.' : 'Create a supplier purchase order to replenish stock.'}
                                            actionLabel="Create Full PO"
                                            actionTo="/purchase-orders/new"
                                            secondaryActionLabel={searchQuery || selectedDistributor ? 'Reset filters' : undefined}
                                            onSecondaryAction={searchQuery || selectedDistributor ? () => {
                                                setSearchQuery('');
                                                setSelectedDistributor('');
                                            } : undefined}
                                        />
                                    </td>
                                </tr>
                            ) : (
                                filteredOrders.map((order) => {
                                    const isReceived = order.status === 'RECEIVED';
                                    const isCancelled = order.status === 'CANCELLED';

                                    return (
                                        <tr key={order.id} className="hover:bg-[#F8FAFC] transition-colors">
                                            <td className="px-6 py-4">
                                                <div className="font-semibold text-slate-900">{order.poNumber}</div>
                                                <div className="text-sm text-slate-500">{order.orderDate ? new Date(order.orderDate).toLocaleDateString() : '—'}</div>
                                            </td>
                                            <td className="px-6 py-4">
                                                <div className="text-sm font-medium text-slate-900">{order.distributorName}</div>
                                            </td>
                                            <td className="px-6 py-4">
                                                <StatusPill label={order.status ? order.status.replace(/_/g, ' ') : 'DRAFT'} />
                                            </td>
                                            <td className="px-6 py-4">
                                                <StatusPill label={getPaymentStatusText(order.balanceAmount, order.total)} />
                                            </td>
                                            <td className="px-6 py-4 tabular-nums">
                                                <div className="font-semibold text-slate-900">₹{(order.total || 0).toLocaleString('en-IN', { minimumFractionDigits: 2 })}</div>
                                                {order.balanceAmount > 0 && (
                                                    <div className="text-xs text-[#DC2626]">Bal: ₹{(order.balanceAmount || 0).toLocaleString('en-IN', { minimumFractionDigits: 2 })}</div>
                                                )}
                                            </td>
                                            <td className="px-6 py-4 text-right">
                                                <div className="flex items-center justify-end space-x-2">
                                                    {!isReceived && !isCancelled && (
                                                        <button
                                                            type="button"
                                                            onClick={() => handleOpenReceiveModal(order)}
                                                            className="px-2.5 py-1 text-xs font-semibold text-[#059669] bg-[#ECFDF5] hover:bg-emerald-100 border border-[#A7F3D0] rounded-lg transition-colors flex items-center gap-1"
                                                            title="Receive Purchase Order and update inventory"
                                                            aria-label="Receive Purchase Order"
                                                        >
                                                            <Truck size={14} aria-hidden="true" />
                                                            <span>Receive</span>
                                                        </button>
                                                    )}
                                                    <button
                                                        type="button"
                                                        onClick={() => handleDownloadPdf(order)}
                                                        className="p-1.5 text-slate-500 hover:text-[#0F766E] hover:bg-[#F0FDFA] transition-colors rounded-lg"
                                                        title="Download PO PDF"
                                                        aria-label={`Download PDF for ${order.poNumber}`}
                                                    >
                                                        <Download size={18} aria-hidden="true" />
                                                    </button>
                                                    <Link
                                                        to={`/purchase-orders/edit/${order.id}`}
                                                        className="p-1.5 text-slate-500 hover:text-[#0F766E] hover:bg-[#F0FDFA] transition-colors rounded-lg"
                                                        title="Edit / View"
                                                        aria-label="Edit Purchase Order"
                                                    >
                                                        <Edit size={18} aria-hidden="true" />
                                                    </Link>
                                                    <button
                                                        type="button"
                                                        onClick={() => handleDelete(order.id)}
                                                        className="p-1.5 text-slate-500 hover:text-[#DC2626] hover:bg-[#FEF2F2] transition-colors rounded-lg"
                                                        title="Delete"
                                                        aria-label="Delete Purchase Order"
                                                    >
                                                        <Trash2 size={18} aria-hidden="true" />
                                                    </button>
                                                </div>
                                            </td>
                                        </tr>
                                    );
                                })
                            )}
                        </tbody>
                    </table>
                </div>
            </div>

            {/* Receive Confirmation Modal */}
            {receivingOrder && (
                <div
                    className="fixed inset-0 bg-slate-900/50 backdrop-blur-sm z-50 flex items-center justify-center p-4"
                    role="dialog"
                    aria-modal="true"
                    aria-label={`Receive Purchase Order ${receivingOrder.poNumber}`}
                >
                    <div className="bg-white rounded-2xl border border-slate-200 shadow-xl max-w-md w-full p-6 space-y-5">
                        <div className="flex justify-between items-start">
                            <div className="flex items-center space-x-3">
                                <div className="p-2.5 bg-emerald-100 text-emerald-700 rounded-lg">
                                    <Truck size={24} />
                                </div>
                                <div>
                                    <h3 className="text-lg font-bold text-gray-900">Receive Purchase Order</h3>
                                    <p className="text-xs text-gray-500">{receivingOrder.poNumber}</p>
                                </div>
                            </div>
                            <button
                                onClick={() => setReceivingOrder(null)}
                                className="text-gray-400 hover:text-gray-600 p-1 rounded-lg"
                                aria-label="Close"
                            >
                                <X size={20} />
                            </button>
                        </div>

                        <div className="bg-gray-50 rounded-lg p-4 space-y-2.5 text-sm border border-gray-100">
                            <div className="flex justify-between">
                                <span className="text-gray-500">Distributor:</span>
                                <span className="font-semibold text-gray-800">{receivingOrder.distributorName}</span>
                            </div>
                            <div className="flex justify-between">
                                <span className="text-gray-500">Total PO Amount:</span>
                                <span className="font-semibold text-gray-800">₹{(receivingOrder.total || 0).toLocaleString('en-IN', { minimumFractionDigits: 2 })}</span>
                            </div>
                            <div className="flex justify-between">
                                <span className="text-gray-500">Items Count:</span>
                                <span className="font-semibold text-gray-800">{receivingOrder.items?.length || 0} line items</span>
                            </div>
                            <div className="p-3 bg-emerald-50 text-emerald-800 rounded border border-emerald-100 text-xs mt-2">
                                <strong>Inventory Impact:</strong> All line item quantities will be atomically added to product stock in the catalogue, and distributor balance will be updated.
                            </div>
                        </div>

                        <div className="flex justify-end space-x-3 pt-2">
                            <button
                                type="button"
                                onClick={() => setReceivingOrder(null)}
                                disabled={isReceiving}
                                className="px-4 py-2 border border-gray-300 rounded-lg text-sm font-medium text-gray-700 hover:bg-gray-50 transition-colors"
                            >
                                Cancel
                            </button>
                            <button
                                type="button"
                                onClick={handleConfirmReceive}
                                disabled={isReceiving}
                                className="px-4 py-2 bg-emerald-600 hover:bg-emerald-700 text-white rounded-lg text-sm font-bold shadow-sm hover:shadow transition-all flex items-center gap-2"
                            >
                                <Truck size={16} />
                                {isReceiving ? 'Processing Stock Intake...' : 'Confirm & Receive'}
                            </button>
                        </div>
                    </div>
                </div>
            )}
        </div>
    );
};

export default PurchaseOrderListPage;
