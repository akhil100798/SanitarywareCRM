import { useState, useEffect } from 'react';
import { Search, CreditCard, Calendar, User, ShoppingBag, MessageCircle, X, Download, Printer, Plus, AlertCircle, RotateCcw } from 'lucide-react';
import { Link } from 'react-router-dom';
import paymentService from '../../services/paymentService';
import { settingsService } from '../../services/settingsService';
import { useAuthStore } from '../../store/authStore';
import { filterPayments } from '../../utils/paymentSearch';
import toast from 'react-hot-toast';
import useKeyboardShortcuts from '../../hooks/useKeyboardShortcuts';
import { StatusPill } from '../../components/ui/StatusPill';
import { TableSkeleton } from '../../components/ui/TableSkeleton';
import { EmptyState } from '../../components/ui/EmptyState';

const PaymentListPage = () => {
    const user = useAuthStore((state) => state.user);
    const [payments, setPayments] = useState([]);
    const [storeSettings, setStoreSettings] = useState(null);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState(null);
    const [searchQuery, setSearchQuery] = useState('');
    const [methodFilter, setMethodFilter] = useState('ALL');
    const [activeReceiptModal, setActiveReceiptModal] = useState(null);

    useKeyboardShortcuts({
        onEscape: activeReceiptModal ? () => setActiveReceiptModal(null) : undefined,
    });

    useEffect(() => {
        fetchPayments();
        settingsService.get().then((res) => setStoreSettings(res?.data || null)).catch(() => {});
    }, []);

    const fetchPayments = async () => {
        try {
            setLoading(true);
            setError(null);
            const response = await paymentService.getAll();
            setPayments(Array.isArray(response.data) ? response.data : []);
        } catch (err) {
            const message = err.response?.data?.message || 'Failed to fetch payments. Please try again.';
            setError(message);
            setPayments([]);
            toast.error(message);
        } finally {
            setLoading(false);
        }
    };

    const handleSendWhatsApp = async (id, paymentNumber) => {
        const toastId = toast.loading(`Sending WhatsApp receipt for ${paymentNumber}...`);
        try {
            const response = await paymentService.sendWhatsApp(id, {});
            if (response.data.status === 'SENT') {
                toast.success('Payment receipt dispatched via WhatsApp!', { id: toastId });
            } else if (response.data.status === 'SIMULATED') {
                toast.success('Sandbox mode: Receipt notification simulated successfully!', { id: toastId });
            } else {
                toast.error(response.data.detail || 'WhatsApp transmission failed', { id: toastId });
            }
        } catch (error) {
            toast.error(error.response?.data?.message || 'Failed to send WhatsApp receipt', { id: toastId });
        }
    };

    const searchedPayments = filterPayments(payments, searchQuery);
    const filteredPayments = searchedPayments.filter((p) => {
        if (methodFilter === 'ALL') return true;
        const method = p.paymentMethod?.toUpperCase();
        if (methodFilter === 'CARD') {
            return ['CARD', 'CREDIT_CARD', 'DEBIT_CARD'].includes(method);
        }
        return method === methodFilter;
    });

    const handleExportCsv = () => {
        if (!filteredPayments || filteredPayments.length === 0) {
            toast.error('No payments to export');
            return;
        }

        const escapeCell = (val) => {
            if (val === null || val === undefined) return '""';
            const str = String(val).replace(/"/g, '""');
            return `"${str}"`;
        };

        const headers = ['Receipt Number', 'Order Number', 'Customer', 'Date', 'Amount', 'Payment Method', 'Reference Number', 'Received By', 'Notes'];
        const rows = filteredPayments.map((p) => [
            escapeCell(p.paymentNumber || `REC-${p.id}`), // BUG-133: Exports formatted receipt number
            escapeCell(p.orderNumber || ''),
            escapeCell(p.customerName || ''),
            escapeCell(p.paymentDate || ''),
            escapeCell(p.amount != null ? Number(p.amount).toFixed(2) : '0.00'),
            escapeCell(p.paymentMethod || ''),
            escapeCell(p.referenceNumber || ''),
            escapeCell(p.receivedByName || ''),
            escapeCell(p.notes || '')
        ]);

        const csvContent = [headers.map(h => `"${h}"`).join(','), ...rows.map(r => r.join(','))].join('\r\n');
        const blob = new Blob([csvContent], { type: 'text/csv;charset=utf-8;' });
        const url = URL.createObjectURL(blob);
        const link = document.createElement('a');
        link.href = url;
        link.setAttribute('download', `payments_export_${new Date().toISOString().split('T')[0]}.csv`);
        document.body.appendChild(link);
        link.click();
        document.body.removeChild(link);
        URL.revokeObjectURL(url);
        toast.success(`Exported ${filteredPayments.length} payment records`);
    };

    const handlePrintReceipt = (payment) => {
        setActiveReceiptModal(payment);
    };

    return (
        <div className="space-y-6">
            <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
                <div>
                    <div className="flex items-center gap-3">
                        <h1 className="text-2xl font-bold text-gray-900">Payments</h1>
                        <span className="px-2.5 py-1 bg-slate-100 text-slate-700 text-xs font-semibold rounded-full border border-slate-200">
                            {filteredPayments.length} {filteredPayments.length === 1 ? 'record' : 'records'}
                        </span>
                    </div>
                    <p className="text-gray-500">Track and manage customer payments and receipts.</p>
                </div>
                <div className="flex items-center gap-2">
                    <Link to="/payments/new" className="btn-primary text-xs px-3.5 py-2 inline-flex items-center gap-1.5">
                        <Plus size={14} />
                        <span>Record Payment</span>
                    </Link>
                    <button
                        type="button"
                        onClick={handleExportCsv}
                        className="btn-secondary text-xs px-3.5 py-2 inline-flex items-center gap-1.5"
                        title="Export filtered payments to CSV"
                    >
                        <Download size={14} />
                        <span>Export CSV</span>
                    </button>
                </div>
            </div>

            <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
                <div className="p-4 border-b border-slate-200 flex flex-col sm:flex-row gap-4 justify-between items-center">
                    <div className="relative flex-1 w-full">
                        <Search className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-400" size={18} aria-hidden="true" />
                        <input
                            type="text"
                            data-search-input="true"
                            aria-label="Search payments"
                            placeholder="Search by customer, payment #, order, notes... (Press /)"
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
                        <span className="text-xs font-medium text-slate-600 whitespace-nowrap">Method:</span>
                        <select
                            value={methodFilter}
                            aria-label="Filter payments by method"
                            onChange={(e) => setMethodFilter(e.target.value)}
                            className="px-3 py-2 border border-slate-200 rounded-xl text-xs font-medium bg-white outline-none focus:ring-2 focus:ring-[#0F766E]/25 focus:border-[#0F766E]"
                        >
                            <option value="ALL">All Methods</option>
                            <option value="CASH">Cash</option>
                            <option value="UPI">UPI</option>
                            <option value="CARD">Card</option>
                            <option value="CHEQUE">Cheque</option>
                            <option value="BANK_TRANSFER">Bank Transfer</option>
                        </select>
                    </div>
                </div>

                <div className="overflow-x-auto">
                    <table className="w-full text-left table-auto">
                        <thead className="bg-gray-50 text-gray-600 text-[11px] font-bold uppercase tracking-wide">
                            <tr>
                                <th className="px-2.5 py-3">Receipt #</th>
                                <th className="px-2.5 py-3">Order #</th>
                                <th className="px-2.5 py-3">Customer</th>
                                <th className="px-2.5 py-3 whitespace-nowrap">Date</th>
                                <th className="px-2.5 py-3">Amount</th>
                                <th className="px-2.5 py-3">Method</th>
                                <th className="px-2.5 py-3">Notes</th>
                                <th className="px-2.5 py-3">Received By</th>
                                <th className="px-2.5 py-3 text-right">Actions</th>
                            </tr>
                        </thead>
                        <tbody className="divide-y divide-slate-100">
                            {loading ? (
                                <TableSkeleton rows={5} columns={9} label="Loading payments..." />
                            ) : error ? (
                                <tr>
                                    <td colSpan="9" className="px-6 py-12 text-center">
                                        <div role="alert" className="flex flex-col items-center justify-center space-y-3">
                                            <AlertCircle className="w-8 h-8 text-rose-500" aria-hidden="true" />
                                            <div className="text-sm font-semibold text-slate-800">{error}</div>
                                            <button
                                                type="button"
                                                onClick={fetchPayments}
                                                className="btn-primary text-xs px-4 py-2 inline-flex items-center gap-1.5"
                                            >
                                                <RotateCcw size={14} aria-hidden="true" />
                                                <span>Retry</span>
                                            </button>
                                        </div>
                                    </td>
                                </tr>
                            ) : filteredPayments.length === 0 ? (
                                <tr>
                                    <td colSpan="9">
                                        <EmptyState
                                            icon={CreditCard}
                                            title="No payments found"
                                            description={searchQuery || methodFilter !== 'ALL' ? 'No payment receipts matched your search or method filter.' : 'Recorded customer payments will appear here.'}
                                            secondaryActionLabel={searchQuery || methodFilter !== 'ALL' ? 'Reset filters' : undefined}
                                            onSecondaryAction={searchQuery || methodFilter !== 'ALL' ? () => {
                                                setSearchQuery('');
                                                setMethodFilter('ALL');
                                            } : undefined}
                                        />
                                    </td>
                                </tr>
                            ) : (
                                filteredPayments.map((p) => (
                                    <tr key={p.id} className="hover:bg-[#F8FAFC] transition-colors text-xs">
                                        <td className="px-2.5 py-2.5 whitespace-nowrap">
                                             <div className="flex items-center">
                                                 <CreditCard size={14} className="text-slate-400 mr-1 shrink-0" aria-hidden="true" />
                                                 <span className="font-semibold text-slate-900">{p.paymentNumber}</span>
                                             </div>
                                         </td>
                                         <td className="px-2.5 py-2.5 whitespace-nowrap">
                                             <div className="flex items-center text-[#0F766E]">
                                                 <ShoppingBag size={13} className="mr-1 shrink-0" aria-hidden="true" />
                                                 <span className="font-semibold">{p.orderNumber}</span>
                                             </div>
                                         </td>
                                         <td className="px-2.5 py-2.5 text-slate-800 font-medium truncate max-w-[115px]" title={p.customerName || ''}>
                                             {p.customerName || '—'}
                                         </td>
                                         <td className="px-2.5 py-2.5 text-slate-600 whitespace-nowrap">
                                             <div className="flex items-center">
                                                 <Calendar size={12} className="mr-1 shrink-0" aria-hidden="true" /> {p.paymentDate}
                                             </div>
                                         </td>
                                         <td className="px-2.5 py-2.5 font-bold text-[#059669] tabular-nums whitespace-nowrap">
                                             ₹{p.amount != null ? Number(p.amount).toLocaleString('en-IN', { minimumFractionDigits: 2 }) : '0.00'}
                                         </td>
                                         <td className="px-2.5 py-2.5 whitespace-nowrap">
                                             <StatusPill label={p.paymentMethod} type={p.paymentMethod === 'CASH' ? 'success' : p.paymentMethod === 'CHEQUE' ? 'warning' : 'info'} />
                                         </td>
                                         <td className="px-2.5 py-2.5 text-gray-500 max-w-[100px] truncate" title={p.notes || ''}>
                                             {p.notes || '—'}
                                         </td>
                                         <td className="px-2.5 py-2.5 text-gray-600 whitespace-nowrap">
                                             <div className="flex items-center truncate max-w-[100px]" title={p.receivedByName || ''}>
                                                 <User size={12} className="mr-1 shrink-0" /> {p.receivedByName || '—'}
                                             </div>
                                         </td>
                                         <td className="px-2.5 py-2.5 text-right whitespace-nowrap">
                                             <div className="flex items-center justify-end gap-1">
                                                 <button
                                                     onClick={() => handlePrintReceipt(p)}
                                                     title="Print Payment Receipt"
                                                     className="inline-flex items-center gap-1 px-2 py-1 text-[11px] font-semibold text-slate-700 bg-slate-100 hover:bg-slate-200 rounded-lg transition-colors border border-slate-200"
                                                 >
                                                     <Printer size={12} />
                                                     Print
                                                 </button>
                                                 <button
                                                     onClick={() => handleSendWhatsApp(p.id, p.paymentNumber)}
                                                     title="Send WhatsApp Receipt"
                                                     className="inline-flex items-center gap-1 px-2 py-1 text-[11px] font-semibold text-emerald-700 bg-emerald-50 hover:bg-emerald-100 rounded-lg transition-colors border border-emerald-200"
                                                 >
                                                     <MessageCircle size={12} />
                                                     WhatsApp
                                                 </button>
                                             </div>
                                         </td>
                                     </tr>
                                ))
                            )}
                        </tbody>
                    </table>
                </div>
            </div>

            {/* Formal Payment Receipt Print Modal (BUG-130: Header includes Store GSTIN) */}
            {activeReceiptModal && (
                <div
                    className="fixed inset-0 bg-slate-900/50 backdrop-blur-sm z-50 flex items-center justify-center p-4"
                    role="dialog"
                    aria-modal="true"
                    aria-label={`Payment Receipt ${activeReceiptModal.paymentNumber}`}
                >
                    <div className="bg-white rounded-2xl max-w-lg w-full p-6 shadow-2xl border border-slate-100 space-y-4">
                        <div className="flex items-center justify-between border-b border-slate-100 pb-3">
                            <h3 className="text-base font-bold text-slate-900">Payment Receipt</h3>
                            <button
                                type="button"
                                onClick={() => setActiveReceiptModal(null)}
                                className="p-1 rounded-lg hover:bg-slate-100 text-slate-400 hover:text-slate-600"
                            >
                                <X size={18} />
                            </button>
                        </div>
                        <div id="payment-receipt-print-area" className="p-4 border border-dashed border-slate-200 rounded-xl space-y-3 bg-slate-50/50 text-xs">
                            <div className="text-center border-b border-slate-200 pb-2">
                                <h4 className="font-bold text-sm text-slate-900 uppercase">
                                    {storeSettings?.companyName || user?.storeName || 'PravahDesk CRM'}
                                </h4>
                                {(storeSettings?.address || storeSettings?.city || storeSettings?.state) && (
                                    <p className="text-slate-500">
                                        {[storeSettings.address, storeSettings.city, storeSettings.state, storeSettings.pincode]
                                            .filter(Boolean)
                                            .join(', ')}
                                    </p>
                                )}
                                {storeSettings?.gstNumber && (
                                    <p className="font-bold text-slate-700 mt-0.5">GSTIN: {storeSettings.gstNumber}</p>
                                )}
                            </div>
                            <div className="grid grid-cols-2 gap-2 text-slate-700">
                                <div><span className="text-slate-400">Receipt #:</span> <strong>{activeReceiptModal.paymentNumber}</strong></div>
                                <div><span className="text-slate-400">Order #:</span> <strong>{activeReceiptModal.orderNumber}</strong></div>
                                <div><span className="text-slate-400">Date:</span> {activeReceiptModal.paymentDate}</div>
                                <div><span className="text-slate-400">Method:</span> {activeReceiptModal.paymentMethod}</div>
                                <div className="col-span-2"><span className="text-slate-400">Customer:</span> <strong>{activeReceiptModal.customerName || 'Direct Customer'}</strong></div>
                                {activeReceiptModal.referenceNumber && (
                                    <div className="col-span-2"><span className="text-slate-400">Ref / Txn #:</span> {activeReceiptModal.referenceNumber}</div>
                                )}
                                {activeReceiptModal.notes && (
                                    <div className="col-span-2"><span className="text-slate-400">Notes:</span> {activeReceiptModal.notes}</div>
                                )}
                            </div>
                            <div className="border-t border-slate-200 pt-2 flex items-center justify-between text-sm">
                                <span className="font-bold text-slate-900">Amount Received:</span>
                                <span className="font-extrabold text-emerald-700 text-base">₹{Number(activeReceiptModal.amount || 0).toLocaleString('en-IN', { minimumFractionDigits: 2 })}</span>
                            </div>
                            <div className="text-right text-xxs text-slate-400 pt-1">
                                Received by: {activeReceiptModal.receivedByName || 'Authorized Cashier'}
                            </div>
                        </div>
                        <div className="flex justify-end gap-2 pt-2 border-t border-slate-100">
                            <button
                                type="button"
                                onClick={() => setActiveReceiptModal(null)}
                                className="btn-secondary text-xs px-4 py-2"
                            >
                                Close
                            </button>
                            <button
                                type="button"
                                onClick={() => {
                                    window.print();
                                }}
                                className="btn-primary text-xs px-4 py-2 inline-flex items-center gap-1.5"
                            >
                                <Printer size={14} />
                                Print Receipt
                            </button>
                        </div>
                    </div>
                </div>
            )}
        </div>
    );
};

export default PaymentListPage;
