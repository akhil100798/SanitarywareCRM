import { useEffect, useMemo, useState } from 'react';
import { RotateCcw, X } from 'lucide-react';
import toast from 'react-hot-toast';
import orderService from '../services/orderService';

const REFUND_METHODS = [
    { label: 'Cash', value: 'CASH' },
    { label: 'UPI', value: 'UPI' },
    { label: 'Bank Transfer', value: 'BANK_TRANSFER' },
    { label: 'Card', value: 'CREDIT_CARD' },
    { label: 'Cheque', value: 'CHEQUE' }
];

const round2 = (value) => Math.round((Number(value) || 0) * 100) / 100;

const OrderReturnModal = ({ open, order, onClose, onSuccess }) => {
    const [returnQtyMap, setReturnQtyMap] = useState({});
    const [reason, setReason] = useState('');
    const [refundMethod, setRefundMethod] = useState('CASH');
    const [restock, setRestock] = useState(true);
    const [notes, setNotes] = useState('');
    const [submitting, setSubmitting] = useState(false);

    const returnableItems = useMemo(
        () => (order?.items || []).filter((item) => Number(item.quantity) > 0),
        [order]
    );

    const canRestock = order?.status && !['PENDING', 'CANCELLED'].includes(String(order.status).toUpperCase());

    useEffect(() => {
        if (open) {
            const init = {};
            returnableItems.forEach((item) => {
                init[item.id] = 0;
            });
            setReturnQtyMap(init);
            setReason('');
            setRefundMethod('CASH');
            setRestock(true);
            setNotes('');
        }
    }, [open, order?.id]);

    const preview = useMemo(() => {
        if (!order) {
            return { selectedCount: 0, returnedTotal: 0, newTotal: 0, newBalance: 0, refundAmount: 0 };
        }
        const oldSubtotal = Number(order.subtotal) || 0;
        const oldDiscount = Number(order.discount) || 0;
        const taxPct = Number(order.taxPercentage) || 0;
        const shipping = Number(order.shippingCharge) || 0;
        const paid = Number(order.paidAmount) || 0;

        let selectedCount = 0;
        let remainingSubtotal = 0;

        (order.items || []).forEach((item) => {
            const activeQty = Number(item.quantity) || 0;
            const retQty = Math.min(activeQty, Math.max(0, Number(returnQtyMap[item.id]) || 0));
            selectedCount += retQty;
            const keptQty = Math.max(0, activeQty - retQty);
            const unitPrice = Number(item.unitPrice) || 0;
            const discPct = Number(item.discountPercentage) || 0;
            remainingSubtotal += round2(unitPrice * keptQty * (1 - discPct / 100));
        });

        remainingSubtotal = round2(remainingSubtotal);
        const adjustedDiscount = oldSubtotal > 0 && remainingSubtotal > 0
            ? round2((oldDiscount * remainingSubtotal) / oldSubtotal)
            : 0;
        const newTax = round2((remainingSubtotal * taxPct) / 100);
        const newTotal = round2(Math.max(0, remainingSubtotal + newTax + shipping - adjustedDiscount));
        const returnedTotal = round2(Math.max(0, (Number(order.total) || 0) - newTotal));
        const refundAmount = round2(Math.max(0, paid - newTotal));
        const netPaid = round2(Math.max(0, paid - refundAmount));
        const newBalance = round2(Math.max(0, newTotal - netPaid));

        return { selectedCount, returnedTotal, newTotal, newBalance, refundAmount };
    }, [order, returnQtyMap]);

    if (!open || !order) return null;

    const handleSubmit = async (e) => {
        e.preventDefault();
        const items = Object.entries(returnQtyMap)
            .filter(([, qty]) => Number(qty) > 0)
            .map(([orderItemId, quantity]) => ({
                orderItemId: Number(orderItemId),
                quantity: Number(quantity)
            }));

        if (items.length === 0) {
            toast.error('Select at least 1 unit to return');
            return;
        }

        try {
            setSubmitting(true);
            const res = await orderService.processReturn(order.id, {
                items,
                reason: reason.trim() || undefined,
                refundMethod: preview.refundAmount > 0 ? refundMethod : undefined,
                restock: canRestock ? restock : false,
                notes: notes.trim() || undefined
            });
            toast.success(`Return ${res.data?.returnNumber || ''} processed and billing adjusted`);
            onSuccess?.(res.data);
            onClose?.();
        } catch (error) {
            toast.error(error.response?.data?.message || error.message || 'Failed to process return');
        } finally {
            setSubmitting(false);
        }
    };

    return (
        <div className="fixed inset-0 z-50 bg-slate-900/60 backdrop-blur-sm flex items-center justify-center p-4">
            <div className="bg-white rounded-2xl shadow-2xl border border-slate-100 w-full max-w-2xl max-h-[90vh] flex flex-col overflow-hidden">
                <div className="px-6 py-4 border-b border-slate-100 flex items-center justify-between">
                    <div>
                        <h3 className="text-lg font-extrabold text-slate-900">Customer Item Return & Billing Adjustment</h3>
                        <p className="text-xs text-slate-500 mt-0.5">
                            Order {order.orderNumber || `#${order.id}`} • Current Total: ₹{Number(order.total || 0).toLocaleString()}
                        </p>
                    </div>
                    <button
                        type="button"
                        onClick={onClose}
                        className="p-1.5 text-slate-400 hover:text-slate-700 rounded-lg"
                        aria-label="Close return modal"
                    >
                        <X size={18} />
                    </button>
                </div>

                <form onSubmit={handleSubmit} className="flex-1 overflow-y-auto p-6 space-y-5">
                    <div>
                        <label className="text-xs font-bold text-slate-500 uppercase tracking-wider block mb-2">
                            Select Item Quantities to Return
                        </label>
                        {returnableItems.length === 0 ? (
                            <p className="text-sm text-slate-500 py-3">No remaining returnable items on this order.</p>
                        ) : (
                            <div className="divide-y divide-slate-100 border border-slate-200 rounded-xl overflow-hidden">
                                {returnableItems.map((item) => {
                                    const maxQty = Number(item.quantity) || 0;
                                    const qty = Number(returnQtyMap[item.id]) || 0;
                                    return (
                                        <div key={item.id} className="p-3.5 flex items-center justify-between bg-white">
                                            <div>
                                                <div className="font-bold text-sm text-slate-900">{item.productName}</div>
                                                <div className="text-xs text-slate-500">
                                                    SKU: {item.productSku || 'N/A'} • Billed Qty: {maxQty} • ₹{Number(item.unitPrice || 0).toLocaleString()}
                                                    {Number(item.discountPercentage) > 0 ? ` (${item.discountPercentage}% off)` : ''}
                                                </div>
                                            </div>
                                            <div className="flex items-center space-x-2">
                                                <span className="text-xs text-slate-500 font-semibold">Return:</span>
                                                <input
                                                    type="number"
                                                    min={0}
                                                    max={maxQty}
                                                    aria-label={`Return quantity for ${item.productName}`}
                                                    className="w-20 input-field py-1.5 text-center font-bold text-sm"
                                                    value={qty}
                                                    onChange={(e) => {
                                                        const next = Math.min(maxQty, Math.max(0, parseInt(e.target.value, 10) || 0));
                                                        setReturnQtyMap((prev) => ({ ...prev, [item.id]: next }));
                                                    }}
                                                />
                                            </div>
                                        </div>
                                    );
                                })}
                            </div>
                        )}
                    </div>

                    <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                        <div>
                            <label className="text-xs font-semibold text-slate-500 block mb-1">Return Reason</label>
                            <input
                                type="text"
                                className="input-field text-sm"
                                placeholder="e.g. Damaged piece, wrong size, excess stock"
                                value={reason}
                                onChange={(e) => setReason(e.target.value)}
                            />
                        </div>
                        {preview.refundAmount > 0 && (
                            <div>
                                <label className="text-xs font-semibold text-slate-500 block mb-1">Refund Method</label>
                                <select
                                    className="input-field text-sm font-medium"
                                    value={refundMethod}
                                    onChange={(e) => setRefundMethod(e.target.value)}
                                >
                                    {REFUND_METHODS.map((rm) => (
                                        <option key={rm.value} value={rm.value}>{rm.label}</option>
                                    ))}
                                </select>
                            </div>
                        )}
                    </div>

                    {canRestock && (
                        <label className="flex items-center space-x-2.5 text-sm font-semibold text-slate-700 cursor-pointer">
                            <input
                                type="checkbox"
                                checked={restock}
                                onChange={(e) => setRestock(e.target.checked)}
                                className="rounded border-slate-300 text-teal focus:ring-teal"
                            />
                            <span>Restore returned quantities back into product stock inventory</span>
                        </label>
                    )}

                    <div>
                        <label className="text-xs font-semibold text-slate-500 block mb-1">Internal Notes</label>
                        <textarea
                            rows={2}
                            className="input-field text-sm"
                            placeholder="Optional inspection or credit note details..."
                            value={notes}
                            onChange={(e) => setNotes(e.target.value)}
                        />
                    </div>

                    <div className="bg-slate-50 border border-slate-200 rounded-xl p-4 space-y-2">
                        <div className="text-xs font-bold uppercase tracking-wider text-slate-500">Billing Adjustment Preview</div>
                        <div className="flex justify-between text-sm">
                            <span className="text-slate-600">Returned Value (incl. GST adjustment)</span>
                            <span className="font-bold text-rose-600">-₹{preview.returnedTotal.toLocaleString()}</span>
                        </div>
                        <div className="flex justify-between text-sm">
                            <span className="text-slate-600">Adjusted Bill Total</span>
                            <span className="font-bold text-slate-900">₹{preview.newTotal.toLocaleString()}</span>
                        </div>
                        {preview.refundAmount > 0 ? (
                            <div className="flex justify-between text-sm pt-2 border-t border-slate-200">
                                <span className="font-bold text-teal">Refund Payable to Customer</span>
                                <span className="font-extrabold text-teal">₹{preview.refundAmount.toLocaleString()}</span>
                            </div>
                        ) : (
                            <div className="flex justify-between text-sm pt-2 border-t border-slate-200">
                                <span className="font-bold text-slate-700">Adjusted Balance Due</span>
                                <span className="font-extrabold text-slate-900">₹{preview.newBalance.toLocaleString()}</span>
                            </div>
                        )}
                    </div>

                    <div className="flex justify-end space-x-3 pt-2">
                        <button type="button" onClick={onClose} className="btn-secondary px-4 py-2 text-sm">
                            Cancel
                        </button>
                        <button
                            type="submit"
                            disabled={submitting || preview.selectedCount === 0}
                            className="btn-primary px-5 py-2 text-sm flex items-center"
                        >
                            <RotateCcw size={15} className="mr-2" />
                            <span>{submitting ? 'Processing...' : `Confirm Return (${preview.selectedCount})`}</span>
                        </button>
                    </div>
                </form>
            </div>
        </div>
    );
};

export default OrderReturnModal;
