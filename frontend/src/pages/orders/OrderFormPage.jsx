import { useState, useEffect, useRef } from 'react';
import { useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { ArrowLeft, Save, Plus, Trash2, Truck, CreditCard, Search, X, RotateCcw } from 'lucide-react';
import orderService from '../../services/orderService';
import paymentService from '../../services/paymentService';
import quotationService from '../../services/quotationService';
import customerService from '../../services/customerService';
import { productService } from '../../services/productService';
import fileUploadService from '../../services/fileUploadService';
import { useFilePreview } from '../../hooks/useFilePreview';
import toast from 'react-hot-toast';
import ProductSearchSelect from '../../components/ProductSearchSelect';
import OrderReturnModal from '../../components/OrderReturnModal';
import { useAuthStore } from '../../store/authStore';
import discountRuleService from '../../services/discountRuleService';
import { createPaymentIntentStore } from '../../utils/paymentIntent';
import { Link } from 'react-router-dom';
import { applyLineItemDiscountResolutions, resolveLineItemDiscounts } from '../../utils/discountResolution';
import { formatINR, round2 } from '../../utils/documentTotals';

const OrderFormPage = () => {
    const user = useAuthStore((state) => state.user);
    const canUploadBillPad = ['ADMIN', 'MANAGER'].includes(user?.role);
    const canCollectAndReturn = ['ADMIN', 'MANAGER', 'SALES'].includes(user?.role);
    const { id } = useParams();
    const [searchParams] = useSearchParams();
    const quotationId = searchParams.get('fromQuotation');
    const navigate = useNavigate();
    const isEditMode = !!id;
    const intentScope = `order:${user?.id || 'anon'}`;
    const intents = useRef(createPaymentIntentStore(sessionStorage)).current;
    const submitting = useRef(false);
    const discountResolutionRequestRef = useRef(0);

    const [loading, setLoading] = useState(false);
    const [customers, setCustomers] = useState([]);
    const [products, setProducts] = useState([]);
    const [productSearchQuery, setProductSearchQuery] = useState('');
    const [uploadingFile, setUploadingFile] = useState(false);
    const [localBillPadFile, setLocalBillPadFile] = useState(null);
    const [lightboxImage, setLightboxImage] = useState(null);
    const [returns, setReturns] = useState([]);
    const [showReturnModal, setShowReturnModal] = useState(false);
    const [settlementMode, setSettlementMode] = useState('UNPAID'); // 'UNPAID' | 'FULL' | 'PARTIAL'
    const [initialPayAmount, setInitialPayAmount] = useState('');
    const [initialPayMethod, setInitialPayMethod] = useState('UPI');
    const [initialPayRef, setInitialPayRef] = useState('');
    const [formData, setFormData] = useState({
        customerId: '',
        orderDate: new Date().toISOString().split('T')[0],
        deliveryDate: '',
        status: 'PENDING',
        paymentStatus: 'UNPAID',
        taxPercentage: 18,
        discount: 0,
        shippingCharge: 0,
        shippingAddress: '',
        notes: '',
        billPadImageUrl: '',
        items: []
    });

    const [totals, setTotals] = useState({
        subtotal: 0,
        taxAmount: 0,
        total: 0
    });

    const billPadPreview = useFilePreview(formData.billPadImageUrl, 'billpads', localBillPadFile);

    useEffect(() => {
        fetchInitialData();
        if (isEditMode) fetchOrder();
        else if (quotationId) fetchFromQuotation();
    }, [id, quotationId]);

    useEffect(() => {
        calculateTotals();
    }, [formData.items, formData.taxPercentage, formData.discount, formData.shippingCharge]);

    useEffect(() => {
        if (!productSearchQuery.trim()) return;
        const timer = setTimeout(async () => {
            try {
                const res = await productService.getAll({ query: productSearchQuery.trim(), isActive: true, size: 50 });
                const newProds = res.data?.content || res.data || [];
                setProducts(prev => {
                    const map = new Map();
                    prev.forEach(p => map.set(p.id, p));
                    newProds.forEach(p => map.set(p.id, p));
                    return Array.from(map.values());
                });
            } catch (err) {
                // Keep local products
            }
        }, 300);
        return () => clearTimeout(timer);
    }, [productSearchQuery]);

    const handleProductsUpdate = (newProds) => {
        setProducts(prev => {
            const map = new Map();
            prev.forEach(p => map.set(p.id, p));
            newProds.forEach(p => map.set(p.id, p));
            return Array.from(map.values());
        });
    };

    const fetchInitialData = async () => {
        try {
            const [custRes, prodRes] = await Promise.all([
                customerService.getActive(),
                productService.getAll({ isActive: true, size: 100 })
            ]);
            const activeCustomers = Array.isArray(custRes.data) ? custRes.data : [];
            setCustomers(prev => {
                const map = new Map(prev.map(c => [String(c.id), c]));
                activeCustomers.forEach(c => {
                    if (c?.id != null) map.set(String(c.id), c);
                });
                return Array.from(map.values());
            });
            handleProductsUpdate(prodRes.data?.content || prodRes.data || []);
        } catch (error) {
            toast.error('Failed to load customers or products');
        }
    };

    const fetchOrder = async () => {
        try {
            setLoading(true);
            const [res, returnRes] = await Promise.all([
                orderService.getById(id),
                orderService.getReturns(id).catch(() => ({ data: [] }))
            ]);
            const orderData = res.data;
            if (orderData?.customerId != null) {
                setCustomers(prev => {
                    if (prev.some(c => String(c.id) === String(orderData.customerId))) {
                        return prev;
                    }
                    return [...prev, { id: orderData.customerId, name: orderData.customerName || `Customer #${orderData.customerId}` }];
                });
            }
            if (Array.isArray(orderData?.items) && orderData.items.length > 0) {
                const lineProducts = orderData.items
                    .filter((item) => item.productId)
                    .map((item) => ({
                        id: Number(item.productId),
                        name: item.productName || `Product #${item.productId}`,
                        sku: item.productSku || '',
                        sellingPrice: item.unitPrice,
                        barcode: item.barcode,
                        hsnCode: item.hsnCode,
                        gstRate: item.gstRate,
                        stockQuantity: item.stockQuantity,
                    }));
                if (lineProducts.length > 0) {
                    handleProductsUpdate(lineProducts);
                }
            }
            setFormData(orderData);
            setReturns(Array.isArray(returnRes?.data) ? returnRes.data : []);
        } catch (error) {
            toast.error('Failed to load order');
            navigate('/orders');
        } finally {
            setLoading(false);
        }
    };

    const fetchFromQuotation = async () => {
        try {
            setLoading(true);
            const res = await quotationService.getById(quotationId);
            const qData = res.data;
            if (Array.isArray(qData?.items) && qData.items.length > 0) {
                const lineProducts = qData.items
                    .filter((item) => item.productId)
                    .map((item) => ({
                        id: Number(item.productId),
                        name: item.productName || `Product #${item.productId}`,
                        sku: item.productSku || '',
                        sellingPrice: item.unitPrice,
                        barcode: item.barcode,
                        hsnCode: item.hsnCode,
                        gstRate: item.gstRate,
                    }));
                if (lineProducts.length > 0) {
                    handleProductsUpdate(lineProducts);
                }
            }
            setFormData({
                ...formData,
                customerId: qData.customerId,
                taxPercentage: qData.taxPercentage,
                discount: qData.discount,
                notes: 'Created from Quotation: ' + qData.quotationNumber,
                items: qData.items.map(item => ({
                    productId: item.productId,
                    quantity: item.quantity,
                    unitPrice: item.unitPrice,
                    discountPercentage: item.discountPercentage,
                    lineTotal: item.lineTotal,
                    productName: item.productName,
                    productSku: item.productSku
                }))
            });
            toast.success('Loaded data from quotation');
        } catch (error) {
            toast.error('Failed to load quotation data');
        } finally {
            setLoading(false);
        }
    };

    const calculateTotals = () => {
        const subtotal = round2(formData.items.reduce((sum, item) => sum + round2(item.lineTotal), 0));
        const taxRate = Number(formData.taxPercentage) || 0;
        const taxAmount = round2((subtotal * taxRate) / 100);
        const shipping = parseFloat(formData.shippingCharge) || 0;
        const discount = Number(formData.discount) || 0;
        const rawTotal = subtotal + taxAmount + shipping - discount;
        const total = Math.max(0, round2(rawTotal));
        setTotals({ subtotal, taxAmount, total });
    };

    const addItem = () => {
        setFormData({
            ...formData,
            items: [...formData.items, { productId: '', quantity: 1, unitPrice: 0, discountPercentage: 0, lineTotal: 0 }]
        });
    };

    const removeItem = (index) => {
        const newItems = formData.items.filter((_, i) => i !== index);
        setFormData({ ...formData, items: newItems });
    };

    const handleProductChange = (index, productId, product) => {
        const newItems = [...formData.items];
        const item = { ...newItems[index], productId: productId || '' };
        item.discountManuallyOverridden = false;
        item.suggestedDiscountPercent = 0;

        const prod = product || products.find(p => p.id === parseInt(productId, 10));
        if (prod) {
            item.unitPrice = prod.sellingPrice || 0;
            item.productName = prod.name;
            item.productSku = prod.sku;
            item.barcode = prod.barcode;
            item.hsnCode = prod.hsnCode;
            item.gstRate = prod.gstRate;
            item.discountPercentage = 0;
        } else if (!productId) {
            item.unitPrice = 0;
            item.productName = '';
            item.productSku = '';
            item.barcode = '';
            item.hsnCode = '';
            item.gstRate = 0;
            item.discountPercentage = 0;
        }

        const qty = Number(item.quantity) || 0;
        const price = Number(item.unitPrice) || 0;
        const discountPercentage = Number(item.discountPercentage) || 0;
        item.lineTotal = round2(price * qty * (1 - discountPercentage / 100));
        newItems[index] = item;
        setFormData({ ...formData, items: newItems });
        if (productId) {
            const requestId = discountResolutionRequestRef.current;
            discountRuleService.resolve(productId, formData.customerId).then(({ data }) => {
                if (requestId !== discountResolutionRequestRef.current) return;
                setFormData((current) => ({ ...current, items: current.items.map((line, lineIndex) => {
                    if (lineIndex !== index || String(line.productId) !== String(productId)) return line;
                    const discountPercentage = line.discountManuallyOverridden
                        ? line.discountPercentage : data.discountPercent ?? 0;
                    return { ...line, discountPercentage, suggestedDiscountPercent: data.discountPercent ?? 0,
                        maxDiscountPercent: data.maxDiscountPercent, matchedScope: data.matchedScope,
                        lineTotal: round2((Number(line.unitPrice) || 0) * (Number(line.quantity) || 0)
                            * (1 - (Number(discountPercentage) || 0) / 100)) };
                }) }));
            }).catch(() => {});
        }
    };

    const handleCustomerChange = async (customerId) => {
        const requestId = ++discountResolutionRequestRef.current;
        setFormData((current) => ({ ...current, customerId }));
        const updates = await resolveLineItemDiscounts(formData.items, customerId, discountRuleService.resolve);
        if (requestId !== discountResolutionRequestRef.current) return;
        setFormData((current) => ({ ...current, customerId,
            items: applyLineItemDiscountResolutions(current.items, updates) }));
    };

    const handleItemChange = (index, field, value) => {
        const newItems = [...formData.items];
        const item = { ...newItems[index], [field]: value };
        if (field === 'discountPercentage') item.discountManuallyOverridden = true;

        if (field === 'productId') {
            item.discountManuallyOverridden = false;
            item.suggestedDiscountPercent = 0;
            const product = products.find(p => p.id === parseInt(value, 10));
            if (product) {
                item.unitPrice = product.sellingPrice || 0;
                item.productName = product.name;
                item.productSku = product.sku;
                item.barcode = product.barcode;
                item.hsnCode = product.hsnCode;
                item.gstRate = product.gstRate;
                item.discountPercentage = 0;
            }
        }

        const qty = Number(item.quantity) || 0;
        const price = Number(item.unitPrice) || 0;
        const discountPercentage = Number(item.discountPercentage) || 0;
        item.lineTotal = round2(price * qty * (1 - discountPercentage / 100));
        newItems[index] = item;
        setFormData({ ...formData, items: newItems });
    };

    const handleFileUpload = async (e) => {
        const file = e.target.files[0];
        if (!file) return;

        if (!file.type.startsWith('image/')) {
            toast.error('Only image files are allowed for bill pads.');
            return;
        }

        try {
            setUploadingFile(true);
            const response = await fileUploadService.uploadFile(file, 'billpads');
            setLocalBillPadFile(file);
            setFormData((current) => ({ ...current, billPadImageUrl: response.fileName }));
            toast.success('Bill Pad uploaded successfully');
        } catch (error) {
            toast.error('Failed to upload image');
        } finally {
            setUploadingFile(false);
            e.target.value = null;
        }
    };

    const handleSubmit = async (e) => {
        e.preventDefault();
        if (submitting.current) return;
        if (!formData.customerId) {
            toast.error('Please select a customer');
            return;
        }
        if (formData.items.length === 0) {
            toast.error('Please add at least one item');
            return;
        }

        if (formData.deliveryDate && formData.orderDate && formData.deliveryDate < formData.orderDate) {
            toast.error('Expected delivery date cannot precede order date');
            return;
        }

        for (const item of formData.items) {
            if (!item.productId) {
                toast.error('All line items must have a selected product');
                return;
            }
            if (Number(item.quantity) <= 0) {
                toast.error('Quantity must be greater than 0');
                return;
            }
            if (Number(item.unitPrice) < 0) {
                toast.error('Unit price cannot be negative');
                return;
            }
            if (Number(item.discountPercentage) < 0 || Number(item.discountPercentage) > 100) {
                toast.error('Discount percentage must be between 0 and 100');
                return;
            }
        }

        const discountVal = Number(formData.discount) || 0;
        const maxDiscount = (Number(totals.subtotal) || 0) + (Number(totals.taxAmount) || 0) + (parseFloat(formData.shippingCharge) || 0);
        if (discountVal > maxDiscount + 0.009) {
            toast.error('Discount cannot exceed order subtotal, tax, and shipping');
            return;
        }

        if (!isEditMode && settlementMode === 'PARTIAL') {
            const parsedPay = Number(initialPayAmount);
            if (!Number.isFinite(parsedPay) || parsedPay <= 0) {
                toast.error('Partial payment amount must be greater than 0');
                return;
            }
            if (totals.total > 0 && parsedPay > totals.total) {
                toast.error(`Partial payment cannot exceed net payable ₹${totals.total.toLocaleString()}`);
                return;
            }
        }

        try {
            submitting.current = true;
            setLoading(true);
            const dataToSave = {
                ...formData,
                ...totals,
                customerId: Number(formData.customerId),
                taxPercentage: Number(formData.taxPercentage) || 0,
                discount: Number(formData.discount) || 0,
                shippingCharge: Number(formData.shippingCharge) || 0,
                items: formData.items.map(item => ({
                    ...item,
                    productId: Number(item.productId),
                    quantity: Number(item.quantity),
                    unitPrice: Number(item.unitPrice),
                    discountPercentage: Number(item.discountPercentage) || 0,
                    lineTotal: Number(item.lineTotal) || 0
                }))
            };
            if (isEditMode) {
                await orderService.update(id, dataToSave);
                toast.success('Order updated');
            } else {
                const key = await intents.prepare(intentScope, dataToSave);
                const createdRes = await orderService.create(dataToSave, key);
                await intents.complete(intentScope);
                const createdOrder = createdRes?.data;
                const serverTotal = Number(createdOrder?.total ?? totals.total ?? 0);
                const payAmount = settlementMode === 'FULL'
                    ? serverTotal
                    : settlementMode === 'PARTIAL'
                        ? Math.min(Number(initialPayAmount) || 0, serverTotal)
                        : 0;

                if (payAmount > 0 && createdOrder?.id) {
                    try {
                        await paymentService.create(
                            {
                                orderId: createdOrder.id,
                                paymentDate: formData.orderDate || new Date().toISOString().split('T')[0],
                                amount: Math.round(payAmount * 100) / 100,
                                paymentMethod: initialPayMethod,
                                referenceNumber: initialPayRef.trim() || undefined,
                                notes: settlementMode === 'PARTIAL'
                                    ? 'Initial partial payment at billing'
                                    : 'Immediate full settlement at billing'
                            },
                            `order-init-pay-${createdOrder.id}-${Date.now()}`
                        );
                        toast.success(
                            settlementMode === 'PARTIAL'
                                ? `Order created & partial payment ₹${payAmount.toLocaleString()} recorded`
                                : 'Order created & marked paid'
                        );
                    } catch (payErr) {
                        toast.error(
                            `Order ${createdOrder.orderNumber || ''} saved, but payment failed: ${payErr.response?.data?.message || payErr.message}`
                        );
                    }
                } else {
                    toast.success('Order created');
                }
            }
            navigate('/orders');
        } catch (error) {
            if (!isEditMode) {
                try { await intents.failed(intentScope, error); } catch { /* Preserve original error. */ }
            }
            toast.error(error.response?.data?.message || error.message || 'Failed to save order');
        } finally {
            submitting.current = false;
            setLoading(false);
        }
    };

    if (loading && isEditMode) {
        return (
            <div className="flex flex-col justify-center items-center h-96 space-y-4">
                <div className="w-10 h-10 border-4 border-teal border-t-transparent rounded-full animate-spin"></div>
                <p className="text-slate-500 font-semibold text-sm">Assembling customer order parameters...</p>
            </div>
        );
    }

    return (
        <div className="max-w-6xl mx-auto space-y-6">
            <div className="flex items-center justify-between">
                <button
                    onClick={() => navigate('/orders')}
                    className="flex items-center text-slate-500 hover:text-slate-900 transition-colors font-semibold text-sm group"
                >
                    <ArrowLeft size={16} className="mr-2 group-hover:-translate-x-0.5 transition-transform" />
                    Back to Orders
                </button>
                <div className="flex space-x-2">
                    {isEditMode && canCollectAndReturn && formData.status !== 'CANCELLED' && formData.items.some((i) => Number(i.quantity) > 0) && (
                        <button
                            type="button"
                            className="bg-amber-600 hover:bg-amber-700 text-white px-4 py-2.5 rounded-xl font-semibold text-sm transition-all flex items-center shadow-md active:scale-95 duration-150"
                            onClick={() => setShowReturnModal(true)}
                        >
                            <RotateCcw size={16} className="mr-2" />
                            Return Items
                        </button>
                    )}
                    {isEditMode && !['PAID', 'REFUNDED'].includes(formData.paymentStatus) && formData.status !== 'CANCELLED' && (
                        <button
                            type="button"
                            className="bg-emerald-600 hover:bg-emerald-700 text-white px-4 py-2.5 rounded-xl font-semibold text-sm transition-all flex items-center shadow-md active:scale-95 duration-150"
                            onClick={() => navigate(`/payments/new?orderId=${id}`)}
                        >
                            <CreditCard size={16} className="mr-2" />
                            Record Payment
                        </button>
                    )}
                    <button
                        type="button"
                        onClick={handleSubmit}
                        disabled={loading}
                        className="btn-primary"
                    >
                        <Save size={16} className="mr-2" />
                        {loading ? 'Saving...' : isEditMode ? 'Update Order' : 'Create Order'}
                    </button>
                </div>
            </div>

            <form onSubmit={handleSubmit} className="space-y-6">
                {/* Header Information */}
                <div className="bg-white rounded-2xl shadow-sm border border-slate-100 p-6">
                    <h2 className="text-xl font-bold text-slate-900 tracking-tight mb-5">
                        {isEditMode ? 'Edit Customer Order' : 'Create Customer Order'}
                    </h2>
                    <div className="grid grid-cols-1 md:grid-cols-3 gap-5">
                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-500">Customer *</label>
                            <select
                                required
                                name="customerId"
                                className="input-field text-sm font-medium"
                                value={formData.customerId}
                                onChange={(e) => handleCustomerChange(e.target.value)}
                            >
                                <option value="">Select Customer</option>
                                {formData.customerId && !customers.some(c => String(c.id) === String(formData.customerId)) && (
                                    <option value={formData.customerId}>
                                        {formData.customerName || `Customer #${formData.customerId}`}
                                    </option>
                                )}
                                {customers.map(c => <option key={c.id} value={c.id}>{c.name}</option>)}
                            </select>
                            {customers.length === 0 && <p className="text-xs text-amber-700">No active customers found. <Link className="font-semibold underline" to="/customers/new">Create a customer</Link>.</p>}
                        </div>
                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-500">Order Date</label>
                            <input
                                type="date"
                                className="input-field text-sm"
                                value={formData.orderDate}
                                onChange={(e) => setFormData({ ...formData, orderDate: e.target.value })}
                            />
                        </div>
                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-500">Expected Delivery</label>
                            <input
                                type="date"
                                className="input-field text-sm"
                                value={formData.deliveryDate}
                                min={formData.orderDate || undefined}
                                onChange={(e) => setFormData({ ...formData, deliveryDate: e.target.value })}
                            />
                        </div>

                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-500 flex items-center">
                                <Truck size={14} className="mr-1" /> Order Status
                            </label>
                            <select
                                className="input-field text-sm font-medium"
                                value={formData.status}
                                onChange={(e) => setFormData({ ...formData, status: e.target.value })}
                            >
                                <option value="PENDING">Pending Approval</option>
                                <option value="CONFIRMED">Confirmed</option>
                                <option value="PROCESSING">Processing</option>
                                <option value="READY_TO_SHIP">Ready To Ship</option>
                                <option value="SHIPPED">Shipped</option>
                                <option value="DELIVERED">Delivered</option>
                                <option value="CANCELLED">Cancelled</option>
                            </select>
                        </div>
                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-500 flex items-center">
                                <CreditCard size={14} className="mr-1" /> Payment Status
                            </label>
                            <select
                                className="input-field text-sm font-medium"
                                value={formData.paymentStatus}
                                disabled
                                aria-label="Payment status calculated from receipts"
                            >
                                <option value="UNPAID">Unpaid</option>
                                <option value="PARTIAL">Partially Paid</option>
                                <option value="PAID">Fully Paid</option>
                                <option value="REFUNDED">Refunded</option>
                            </select>
                            <p className="text-xs text-slate-500">Calculated from recorded payments.</p>
                        </div>
                    </div>
                </div>

                {/* Items Container */}
                <div className="bg-white rounded-2xl shadow-sm border border-slate-100 overflow-hidden">
                    <div className="p-4 bg-slate-50 border-b border-slate-100 flex flex-col sm:flex-row justify-between sm:items-center gap-3">
                        <div className="flex items-center gap-3">
                            <h3 className="text-sm font-bold text-slate-700">Order Items</h3>
                            <div className="relative">
                                <Search size={14} className="absolute left-2.5 top-1/2 -translate-y-1/2 text-slate-400" />
                                <input
                                    type="text"
                                    placeholder="Filter products..."
                                    className="pl-8 pr-3 py-1 text-xs border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-teal/30 focus:border-teal w-44"
                                    value={productSearchQuery}
                                    onChange={(e) => setProductSearchQuery(e.target.value)}
                                />
                            </div>
                        </div>
                        <button
                            type="button"
                            onClick={addItem}
                            className="text-teal hover:text-teal-800 flex items-center text-xs font-bold transition-colors"
                        >
                            <Plus size={16} className="mr-1" /> Add Product Item
                        </button>
                    </div>
                    <div className="overflow-x-auto">
                        <table className="w-full text-left border-collapse">
                            <thead>
                                <tr className="bg-slate-50 border-b border-slate-100 text-slate-500 text-xxs font-bold uppercase tracking-wider">
                                    <th className="px-4 py-3 min-w-[280px]">Product SKU / Name</th>
                                    <th className="px-4 py-3 w-28">Quantity</th>
                                    <th className="px-4 py-3 w-36">Selling Price</th>
                                    <th className="px-4 py-3 w-28">Discount %</th>
                                    <th className="px-4 py-3 w-36">Line Total</th>
                                    <th className="px-4 py-3 w-16 text-right"></th>
                                </tr>
                            </thead>
                            <tbody className="divide-y divide-slate-100">
                                {formData.items.length === 0 ? (
                                    <tr>
                                        <td colSpan="6" className="px-4 py-8 text-center text-slate-400 text-xs font-medium">
                                            No products added yet. Click 'Add Product Item' above.
                                        </td>
                                    </tr>
                                ) : (
                                    formData.items.map((item, index) => {
                                        const selectedProd = products.find(p => p.id === parseInt(item.productId, 10));

                                        return (
                                            <tr key={index} className="text-sm hover:bg-slate-50/20 transition-colors">
                                                <td className="px-4 py-3">
                                                    <ProductSearchSelect
                                                        value={item.productId}
                                                        onChange={(prodId, prod) => handleProductChange(index, prodId, prod)}
                                                        products={products}
                                                        onProductsUpdate={handleProductsUpdate}
                                                        filterQuery={productSearchQuery}
                                                        placeholder="Select Product"
                                                        priceField="sellingPrice"
                                                    />
                                                    {selectedProd && (
                                                        <div className="text-[11px] text-slate-500 mt-1 flex flex-wrap items-center gap-2">
                                                            <span>Stock: {selectedProd.stockQuantity ?? 0}</span>
                                                            {selectedProd.barcode && (
                                                                <span className="bg-slate-100 text-slate-700 px-1.5 py-0.5 rounded font-mono">
                                                                    BAR: {selectedProd.barcode}
                                                                </span>
                                                            )}
                                                            {selectedProd.hsnCode && (
                                                                <span className="bg-slate-100 text-slate-700 px-1.5 py-0.5 rounded font-mono">
                                                                    HSN: {selectedProd.hsnCode}
                                                                </span>
                                                            )}
                                                            {selectedProd.gstRate !== null && selectedProd.gstRate !== undefined && (
                                                                <span className="bg-teal-50 text-teal-700 font-medium px-1.5 py-0.5 rounded">
                                                                    GST: {selectedProd.gstRate}%
                                                                </span>
                                                            )}
                                                            {Number(item.returnedQuantity || 0) > 0 && (
                                                                <span className="bg-amber-50 text-amber-700 font-semibold px-1.5 py-0.5 rounded">
                                                                    Returned: {item.returnedQuantity}
                                                                </span>
                                                            )}
                                                        </div>
                                                    )}
                                                    {!selectedProd && Number(item.returnedQuantity || 0) > 0 && (
                                                        <div className="text-[11px] mt-1">
                                                            <span className="bg-amber-50 text-amber-700 font-semibold px-1.5 py-0.5 rounded">
                                                                Returned: {item.returnedQuantity}
                                                            </span>
                                                        </div>
                                                    )}
                                                </td>
                                                <td className="px-4 py-3">
                                                    <input
                                                        type="number"
                                                        min="1"
                                                        name="quantity"
                                                        className={`w-full p-2.5 text-sm border rounded-xl focus:outline-none focus:ring-2 focus:ring-teal/30 focus:border-teal text-center ${
                                                            selectedProd && Number(item.quantity) > Number(selectedProd.stockQuantity ?? 0)
                                                                ? 'border-amber-400 bg-amber-50'
                                                                : 'border-slate-200'
                                                        }`}
                                                        value={item.quantity}
                                                        onChange={(e) => handleItemChange(index, 'quantity', parseInt(e.target.value, 10) || 0)}
                                                    />
                                                    {selectedProd && Number(item.quantity) > Number(selectedProd.stockQuantity ?? 0) && (
                                                        <p className="mt-1 text-[10px] font-semibold text-amber-700 text-center">
                                                            Exceeds stock ({selectedProd.stockQuantity ?? 0})
                                                        </p>
                                                    )}
                                                </td>
                                                <td className="px-4 py-3">
                                                    <div className="flex bg-slate-50 border border-slate-200 rounded-xl items-center px-2">
                                                        <span className="text-slate-400 text-xs font-semibold">₹</span>
                                                        <input
                                                            type="number"
                                                            min="0"
                                                            step="0.01"
                                                            className="w-full py-2 bg-transparent outline-none pl-1 text-sm text-slate-800 font-bold"
                                                            value={item.unitPrice}
                                                            onChange={(e) => handleItemChange(index, 'unitPrice', parseFloat(e.target.value) || 0)}
                                                        />
                                                    </div>
                                                    </td>
                                                <td className="px-4 py-3">
                                                    <div className="flex bg-slate-100 border border-slate-200 rounded-xl items-center px-2">
                                                        <input
                                                            type="number"
                                                            min="0"
                                                            max="100"
                                                            step="0.01"
                                                            className="w-full py-2 bg-transparent text-slate-800 outline-none text-center text-xs font-semibold"
                                                            value={item.discountPercentage}
                                                            onChange={(e) => handleItemChange(index, 'discountPercentage', parseFloat(e.target.value) || 0)}
                                                        />
                                                        <span className="text-slate-400 text-xs font-semibold">%</span>
                                                    </div>
                                                    {item.maxDiscountPercent != null && <p className="mt-1 text-[10px] text-slate-500">Suggested {item.suggestedDiscountPercent ?? item.discountPercentage ?? 0}% · maximum {item.maxDiscountPercent}%</p>}
                                                </td>
                                                <td className="px-4 py-3 font-extrabold text-slate-900">
                                                    ₹{formatINR(item.lineTotal)}
                                                </td>
                                                <td className="px-4 py-3 text-right">
                                                    <button
                                                        type="button"
                                                        onClick={() => removeItem(index)}
                                                        className="p-2 text-slate-400 hover:text-red-600 hover:bg-slate-50 rounded-xl transition-all"
                                                    >
                                                        <Trash2 size={16} />
                                                    </button>
                                                </td>
                                            </tr>
                                        );
                                    })
                                )}
                            </tbody>
                        </table>
                    </div>
                </div>

                {/* Shipping and Totals */}
                <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
                    <div className="bg-white rounded-2xl shadow-sm border border-slate-100 p-6 space-y-4">
                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-500 flex items-center">
                                <Truck size={14} className="mr-1" /> Shipping Address
                            </label>
                            <textarea
                                className="w-full p-3 border border-slate-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-teal/30 focus:border-teal h-24 text-sm resize-none"
                                placeholder="Enter full delivery dispatch details..."
                                value={formData.shippingAddress}
                                onChange={(e) => setFormData({ ...formData, shippingAddress: e.target.value })}
                            />
                        </div>
                        <div className="space-y-1.5">
                            <div className="flex justify-between items-center">
                                <label className="text-xs font-semibold text-slate-500">Order Internal Notes</label>
                                <span className="text-[10px] text-slate-400">{(formData.notes || '').length}/255</span>
                            </div>
                            <textarea
                                className="w-full p-3 border border-slate-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-teal/30 focus:border-teal h-24 text-sm resize-none"
                                maxLength={255}
                                value={formData.notes || ''}
                                onChange={(e) => setFormData({ ...formData, notes: e.target.value })}
                            />
                        </div>
                        {(canUploadBillPad || formData.billPadImageUrl) && (
                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-500">Physical Bill Pad Reference Image</label>
                            {canUploadBillPad && (
                                <div className="flex items-center space-x-2">
                                    <label className={`flex-1 flex justify-center items-center px-4 py-3 border border-dashed border-slate-300 rounded-xl cursor-pointer hover:bg-slate-50 transition-colors ${uploadingFile ? 'opacity-50 cursor-not-allowed' : ''}`}>
                                        <span className="text-xs text-slate-600 font-semibold flex items-center">
                                            <Plus size={16} className="mr-1 text-slate-400" />
                                            {uploadingFile ? 'Uploading file...' : 'Upload Reference Image'}
                                        </span>
                                        <input
                                            type="file"
                                            accept="image/*"
                                            className="hidden"
                                            onChange={handleFileUpload}
                                            disabled={uploadingFile}
                                        />
                                    </label>
                                </div>
                            )}
                            {formData.billPadImageUrl && !billPadPreview.url && (
                                <p role="status" className="text-sm text-slate-500">
                                    {billPadPreview.error || 'Loading attachment preview...'}
                                </p>
                            )}
                            {formData.billPadImageUrl && billPadPreview.url && (
                                <div className="mt-3 flex items-center gap-4 p-3 bg-slate-50 border border-slate-100 rounded-2xl">
                                    <img
                                        src={billPadPreview.url}
                                        alt="Bill Pad"
                                        className="h-16 w-16 rounded-xl border border-slate-200 object-cover cursor-pointer hover:opacity-80 transition-opacity shadow-xs"
                                        onClick={() => setLightboxImage(billPadPreview.url)}
                                        title="Click to enlarge"
                                    />
                                    <div>
                                        <a
                                            href={billPadPreview.url}
                                            target="_blank"
                                            rel="noopener noreferrer"
                                            onClick={(e) => {
                                                e.preventDefault();
                                                setLightboxImage(billPadPreview.url);
                                            }}
                                            className="text-xs text-teal hover:underline font-extrabold text-left block"
                                        >
                                            View uploaded reference pad
                                        </a>
                                        <div className="text-[10px] text-slate-400 mt-0.5 font-mono">{formData.billPadImageUrl}</div>
                                    </div>
                                </div>
                            )}
                        </div>
                        )}
                    </div>

                    <div className="bg-white rounded-2xl shadow-sm border border-slate-100 p-6 space-y-4 h-fit">
                        <div className="flex justify-between text-slate-500 font-semibold text-sm">
                            <span>Subtotal</span>
                            <span className="text-slate-900">₹{formatINR(totals.subtotal)}</span>
                        </div>
                        <div className="flex justify-between items-center">
                            <div className="flex items-center text-slate-500 font-semibold text-sm">
                                <span>Tax (GST %)</span>
                                <input
                                    type="number"
                                    className="w-16 p-1.5 border border-slate-200 rounded-lg ml-2 text-center text-xs"
                                    value={formData.taxPercentage}
                                    onChange={(e) => setFormData({ ...formData, taxPercentage: parseFloat(e.target.value) || 0 })}
                                />
                            </div>
                            <span className="text-slate-900 font-semibold text-sm">₹{formatINR(totals.taxAmount)}</span>
                        </div>
                        <div className="flex justify-between items-center text-slate-500 font-semibold text-sm">
                            <div className="flex items-center text-teal">
                                <Truck size={14} className="mr-1" /> Shipping Charges
                            </div>
                            <input
                                type="number"
                                className="w-32 p-1.5 border border-slate-200 rounded-lg text-right text-xs"
                                value={formData.shippingCharge}
                                onChange={(e) => setFormData({ ...formData, shippingCharge: parseFloat(e.target.value) || 0 })}
                            />
                        </div>
                        <div className="flex justify-between items-center text-slate-500 font-semibold text-sm">
                            <span>Extra Discount</span>
                            <input
                                type="number"
                                className="w-32 p-1.5 border border-slate-200 rounded-lg text-right text-xs text-rose-600 font-bold"
                                value={formData.discount}
                                onChange={(e) => setFormData({ ...formData, discount: parseFloat(e.target.value) || 0 })}
                            />
                        </div>
                        <div className="pt-4 border-t border-slate-100 flex justify-between items-center">
                            <span className="text-base font-bold text-slate-900">Total Net Value</span>
                            <span className="text-2xl font-extrabold text-teal">₹{formatINR(totals.total)}</span>
                        </div>

                        {isEditMode && (
                            <div className="pt-3 border-t border-slate-100 space-y-1.5 text-sm">
                                {Number(formData.returnedTotal || 0) > 0 && (
                                    <div className="flex justify-between text-rose-600 font-semibold">
                                        <span>Returned Items Value</span>
                                        <span>-₹{Number(formData.returnedTotal).toLocaleString()}</span>
                                    </div>
                                )}
                                <div className="flex justify-between text-emerald-700 font-semibold">
                                    <span>Paid (Net)</span>
                                    <span>₹{Number(formData.paidAmount || 0).toLocaleString()}</span>
                                </div>
                                {Number(formData.refundedAmount || 0) > 0 && (
                                    <div className="flex justify-between text-teal font-semibold">
                                        <span>Refunded to Customer</span>
                                        <span>₹{Number(formData.refundedAmount).toLocaleString()}</span>
                                    </div>
                                )}
                                <div className="flex justify-between text-slate-800 font-bold">
                                    <span>Balance Due</span>
                                    <span>₹{Number(formData.balanceAmount ?? totals.total ?? 0).toLocaleString()}</span>
                                </div>
                            </div>
                        )}

                        {!isEditMode && canCollectAndReturn && (
                            <div className="pt-4 border-t border-slate-100 space-y-3">
                                <label className="text-xs font-bold uppercase tracking-wider text-slate-500 block">
                                    Payment / Settlement at Billing
                                </label>
                                <div className="grid grid-cols-3 gap-2">
                                    {[
                                        { id: 'UNPAID', label: 'Unpaid / Credit' },
                                        { id: 'FULL', label: 'Full Pay' },
                                        { id: 'PARTIAL', label: 'Partial Pay' }
                                    ].map((opt) => (
                                        <button
                                            key={opt.id}
                                            type="button"
                                            onClick={() => {
                                                setSettlementMode(opt.id);
                                                if (opt.id === 'PARTIAL' && !initialPayAmount && totals.total > 0) {
                                                    setInitialPayAmount(String(Math.round(totals.total * 0.5)));
                                                }
                                            }}
                                            className={`px-2 py-2 rounded-xl text-xs font-bold border transition-all ${
                                                settlementMode === opt.id
                                                    ? 'bg-teal text-white border-teal shadow-sm'
                                                    : 'bg-slate-50 text-slate-600 border-slate-200 hover:bg-slate-100'
                                            }`}
                                        >
                                            {opt.label}
                                        </button>
                                    ))}
                                </div>

                                {settlementMode !== 'UNPAID' && (
                                    <div className="bg-slate-50 border border-slate-200 rounded-xl p-3 space-y-2.5">
                                        <div>
                                            <label className="text-[11px] font-semibold text-slate-500 block mb-1">Payment Mode</label>
                                            <select
                                                aria-label="Billing payment method"
                                                className="input-field py-1.5 text-xs font-semibold"
                                                value={initialPayMethod}
                                                onChange={(e) => setInitialPayMethod(e.target.value)}
                                            >
                                                <option value="UPI">UPI</option>
                                                <option value="CASH">Cash</option>
                                                <option value="BANK_TRANSFER">Bank Transfer</option>
                                                <option value="CREDIT_CARD">Credit Card</option>
                                                <option value="DEBIT_CARD">Debit Card</option>
                                                <option value="CHEQUE">Cheque</option>
                                            </select>
                                        </div>

                                        {settlementMode === 'PARTIAL' && (
                                            <div>
                                                <label className="text-[11px] font-semibold text-slate-500 block mb-1">
                                                    Amount Paying Now (₹)
                                                </label>
                                                <input
                                                    type="number"
                                                    step="0.01"
                                                    min="0.01"
                                                    max={totals.total || undefined}
                                                    aria-label="Partial payment amount"
                                                    className="input-field py-1.5 text-sm font-bold"
                                                    placeholder="Enter amount received now"
                                                    value={initialPayAmount}
                                                    onChange={(e) => setInitialPayAmount(e.target.value)}
                                                />
                                                <div className="flex justify-between text-xs mt-1.5 font-semibold">
                                                    <span className="text-slate-500">Balance Due:</span>
                                                    <span className="text-rose-600">
                                                        ₹{Math.max(0, totals.total - (Number(initialPayAmount) || 0)).toLocaleString()}
                                                    </span>
                                                </div>
                                            </div>
                                        )}

                                        <div>
                                            <label className="text-[11px] font-semibold text-slate-500 block mb-1">
                                                UTR / Ref No. (Optional)
                                            </label>
                                            <input
                                                type="text"
                                                className="input-field py-1.5 text-xs"
                                                placeholder="Transaction or cheque reference"
                                                value={initialPayRef}
                                                onChange={(e) => setInitialPayRef(e.target.value)}
                                            />
                                        </div>
                                    </div>
                                )}
                            </div>
                        )}

                        <button
                            type="submit"
                            disabled={loading}
                            className="w-full btn-primary py-3.5 mt-2"
                        >
                            <Save size={18} />
                            <span>{loading ? 'Processing...' : (isEditMode ? 'Update Order' : 'Place Order')}</span>
                        </button>
                    </div>
                </div>
            </form>

            {isEditMode && returns.length > 0 && (
                <div className="bg-white rounded-2xl shadow-sm border border-slate-100 p-6 space-y-3">
                    <h3 className="text-sm font-bold text-slate-800">Returns & Billing Adjustments ({returns.length})</h3>
                    <div className="divide-y divide-slate-100">
                        {returns.map((ret) => (
                            <div key={ret.id} className="py-3 flex flex-col sm:flex-row sm:items-center justify-between gap-2 text-sm">
                                <div>
                                    <div className="font-bold text-slate-900">
                                        {ret.returnNumber} <span className="text-xs font-normal text-slate-500">• {ret.returnDate}</span>
                                    </div>
                                    <div className="text-xs text-slate-500">
                                        {ret.reason || 'Customer item return'}
                                        {ret.restocked ? ' • Inventory Restocked' : ''}
                                    </div>
                                    <div className="text-xs text-slate-600 mt-1">
                                        {(ret.items || []).map((ri) => `${ri.productName} × ${ri.quantity}`).join(', ')}
                                    </div>
                                </div>
                                <div className="text-right">
                                    <div className="font-extrabold text-rose-600">-₹{Number(ret.returnedTotal || 0).toLocaleString()}</div>
                                    {Number(ret.refundAmount || 0) > 0 && (
                                        <div className="text-xs text-teal font-semibold">
                                            Refund: ₹{Number(ret.refundAmount).toLocaleString()} ({ret.refundMethod || 'CASH'})
                                        </div>
                                    )}
                                </div>
                            </div>
                        ))}
                    </div>
                </div>
            )}

            <OrderReturnModal
                open={showReturnModal}
                order={formData}
                onClose={() => setShowReturnModal(false)}
                onSuccess={() => fetchOrder()}
            />

            {/* Lightbox Modal (BUG-096) */}
            {lightboxImage && (
                <div
                    className="fixed inset-0 z-50 bg-black/80 flex items-center justify-center p-4"
                    onClick={() => setLightboxImage(null)}
                >
                    <div className="relative max-w-4xl max-h-[90vh] bg-white p-2 rounded-2xl overflow-hidden shadow-2xl">
                        <button
                            type="button"
                            onClick={() => setLightboxImage(null)}
                            className="absolute top-3 right-3 bg-slate-900/60 hover:bg-slate-900 text-white p-1.5 rounded-full z-10 transition-colors"
                        >
                            <X size={18} />
                        </button>
                        <img
                            src={lightboxImage}
                            alt="Enlarged Reference Pad"
                            className="max-h-[85vh] w-auto object-contain rounded-xl"
                        />
                    </div>
                </div>
            )}
        </div>
    );
};

export default OrderFormPage;
