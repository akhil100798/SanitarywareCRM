import { useState, useEffect, useRef } from 'react';
import { useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { ArrowLeft, Save, Plus, Trash2, ShoppingCart, Search, Sparkles, Truck, ChevronUp, ChevronDown, Package } from 'lucide-react';
import quotationService from '../../services/quotationService';
import orderService from '../../services/orderService';
import customerService from '../../services/customerService';
import { productService } from '../../services/productService';
import toast from 'react-hot-toast';
import { calculateDocumentTotals, formatINR, round2 } from '../../utils/documentTotals';
import ProductSearchSelect from '../../components/ProductSearchSelect';
import BoqImportModal from './BoqImportModal';
import GenerateBackToBackPoModal from './GenerateBackToBackPoModal';
import { useAuthStore } from '../../store/authStore';
import discountRuleService from '../../services/discountRuleService';
import { Link } from 'react-router-dom';
import { applyLineItemDiscountResolutions, resolveLineItemDiscounts } from '../../utils/discountResolution';

const QuotationFormPage = () => {
    const user = useAuthStore((state) => state.user);
    const canGenerateBackToBackPo = ['ADMIN', 'MANAGER'].includes(user?.role);
    const { id } = useParams();
    const navigate = useNavigate();
    const [searchParams] = useSearchParams();
    const isEditMode = !!id;
    const discountResolutionRequestRef = useRef(0);

    const [loading, setLoading] = useState(false);
    const [isBoqModalOpen, setIsBoqModalOpen] = useState(searchParams.get('importBoq') === 'true');
    const [isBackToBackPoModalOpen, setIsBackToBackPoModalOpen] = useState(false);

    useEffect(() => {
        if (searchParams.get('importBoq') === 'true') {
            setIsBoqModalOpen(true);
        }
    }, [searchParams]);
    const [customers, setCustomers] = useState([]);
    const [products, setProducts] = useState([]);
    const [formData, setFormData] = useState({
        customerId: '',
        quotationDate: new Date().toISOString().split('T')[0],
        validUntil: new Date(Date.now() + 7 * 24 * 60 * 60 * 1000).toISOString().split('T')[0],
        taxPercentage: 18,
        discount: 0,
        notes: '',
        termsAndConditions: '1. Quotation valid for 7 days.\n2. 50% advance for orders.\n3. Delivery within 3-5 days of order confirmation.',
        items: []
    });

    const [productSearchQuery, setProductSearchQuery] = useState('');
    const totals = calculateDocumentTotals(formData);

    useEffect(() => {
        fetchInitialData();
        if (isEditMode) fetchQuotation();
    }, [id]);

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
            } catch {
                toast.error('Product search failed. Please try again.');
            }
        }, 300);
        return () => clearTimeout(timer);
    }, [productSearchQuery]);

    useEffect(() => {
        const handleBeforeUnload = (e) => {
            if (formData.items.length > 0) {
                e.preventDefault();
                e.returnValue = '';
            }
        };
        window.addEventListener('beforeunload', handleBeforeUnload);
        return () => window.removeEventListener('beforeunload', handleBeforeUnload);
    }, [formData.items.length]);

    const handleProductsUpdate = (newProds) => {
        setProducts(prev => {
            const map = new Map();
            prev.forEach(p => map.set(p.id, p));
            newProds.forEach(p => map.set(p.id, p));
            return Array.from(map.values());
        });
    };

    const handleBoqItemsImported = async (importedItems, appendMode) => {
        setProducts(prev => {
            const map = new Map(prev.map(p => [p.id, p]));
            importedItems.forEach(it => {
                if (it.productId && !map.has(it.productId)) {
                    map.set(it.productId, {
                        id: it.productId,
                        name: it.productName,
                        sku: it.productSku,
                        barcode: it.barcode,
                        hsnCode: it.hsnCode,
                        gstRate: it.gstRate,
                        sellingPrice: it.unitPrice
                    });
                }
            });
            return Array.from(map.values());
        });

        const resolvedItems = await Promise.all(importedItems.map(async (item) => {
            if (!item.productId) return item;
            try {
                const resolution = (await discountRuleService.resolve(item.productId, formData.customerId)).data;
                return { ...item, discountPercentage: resolution.discountPercent ?? 0,
                    maxDiscountPercent: resolution.maxDiscountPercent, matchedScope: resolution.matchedScope };
            } catch { return item; }
        }));
        setFormData(prev => ({
            ...prev,
            items: appendMode ? [...prev.items, ...resolvedItems] : resolvedItems
        }));
    };

    const fetchInitialData = () => {
        customerService.getActive()
            .then((response) => setCustomers(Array.isArray(response.data) ? response.data : []))
            .catch((error) => toast.error(error.response?.data?.message || 'Could not load customers. Please refresh and try again.'));

        productService.getAll({ isActive: true, isAvailable: true, size: 25 })
            .then((response) => handleProductsUpdate(response.data?.content || response.data || []))
            .catch((error) => toast.error(error.response?.data?.message || 'Could not load products. Please refresh and try again.'));
    };

    const fetchQuotation = async () => {
        try {
            setLoading(true);
            const res = await quotationService.getById(id);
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
                        stockQuantity: item.stockQuantity,
                    }));
                if (lineProducts.length > 0) {
                    handleProductsUpdate(lineProducts);
                }
            }
            setFormData(qData);
        } catch (error) {
            toast.error('Failed to load quotation');
            navigate('/quotations');
        } finally {
            setLoading(false);
        }
    };

    const addItem = () => {
        setFormData({
            ...formData,
            items: [...formData.items, { productId: '', quantity: 1, unitPrice: 0, discountPercentage: 0, lineTotal: 0, notes: '' }]
        });
    };

    const removeItem = (index) => {
        const newItems = formData.items.filter((_, i) => i !== index);
        setFormData({ ...formData, items: newItems });
    };

    // BUG-082: Preserve all item references, notes, and transient inputs during re-order
    const moveItem = (index, direction) => {
        const targetIndex = index + direction;
        if (targetIndex < 0 || targetIndex >= formData.items.length) return;
        const newItems = [...formData.items];
        const temp = newItems[index];
        newItems[index] = newItems[targetIndex];
        newItems[targetIndex] = temp;
        setFormData({ ...formData, items: newItems });
    };

    const handleProductChange = (index, productId, product) => {
        const newItems = [...formData.items];
        const item = { ...newItems[index], productId: productId || '' };
        item.discountManuallyOverridden = false;
        item.discountPercentage = 0;
        item.suggestedDiscountPercent = 0;

        const prod = product || products.find(p => p.id === parseInt(productId, 10));
        if (prod) {
            item.unitPrice = (prod.sellingPrice != null && prod.sellingPrice > 0)
                ? prod.sellingPrice
                : (prod.mrp != null ? prod.mrp : 0);
            if (item.unitPrice === 0) {
                toast.error('Selected product has no selling price or MRP configured');
            }
            item.productName = prod.name;
            item.productSku = prod.sku;
            item.barcode = prod.barcode;
            item.hsnCode = prod.hsnCode;
            item.gstRate = prod.gstRate;
        } else if (!productId) {
            item.unitPrice = 0;
            item.productName = '';
            item.productSku = '';
            item.barcode = '';
            item.hsnCode = '';
            item.gstRate = 0;
        }

        const qty = item.quantity === '' ? 0 : (Number(item.quantity) || 0);
        const price = item.unitPrice === '' ? 0 : (Number(item.unitPrice) || 0);
        const disc = item.discountPercentage === '' ? 0 : (Number(item.discountPercentage) || 0);
        const sub = price * qty;
        item.lineTotal = round2(sub - (sub * disc) / 100);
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

    // BUG-077: Handle empty string inputs without flashing NaN
    const handleItemChange = (index, field, value) => {
        const newItems = [...formData.items];
        const item = { ...newItems[index], [field]: value };
        if (field === 'discountPercentage') item.discountManuallyOverridden = true;

        const qty = item.quantity === '' ? 0 : (Number(item.quantity) || 0);
        const price = item.unitPrice === '' ? 0 : (Number(item.unitPrice) || 0);
        const disc = item.discountPercentage === '' ? 0 : (Number(item.discountPercentage) || 0);
        const sub = price * qty;
        item.lineTotal = round2(sub - (sub * disc) / 100);
        newItems[index] = item;
        setFormData({ ...formData, items: newItems });
    };

    const submittingRef = useRef(false);

    const handleSubmit = async (e) => {
        e.preventDefault();
        if (submittingRef.current) return;
        if (!formData.customerId) {
            toast.error('Please select a customer');
            return;
        }
        if (formData.items.length === 0) {
            toast.error('Please add at least one line item');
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
        if (totals.total <= 0) {
            toast.error('Quotation total must be greater than ₹0. Check discounts and unit prices.');
            return;
        }

        try {
            submittingRef.current = true;
            setLoading(true);
            const dataToSave = {
                ...formData,
                ...totals,
                customerId: Number(formData.customerId),
                taxPercentage: Number(formData.taxPercentage) || 0,
                discount: Number(formData.discount) || 0,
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
                await quotationService.update(id, dataToSave);
                toast.success('Quotation updated');
            } else {
                await quotationService.create(dataToSave);
                toast.success('Quotation created');
            }
            navigate('/quotations');
        } catch (error) {
            toast.error(error.response?.data?.message || 'Failed to save quotation');
        } finally {
            submittingRef.current = false;
            setLoading(false);
        }
    };

    const handleConvertToOrder = async () => {
        if (window.confirm('Convert this quotation to an order? This will create a pending order and mark this quotation as converted.')) {
            try {
                setLoading(true);
                const res = await orderService.createFromQuotation(id);
                toast.success('Converted to Order successfully!');
                navigate(`/orders/edit/${res.data.id}`);
            } catch (error) {
                toast.error('Failed to convert to order');
            } finally {
                setLoading(false);
            }
        }
    };

    if (loading && isEditMode) {
        return (
            <div className="flex flex-col justify-center items-center h-96 space-y-4">
                <div className="w-10 h-10 border-4 border-teal border-t-transparent rounded-full animate-spin"></div>
                <p className="text-slate-500 font-semibold text-sm">Assembling quotation parameters...</p>
            </div>
        );
    }

    return (
        <div className="max-w-6xl mx-auto w-full space-y-6">
            <div className="flex items-center justify-between">
                <button
                    onClick={() => navigate('/quotations')}
                    className="flex items-center text-slate-500 hover:text-slate-900 transition-colors font-semibold text-sm group"
                >
                    <ArrowLeft size={16} className="mr-2 group-hover:-translate-x-0.5 transition-transform" />
                    Back to Quotations
                </button>
                <div className="flex space-x-2">
                    {isEditMode && canGenerateBackToBackPo && (
                        <button
                            type="button"
                            className="bg-amber-600 hover:bg-amber-700 text-white px-4 py-2.5 rounded-xl font-semibold text-sm transition-all flex items-center shadow-md active:scale-95 duration-150"
                            onClick={() => setIsBackToBackPoModalOpen(true)}
                        >
                            <Truck size={16} className="mr-2" />
                            <span>Generate Back-to-Back PO</span>
                        </button>
                    )}
                    {isEditMode && formData.status !== 'CONVERTED' && (
                        <button
                            type="button"
                            className="bg-emerald-600 hover:bg-emerald-700 text-white px-4 py-2.5 rounded-xl font-semibold text-sm transition-all flex items-center shadow-md active:scale-95 duration-150"
                            onClick={handleConvertToOrder}
                            disabled={loading}
                        >
                            <ShoppingCart size={16} className="mr-2" />
                            {loading ? 'Converting...' : 'Convert to Order'}
                        </button>
                    )}
                </div>
            </div>

            <form onSubmit={handleSubmit} className="space-y-6">
                {/* Meta details */}
                <div className="bg-white rounded-2xl shadow-sm border border-slate-100 p-6">
                    <h2 className="text-xl font-bold text-slate-900 tracking-tight mb-5">
                        {isEditMode ? 'Edit Sales Quotation' : 'Create Sales Quotation'}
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
                                {customers.map(c => <option key={c.id} value={c.id}>{c.name}</option>)}
                            </select>
                            {customers.length === 0 && <p className="text-xs text-amber-700">No active customers found. <Link className="font-semibold underline" to="/customers/new">Create a customer</Link>.</p>}
                        </div>
                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-500">Quotation Date</label>
                            <input
                                type="date"
                                className="input-field text-sm"
                                value={formData.quotationDate}
                                onChange={(e) => setFormData({ ...formData, quotationDate: e.target.value })}
                            />
                        </div>
                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-500">Valid Until</label>
                            <input
                                type="date"
                                className="input-field text-sm"
                                value={formData.validUntil}
                                onChange={(e) => setFormData({ ...formData, validUntil: e.target.value })}
                            />
                        </div>
                    </div>
                </div>

                {/* Items Canvas */}
                <div className="bg-white rounded-2xl shadow-sm border border-slate-100 overflow-visible w-full max-w-full">
                    <div className="p-4 bg-slate-50 border-b border-slate-100 flex flex-col sm:flex-row justify-between sm:items-center gap-3">
                        <div className="flex items-center gap-3">
                            <h3 className="text-sm font-bold text-slate-700">Estimate Items Line</h3>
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
                        <div className="flex items-center gap-2">
                            <button
                                type="button"
                                onClick={() => setIsBoqModalOpen(true)}
                                className="px-3 py-1.5 rounded-xl border border-teal/40 bg-teal/5 text-teal hover:bg-teal/15 flex items-center text-xs font-bold transition-all shadow-sm"
                            >
                                <Sparkles size={14} className="mr-1.5 text-teal" />
                                <span>Import from PDF / Excel (BOQ)</span>
                            </button>
                            <button
                                type="button"
                                onClick={addItem}
                                className="text-teal hover:text-teal-800 flex items-center text-xs font-bold transition-colors"
                            >
                                <Plus size={16} className="mr-1" /> Add Line Item
                            </button>
                        </div>
                    </div>
                    {formData.items.length === 0 ? (
                        <div className="py-12 px-4 text-center">
                            <Package size={40} className="mx-auto text-slate-300 mb-2" />
                            <p className="text-sm font-semibold text-slate-700">No line items added yet</p>
                            <p className="text-xs text-slate-400 mt-1">Click 'Add Line Item' above or import items via BOQ.</p>
                            <button
                                type="button"
                                onClick={addItem}
                                className="btn-primary text-xs px-3.5 py-1.5 mt-3 inline-flex items-center gap-1.5"
                            >
                                <Plus size={14} />
                                <span>Add Line Item</span>
                            </button>
                        </div>
                    ) : (
                        <div className="overflow-x-auto">
                            <table className="w-full text-left border-collapse">
                                <thead>
                                    <tr className="bg-slate-50 border-b border-slate-100 text-slate-500 text-xxs font-bold uppercase tracking-wider">
                                        <th className="px-4 py-3 min-w-[280px]">Product SKU / Name</th>
                                        <th className="px-4 py-3 w-28">Quantity</th>
                                        <th className="px-4 py-3 w-36">Unit Price</th>
                                        <th className="px-4 py-3 w-28">Discount %</th>
                                        <th className="px-4 py-3 w-36">Line Total</th>
                                        <th className="px-4 py-3 w-28 text-right">Actions</th>
                                    </tr>
                                </thead>
                                <tbody className="divide-y divide-slate-100">
                                    {formData.items.map((item, index) => {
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
                                                        </div>
                                                    )}
                                                </td>
                                                <td className="px-4 py-3">
                                                    <input
                                                        type="number"
                                                        min="1"
                                                        name="quantity"
                                                        className="w-full p-2.5 text-sm border border-slate-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-teal/30 focus:border-teal text-center"
                                                        value={item.quantity === '' ? '' : item.quantity}
                                                        onChange={(e) => {
                                                            const val = e.target.value;
                                                            handleItemChange(index, 'quantity', val === '' ? '' : parseInt(val, 10));
                                                        }}
                                                    />
                                                    {item.maxDiscountPercent != null && <p className="mt-1 text-[10px] text-slate-500">Suggested {item.suggestedDiscountPercent ?? item.discountPercentage ?? 0}% · maximum {item.maxDiscountPercent}%</p>}
                                                </td>
                                                <td className="px-4 py-3 font-bold text-slate-800">
                                                    ₹{(item.unitPrice || 0).toLocaleString()}
                                                </td>
                                                <td className="px-4 py-3">
                                                    <input
                                                        type="number"
                                                        min="0" max="100"
                                                        step="0.01"
                                                        name="discountPercentage"
                                                        className="w-full p-2.5 text-sm border border-slate-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-teal/30 focus:border-teal text-center"
                                                        value={item.discountPercentage === '' ? '' : item.discountPercentage}
                                                        onChange={(e) => {
                                                            const val = e.target.value;
                                                            handleItemChange(index, 'discountPercentage', val === '' ? '' : parseFloat(val));
                                                        }}
                                                    />
                                                </td>
                                                <td className="px-4 py-3 font-extrabold text-slate-900">
                                                    ₹{formatINR(item.lineTotal)}
                                                </td>
                                                <td className="px-4 py-3 text-right">
                                                    <div className="flex items-center justify-end space-x-1">
                                                        <button
                                                            type="button"
                                                            disabled={index === 0}
                                                            onClick={() => moveItem(index, -1)}
                                                            className="p-1.5 text-slate-400 hover:text-slate-700 disabled:opacity-20 disabled:hover:text-slate-400 rounded-lg hover:bg-slate-100 transition-all"
                                                            title="Move Up"
                                                            aria-label="Move item up"
                                                        >
                                                            <ChevronUp size={15} />
                                                        </button>
                                                        <button
                                                            type="button"
                                                            disabled={index === formData.items.length - 1}
                                                            onClick={() => moveItem(index, 1)}
                                                            className="p-1.5 text-slate-400 hover:text-slate-700 disabled:opacity-20 disabled:hover:text-slate-400 rounded-lg hover:bg-slate-100 transition-all"
                                                            title="Move Down"
                                                            aria-label="Move item down"
                                                        >
                                                            <ChevronDown size={15} />
                                                        </button>
                                                        <button
                                                            type="button"
                                                            onClick={() => removeItem(index)}
                                                            className="p-1.5 text-slate-400 hover:text-red-600 rounded-lg hover:bg-slate-100 transition-all"
                                                            title="Delete Line Item"
                                                            aria-label="Delete line item"
                                                        >
                                                            <Trash2 size={15} />
                                                        </button>
                                                    </div>
                                                </td>
                                            </tr>
                                        );
                                    })}
                                </tbody>
                            </table>
                        </div>
                    )}
                </div>

                {/* Terms and Invoice Summary */}
                <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
                    <div className="bg-white rounded-2xl shadow-sm border border-slate-100 p-6 space-y-4">
                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-500">Internal Memo Notes</label>
                            <textarea
                                className="w-full p-3 border border-slate-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-teal/30 focus:border-teal h-24 text-sm resize-none"
                                value={formData.notes}
                                onChange={(e) => setFormData({ ...formData, notes: e.target.value })}
                            />
                        </div>
                        <div className="space-y-1.5">
                            <label className="text-xs font-semibold text-slate-500">Terms & Conditions</label>
                            <textarea
                                className="w-full p-3 border border-slate-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-teal/30 focus:border-teal h-28 text-sm resize-none"
                                value={formData.termsAndConditions}
                                onChange={(e) => setFormData({ ...formData, termsAndConditions: e.target.value })}
                            />
                        </div>
                    </div>

                    <div className="bg-white rounded-2xl shadow-sm border border-slate-100 p-6 space-y-4 h-fit">
                        <div className="flex justify-between text-slate-500 font-semibold text-sm">
                            <span>Subtotal</span>
                            <span className="text-slate-900">₹{formatINR(totals.subtotal)}</span>
                        </div>
                        <div className="flex justify-between items-center">
                            <div className="flex items-center text-slate-500 font-semibold text-sm">
                                <span>Tax (%)</span>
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
                            <span>Manual Deduction Discount</span>
                            <input
                                type="number"
                                className="w-32 p-1.5 border border-slate-200 rounded-lg text-right text-xs"
                                value={formData.discount}
                                onChange={(e) => setFormData({ ...formData, discount: parseFloat(e.target.value) || 0 })}
                            />
                        </div>
                        <div className="pt-4 border-t border-slate-100 flex justify-between items-center">
                            <span className="text-base font-bold text-slate-900">Net Estimated Amount</span>
                            <span className="text-2xl font-extrabold text-teal">₹{formatINR(totals.total)}</span>
                        </div>
                        <button
                            type="submit"
                            disabled={loading}
                            className="w-full btn-primary py-3.5 mt-2"
                        >
                            <Save size={18} />
                            <span>{loading ? 'Saving...' : 'Save Sales Quotation'}</span>
                        </button>
                    </div>
                </div>
            </form>

            <BoqImportModal
                isOpen={isBoqModalOpen}
                onClose={() => setIsBoqModalOpen(false)}
                onImportItems={handleBoqItemsImported}
            />

            {isEditMode && (
                <GenerateBackToBackPoModal
                    isOpen={isBackToBackPoModalOpen}
                    onClose={() => setIsBackToBackPoModalOpen(false)}
                    quotation={{
                        id,
                        quotationNumber: formData.quotationNumber,
                        customerName: customers.find(c => c.id === Number(formData.customerId))?.name
                    }}
                    onOrdersCreated={() => {
                        fetchQuotation();
                    }}
                />
            )}
        </div>
    );
};

export default QuotationFormPage;
