import { useState, useEffect } from 'react';
import { Link } from 'react-router-dom';
import { Plus, Search, Edit, Trash2, ArrowUpRight } from 'lucide-react';
import distributorPaymentService from '../../services/distributorPaymentService';
import toast from 'react-hot-toast';
import { StatusPill } from '../../components/ui/StatusPill';
import { TableSkeleton } from '../../components/ui/TableSkeleton';
import { EmptyState } from '../../components/ui/EmptyState';

const DistributorPaymentListPage = () => {
    const [payments, setPayments] = useState([]);
    const [loading, setLoading] = useState(true);
    const [searchQuery, setSearchQuery] = useState('');

    useEffect(() => {
        fetchPayments();
    }, []);

    const fetchPayments = async () => {
        try {
            setLoading(true);
            const response = await distributorPaymentService.getAllPayments(0, 100);
            setPayments(response.content);
        } catch (error) {
            toast.error('Failed to fetch distributor payments');
            console.error(error);
        } finally {
            setLoading(false);
        }
    };

    const handleDelete = async (id) => {
        if (window.confirm('Are you sure you want to delete this payment? This will revert the distributor balance and purchase order paid amounts.')) {
            try {
                await distributorPaymentService.deletePayment(id);
                toast.success('Payment deleted successfully');
                fetchPayments();
            } catch (error) {
                toast.error('Failed to delete payment');
            }
        }
    };

    const getPaymentMethodTone = (method) => {
        switch (method) {
            case 'CASH': return 'success';
            case 'BANK_TRANSFER': return 'info';
            case 'UPI': return 'info';
            case 'CHEQUE': return 'warning';
            default: return 'neutral';
        }
    };

    // Very basic client-side filtering
    const filteredPayments = payments.filter(payment =>
        (payment.paymentNumber && payment.paymentNumber.toLowerCase().includes(searchQuery.toLowerCase())) ||
        (payment.distributorName && payment.distributorName.toLowerCase().includes(searchQuery.toLowerCase())) ||
        (payment.referenceNumber && payment.referenceNumber.toLowerCase().includes(searchQuery.toLowerCase()))
    );

    return (
        <div className="space-y-6">
            <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
                <div>
                    <h1 className="text-2xl font-bold text-gray-900">Distributor Payments</h1>
                    <p className="text-gray-500">Manage payments made to your suppliers.</p>
                </div>
                <Link
                    to="/distributor-payments/new"
                    aria-label="Record Distributor Payment"
                    className="btn-primary text-sm"
                >
                    <Plus size={18} aria-hidden="true" />
                    <span>Record Payment</span>
                </Link>
            </div>

            <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
                <div className="p-4 border-b border-slate-200 flex flex-col md:flex-row gap-4">
                    <div className="relative flex-1">
                        <Search className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-400" size={18} aria-hidden="true" />
                        <input
                            type="text"
                            data-search-input="true"
                            aria-label="Search distributor payments"
                            placeholder="Search by Payment #, Distributor, or Reference... (Press /)"
                            className="input-field pl-10 pr-4 py-2 text-sm"
                            value={searchQuery}
                            onChange={(e) => setSearchQuery(e.target.value)}
                        />
                    </div>
                </div>

                <div className="overflow-x-auto">
                    <table className="w-full text-left">
                        <thead className="bg-[#F8FAFC] text-slate-600 text-xs font-bold uppercase tracking-wider border-b border-slate-200">
                            <tr>
                                <th className="px-6 py-4">Payment Info</th>
                                <th className="px-6 py-4">Distributor & PO</th>
                                <th className="px-6 py-4">Method & Ref</th>
                                <th className="px-6 py-4">Amount</th>
                                <th className="px-6 py-4 text-right">Actions</th>
                            </tr>
                        </thead>
                        <tbody className="divide-y divide-slate-100">
                            {loading ? (
                                <TableSkeleton rows={5} columns={5} label="Loading distributor payments..." />
                            ) : filteredPayments.length === 0 ? (
                                <tr>
                                    <td colSpan="5">
                                        <EmptyState
                                            icon={ArrowUpRight}
                                            title="No supplier payments found"
                                            description={searchQuery ? 'Try clearing your search filter.' : 'Record a payout against an existing purchase order.'}
                                            actionLabel="Record Payment"
                                            actionTo="/distributor-payments/new"
                                            secondaryActionLabel={searchQuery ? 'Clear search' : undefined}
                                            onSecondaryAction={searchQuery ? () => setSearchQuery('') : undefined}
                                        />
                                    </td>
                                </tr>
                            ) : (
                                filteredPayments.map((payment) => (
                                    <tr key={payment.id} className="hover:bg-[#F8FAFC] transition-colors">
                                        <td className="px-6 py-4">
                                            <div className="font-semibold text-slate-900">{payment.paymentNumber}</div>
                                            <div className="text-sm text-slate-500">{new Date(payment.paymentDate).toLocaleDateString()}</div>
                                        </td>
                                        <td className="px-6 py-4">
                                            <div className="text-sm font-medium text-slate-900">{payment.distributorName}</div>
                                            {payment.poNumber && (
                                                <div className="text-xs text-[#0F766E] font-medium">For PO: {payment.poNumber}</div>
                                            )}
                                        </td>
                                        <td className="px-6 py-4">
                                            <div className="mb-1">
                                                <StatusPill label={payment.paymentMethod.replace('_', ' ')} type={getPaymentMethodTone(payment.paymentMethod)} />
                                            </div>
                                            <div className="text-xs text-slate-500">{payment.referenceNumber || 'N/A'}</div>
                                        </td>
                                        <td className="px-6 py-4 font-bold text-[#DC2626] tabular-nums flex items-center">
                                            <ArrowUpRight size={14} className="mr-1" aria-hidden="true" />
                                            ₹{payment.amount?.toLocaleString('en-IN', { minimumFractionDigits: 2 })}
                                        </td>
                                        <td className="px-6 py-4 text-right">
                                            <div className="flex items-center justify-end space-x-2">
                                                <Link
                                                    to={`/distributor-payments/edit/${payment.id}`}
                                                    className="p-1.5 text-slate-500 hover:text-[#0F766E] hover:bg-[#F0FDFA] transition-colors rounded-lg"
                                                    title="View Detail"
                                                    aria-label={`View payment ${payment.paymentNumber}`}
                                                >
                                                    <Edit size={18} aria-hidden="true" />
                                                </Link>
                                                <button
                                                    type="button"
                                                    onClick={() => handleDelete(payment.id)}
                                                    className="p-1.5 text-slate-500 hover:text-[#DC2626] hover:bg-[#FEF2F2] transition-colors rounded-lg"
                                                    title="Revert Payment"
                                                    aria-label={`Revert payment ${payment.paymentNumber}`}
                                                >
                                                    <Trash2 size={18} aria-hidden="true" />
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
        </div>
    );
};

export default DistributorPaymentListPage;
