import { useState, useEffect, useRef } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { ArrowLeft, Save, CreditCard } from 'lucide-react';
import paymentService from '../../services/paymentService';
import orderService from '../../services/orderService';
import toast from 'react-hot-toast';
import { createPaymentIntentStore, paymentErrorMessage } from '../../utils/paymentIntent';
import { useAuthStore } from '../../store/authStore';

const PaymentFormPage = () => {
    const [searchParams] = useSearchParams();
    const orderId = searchParams.get('orderId');
    const navigate = useNavigate();
    const actor = useAuthStore(state => state.user?.id);
    const intentScope = `customer:${actor}:${orderId}`;
    const intents = useRef(createPaymentIntentStore(sessionStorage)).current;
    const submitting = useRef(false);
    const userEditedAmountRef = useRef(false);
    const [paymentError, setPaymentError] = useState('');

    const [loading, setLoading] = useState(false);
    const [orderLoading, setOrderLoading] = useState(Boolean(orderId));
    const [order, setOrder] = useState(null);
    const [availableOrders, setAvailableOrders] = useState([]);
    const [formData, setFormData] = useState({
        orderId: orderId || '',
        paymentDate: new Date().toISOString().split('T')[0],
        amount: 0,
        paymentMethod: 'CASH',
        referenceNumber: '',
        notes: ''
    });

    useEffect(() => {
        if (orderId) {
            fetchOrder();
        } else {
            // Standalone payment form: fetch pending orders for picker (BUG-126)
            orderService.getAll({ size: 100 }).then(res => {
                const list = res.data?.content || res.data || [];
                const pendingOrders = list.filter(o => o.status !== 'CANCELLED' && Number(o.balanceAmount || 0) > 0);
                setAvailableOrders(pendingOrders);
            }).catch(err => {
                console.error('Failed to load pending orders for payment selector', err);
            });
        }
    }, [orderId]);

    const fetchOrder = async () => {
        try {
            setOrderLoading(true);
            const [res, pending] = await Promise.all([
                orderService.getById(orderId),
                intents.read(intentScope),
            ]);
            setOrder(res.data);
            setFormData(prev => {
                if (pending?.payload) {
                    return { ...prev, ...pending.payload };
                }
                if (userEditedAmountRef.current) {
                    return prev;
                }
                return { ...prev, amount: res.data.balanceAmount };
            });
            if (pending) setPaymentError('An earlier payment attempt is pending. Retry the original details to confirm its result.');
        } catch (error) {
            toast.error('Failed to load order details');
        } finally {
            setOrderLoading(false);
        }
    };

    const handleSubmit = async (e) => {
        e.preventDefault();
        if (submitting.current) return;
        if (formData.amount <= 0) {
            toast.error('Amount must be greater than 0');
            return;
        }
        if (formData.paymentDate && formData.paymentDate > new Date().toISOString().split('T')[0]) {
            toast.error('Payment date cannot be in the future');
            return;
        }
        if (formData.paymentMethod === 'CHEQUE' && (!formData.referenceNumber || !formData.referenceNumber.trim())) {
            toast.error('Cheque/Instrument reference number is mandatory for cheque payments');
            return;
        }

        try {
            submitting.current = true;
            setLoading(true);
            setPaymentError('');
            const pending = await intents.read(intentScope);
            if (!pending && order && formData.amount > order.balanceAmount) {
                toast.error('Amount cannot exceed the current balance due. Refresh the order and review its receipts.');
                return;
            }
            const payload = { ...formData, orderId: Number(formData.orderId) };
            const key = await intents.prepare(intentScope, payload);
            await paymentService.create(payload, key);
            await intents.complete(intentScope);
            toast.success('Payment recorded successfully');
            navigate(`/orders/edit/${formData.orderId}`);
        } catch (error) {
            try { await intents.failed(intentScope, error); } catch { /* Preserve the original actionable error. */ }
            const message = paymentErrorMessage(error);
            setPaymentError(message);
            toast.error(message);
            if ([400, 409].includes(error.response?.status) && orderId) {
                try { const latest = await orderService.getById(orderId); setOrder(latest.data); } catch { /* Keep retry details intact. */ }
            }
        } finally {
            submitting.current = false;
            setLoading(false);
        }
    };

    return (
        <div className="max-w-2xl mx-auto space-y-6">
            <button onClick={() => navigate(-1)} className="flex items-center text-gray-600 hover:text-gray-900">
                <ArrowLeft size={20} className="mr-2" /> Back
            </button>

            <form onSubmit={handleSubmit} className="bg-white rounded-xl shadow-sm border border-gray-100 p-6 space-y-6">
                <h2 className="text-xl font-bold flex items-center">
                    <CreditCard size={24} className="mr-2 text-teal-700" />
                    Record Payment
                </h2>
                {paymentError && <div role="alert" className="mt-4 rounded-lg bg-amber-50 p-3 text-sm text-amber-900">{paymentError}</div>}

                {orderId && !order && !orderLoading && !loading && (
                    <div className="bg-yellow-50 p-4 rounded-lg text-sm text-yellow-700">
                        Order details not found or failed to load.
                    </div>
                )}

                {(orderLoading || loading) && (
                    <div className="bg-gray-50 p-4 rounded-lg flex justify-center items-center py-8" aria-label="Loading order details">
                        <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-teal-700"></div>
                    </div>
                )}

                {order && (
                    <div className="bg-teal-50 p-4 rounded-lg flex justify-between items-center text-sm">
                        <div>
                            <p className="text-teal-800 font-semibold">{order.orderNumber}</p>
                            <p className="text-teal-700">Total: ₹{(order.total || 0).toLocaleString()}</p>
                        </div>
                        <div className="text-right">
                            <p className="text-teal-800 font-semibold">Balance Due</p>
                            <p className="text-lg font-bold text-teal-900">₹{(order.balanceAmount || 0).toLocaleString()}</p>
                        </div>
                    </div>
                )}

                <div className="space-y-4">
                    {!orderId && (
                        <div className="space-y-2">
                            <label className="text-sm font-medium text-gray-700">Select Order to Pay *</label>
                            <select
                                required
                                aria-label="Select Order"
                                className="w-full p-2.5 text-sm border border-gray-300 rounded-lg focus:ring-2 focus:ring-teal-600 bg-white"
                                value={formData.orderId}
                                onChange={(e) => {
                                    const selectedId = e.target.value;
                                    setFormData(prev => ({ ...prev, orderId: selectedId }));
                                    if (selectedId) {
                                        const matched = availableOrders.find(o => String(o.id) === String(selectedId));
                                        if (matched) {
                                            setOrder(matched);
                                            setFormData(prev => ({ ...prev, amount: matched.balanceAmount || 0 }));
                                        } else {
                                            orderService.getById(selectedId)
                                                .then(res => {
                                                    setOrder(res.data);
                                                    setFormData(prev => ({ ...prev, amount: res.data.balanceAmount || 0 }));
                                                })
                                                .catch(() => setOrder(null));
                                        }
                                    } else {
                                        setOrder(null);
                                    }
                                }}
                            >
                                <option value="">-- Choose an Order ({availableOrders.length} with pending balance) --</option>
                                {availableOrders.map(o => (
                                    <option key={o.id} value={o.id}>
                                        {o.orderNumber} — {o.customerName || 'Customer'} (Balance: ₹{Number(o.balanceAmount || 0).toLocaleString()})
                                    </option>
                                ))}
                            </select>
                            {availableOrders.length === 0 && !loading && (
                                <p className="text-xs text-gray-500">No pending balance orders found in system.</p>
                            )}
                        </div>
                    )}
                    <div className="space-y-2">
                        <label className="text-sm font-medium">Payment Amount *</label>
                        <div className="relative">
                            <span className="absolute left-3 top-1/2 -translate-y-1/2 text-gray-400">₹</span>
                            <input
                                type="number" step="0.01" required
                                name="amount"
                                onWheel={(e) => e.target.blur()}
                                className="w-full pl-8 pr-4 py-2 border rounded-lg focus:ring-2 focus:ring-teal-600 outline-none"
                                value={formData.amount}
                                onChange={(e) => {
                                    userEditedAmountRef.current = true;
                                    setFormData(prev => ({ ...prev, amount: parseFloat(e.target.value) || 0 }));
                                }}
                            />
                        </div>
                    </div>

                    <div className="grid grid-cols-2 gap-4">
                        <div className="space-y-2">
                            <label className="text-sm font-medium">Payment Date</label>
                            <input
                                type="date" required
                                max={new Date().toISOString().split('T')[0]}
                                className="w-full p-2 border rounded-lg focus:ring-2 focus:ring-teal-600 outline-none"
                                value={formData.paymentDate}
                                onChange={(e) => setFormData({ ...formData, paymentDate: e.target.value })}
                            />
                        </div>
                        <div className="space-y-2">
                            <label className="text-sm font-medium">Method</label>
                            <select
                                className="w-full p-2 border rounded-lg focus:ring-2 focus:ring-teal-600 outline-none"
                                value={formData.paymentMethod}
                                onChange={(e) => setFormData({ ...formData, paymentMethod: e.target.value })}
                            >
                                <option value="CASH">Cash</option>
                                <option value="BANK_TRANSFER">Bank Transfer</option>
                                <option value="UPI">UPI / GPay / PhonePe</option>
                                <option value="CHEQUE">Cheque</option>
                                <option value="CREDIT_CARD">Credit Card</option>
                                <option value="DEBIT_CARD">Debit Card</option>
                            </select>
                        </div>
                    </div>

                    <div className="space-y-2">
                        <label className="text-sm font-medium">
                            Reference # (Check #, Transaction ID) {formData.paymentMethod === 'CHEQUE' && <span className="text-red-500">*</span>}
                        </label>
                        <input
                            type="text"
                            required={formData.paymentMethod === 'CHEQUE'}
                            className="w-full p-2 border rounded-lg focus:ring-2 focus:ring-teal-600 outline-none"
                            placeholder={formData.paymentMethod === 'CHEQUE' ? "Cheque number (Required)" : "e.g. TXN123456"}
                            value={formData.referenceNumber}
                            onChange={(e) => setFormData({ ...formData, referenceNumber: e.target.value })}
                        />
                    </div>

                    <div className="space-y-2">
                        <label className="text-sm font-medium">Notes</label>
                        <textarea
                            className="w-full p-2 border rounded-lg h-24 outline-none"
                            value={formData.notes}
                            onChange={(e) => setFormData({ ...formData, notes: e.target.value })}
                        />
                    </div>
                </div>

                <button
                    type="submit"
                    disabled={loading}
                    className="w-full bg-teal-700 hover:bg-teal-800 text-white font-bold py-3 rounded-lg flex justify-center items-center shadow-md transition-colors"
                >
                    <Save size={20} className="mr-2" />
                    {loading ? 'Processing...' : 'Record Receipt'}
                </button>
            </form>
        </div>
    );
};

export default PaymentFormPage;
