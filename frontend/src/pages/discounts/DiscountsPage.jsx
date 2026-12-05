import { useEffect, useMemo, useState } from 'react';
import { Percent, Pencil, Plus, RefreshCw, Trash2 } from 'lucide-react';
import toast from 'react-hot-toast';
import { brandService, categoryService } from '../../services/productService';
import discountRuleService from '../../services/discountRuleService';

const customerTypes = ['RETAIL', 'WHOLESALE', 'CONTRACTOR', 'BUILDER'];
const blankRule = {
    brandId: '', categoryId: '', customerType: '', discountPercent: '0', maxDiscountPercent: '0',
    effectiveFrom: '', effectiveTo: '', isActive: true, notes: ''
};

const DiscountsPage = () => {
    const [rules, setRules] = useState([]);
    const [brands, setBrands] = useState([]);
    const [categories, setCategories] = useState([]);
    const [form, setForm] = useState(blankRule);
    const [editingId, setEditingId] = useState(null);
    const [loading, setLoading] = useState(true);
    const [saving, setSaving] = useState(false);
    const [confirmingDeleteId, setConfirmingDeleteId] = useState(null);
    const [deletingId, setDeletingId] = useState(null);
    const brandNames = useMemo(() => new Map(brands.map((brand) => [String(brand.id), brand.name])), [brands]);
    const categoryNames = useMemo(() => new Map(categories.map((category) => [String(category.id), category.name])), [categories]);

    const loadData = async () => {
        setLoading(true);
        try {
            const [rulesRes, brandsRes, categoriesRes] = await Promise.all([
                discountRuleService.getAll(), brandService.getActive(), categoryService.getActive()
            ]);
            setRules(rulesRes.data || []);
            setBrands(brandsRes.data || []);
            setCategories(categoriesRes.data || []);
        } catch (error) {
            toast.error(error.response?.data?.message || 'Could not load discount rules');
        } finally {
            setLoading(false);
        }
    };

    useEffect(() => { loadData(); }, []);

    const resetForm = () => {
        setForm(blankRule);
        setEditingId(null);
    };

    const editRule = (rule) => {
        setEditingId(rule.id);
        setForm({
            brandId: rule.brandId ? String(rule.brandId) : '',
            categoryId: rule.categoryId ? String(rule.categoryId) : '',
            customerType: rule.customerType || '',
            discountPercent: String(rule.discountPercent ?? 0),
            maxDiscountPercent: String(rule.maxDiscountPercent ?? 0),
            effectiveFrom: rule.effectiveFrom || '',
            effectiveTo: rule.effectiveTo || '',
            isActive: rule.isActive !== false,
            notes: rule.notes || ''
        });
        window.scrollTo({ top: 0, behavior: 'smooth' });
    };

    const handleSubmit = async (event) => {
        event.preventDefault();
        if (!form.brandId && !form.categoryId) {
            toast.error('Choose a brand, a category, or both to scope this rule.');
            return;
        }
        if (form.customerType && (!form.brandId || !form.categoryId)) {
            toast.error('Customer-type rules require both a brand and category.');
            return;
        }
        const discount = Number(form.discountPercent);
        const maximum = Number(form.maxDiscountPercent);
        if (discount < 0 || discount > maximum || maximum > 100) {
            toast.error('Set percentages so 0 ≤ discount ≤ maximum ≤ 100.');
            return;
        }
        const payload = {
            brandId: form.brandId ? Number(form.brandId) : null,
            categoryId: form.categoryId ? Number(form.categoryId) : null,
            customerType: form.customerType || null,
            discountPercent: discount,
            maxDiscountPercent: maximum,
            effectiveFrom: form.effectiveFrom || null,
            effectiveTo: form.effectiveTo || null,
            isActive: form.isActive,
            notes: form.notes.trim() || null
        };
        setSaving(true);
        let saved = false;
        try {
            if (editingId) await discountRuleService.update(editingId, payload);
            else await discountRuleService.create(payload);
            toast.success(editingId ? 'Discount rule updated' : 'Discount rule created');
            resetForm();
            saved = true;
        } catch (error) {
            toast.error(error.response?.data?.message || 'Could not save the discount rule');
        } finally {
            setSaving(false);
        }
        if (saved) await loadData();
    };

    const removeRule = async (rule) => {
        setDeletingId(rule.id);
        try {
            await discountRuleService.delete(rule.id);
            setRules((current) => current.filter((item) => item.id !== rule.id));
            if (editingId === rule.id) resetForm();
            setConfirmingDeleteId(null);
            toast.success('Discount rule deleted');
        } catch (error) {
            toast.error(error.response?.data?.message || 'Could not delete the discount rule');
        } finally {
            setDeletingId(null);
        }
    };

    const scopeLabel = (rule) => {
        const brand = rule.brandId ? brandNames.get(String(rule.brandId)) : null;
        const category = rule.categoryId ? categoryNames.get(String(rule.categoryId)) : null;
        return [brand, category, rule.customerType].filter(Boolean).join(' · ') || 'Unscoped';
    };

    return (
        <div className="mx-auto max-w-7xl space-y-7 pb-12">
            <header className="flex flex-wrap items-end justify-between gap-4">
                <div>
                    <p className="text-xs font-semibold uppercase tracking-[0.2em] text-teal-700">Pricing controls</p>
                    <h1 className="mt-2 text-3xl font-semibold tracking-tight text-slate-950">Discount matrix</h1>
                    <p className="mt-2 max-w-2xl text-sm text-slate-600">Set store-specific recommended discounts and maximum sales discounts by brand, category, and customer type.</p>
                </div>
                <button type="button" onClick={loadData} className="inline-flex items-center gap-2 rounded-xl border border-slate-200 bg-white px-4 py-2.5 text-sm font-semibold text-slate-700 shadow-sm hover:bg-slate-50">
                    <RefreshCw size={15} /> Refresh
                </button>
            </header>

            <section className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm sm:p-7">
                <div className="mb-5 flex items-center gap-3">
                    <span className="rounded-xl bg-teal-50 p-2.5 text-teal-700"><Percent size={18} /></span>
                    <div>
                        <h2 className="font-semibold text-slate-900">{editingId ? 'Edit discount rule' : 'Create discount rule'}</h2>
                        <p className="text-xs text-slate-500">Category rules inherit down to products in child categories.</p>
                    </div>
                </div>
                <form onSubmit={handleSubmit} className="grid grid-cols-1 gap-4 md:grid-cols-2 xl:grid-cols-4">
                    <label className="space-y-1.5 text-xs font-semibold text-slate-600">Brand
                        <select className="input-field w-full text-sm" value={form.brandId} onChange={(e) => setForm({ ...form, brandId: e.target.value, customerType: e.target.value && form.categoryId ? form.customerType : '' })}>
                            <option value="">Any brand</option>
                            {brands.map((brand) => <option key={brand.id} value={brand.id}>{brand.name}</option>)}
                        </select>
                    </label>
                    <label className="space-y-1.5 text-xs font-semibold text-slate-600">Category
                        <select className="input-field w-full text-sm" value={form.categoryId} onChange={(e) => setForm({ ...form, categoryId: e.target.value, customerType: form.brandId && e.target.value ? form.customerType : '' })}>
                            <option value="">Any category</option>
                            {categories.map((category) => <option key={category.id} value={category.id}>{category.name}</option>)}
                        </select>
                    </label>
                    <label className="space-y-1.5 text-xs font-semibold text-slate-600">Customer type
                        <select className="input-field w-full text-sm disabled:bg-slate-50" value={form.customerType} disabled={!form.brandId || !form.categoryId} onChange={(e) => setForm({ ...form, customerType: e.target.value })}>
                            <option value="">All customer types</option>
                            {customerTypes.map((type) => <option key={type} value={type}>{type}</option>)}
                        </select>
                    </label>
                    <label className="space-y-1.5 text-xs font-semibold text-slate-600">Suggested discount (%)
                        <input className="input-field w-full text-sm" type="number" min="0" max="100" step="0.01" required value={form.discountPercent} onChange={(e) => setForm({ ...form, discountPercent: e.target.value })} />
                    </label>
                    <label className="space-y-1.5 text-xs font-semibold text-slate-600">Maximum sales discount (%)
                        <input className="input-field w-full text-sm" type="number" min="0" max="100" step="0.01" required value={form.maxDiscountPercent} onChange={(e) => setForm({ ...form, maxDiscountPercent: e.target.value })} />
                    </label>
                    <label className="space-y-1.5 text-xs font-semibold text-slate-600">Effective from
                        <input className="input-field w-full text-sm" type="date" value={form.effectiveFrom} onChange={(e) => setForm({ ...form, effectiveFrom: e.target.value })} />
                    </label>
                    <label className="space-y-1.5 text-xs font-semibold text-slate-600">Effective to
                        <input className="input-field w-full text-sm" type="date" value={form.effectiveTo} onChange={(e) => setForm({ ...form, effectiveTo: e.target.value })} />
                    </label>
                    <label className="space-y-1.5 text-xs font-semibold text-slate-600">Notes
                        <input className="input-field w-full text-sm" maxLength="1000" value={form.notes} onChange={(e) => setForm({ ...form, notes: e.target.value })} placeholder="Optional internal note" />
                    </label>
                    <label className="flex items-center gap-2 self-end pb-3 text-sm font-medium text-slate-700">
                        <input type="checkbox" checked={form.isActive} onChange={(e) => setForm({ ...form, isActive: e.target.checked })} /> Active
                    </label>
                    <div className="flex items-center gap-2 md:col-span-2 xl:col-span-4">
                        <button type="submit" disabled={saving} className="btn-primary inline-flex items-center gap-2 disabled:opacity-60"><Plus size={16} />{saving ? 'Saving…' : editingId ? 'Save changes' : 'Add rule'}</button>
                        {editingId && <button type="button" onClick={resetForm} className="rounded-xl border border-slate-200 px-4 py-2.5 text-sm font-semibold text-slate-600 hover:bg-slate-50">Cancel edit</button>}
                    </div>
                </form>
            </section>

            <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm">
                <div className="flex items-center justify-between border-b border-slate-100 px-5 py-4 sm:px-7">
                    <div><h2 className="font-semibold text-slate-900">Store rules</h2><p className="text-xs text-slate-500">More specific rules take precedence over broader rules.</p></div>
                    <span className="rounded-full bg-slate-100 px-3 py-1 text-xs font-semibold text-slate-600">{rules.length} rules</span>
                </div>
                {loading ? <p className="p-7 text-sm text-slate-500">Loading rules…</p> : rules.length === 0 ? (
                    <div className="p-10 text-center"><Percent className="mx-auto mb-3 text-slate-300" size={28} /><p className="font-medium text-slate-700">No discount rules configured</p><p className="mt-1 text-sm text-slate-500">Create a rule to give sales staff a suggested discount and maximum discount cap.</p></div>
                ) : (
                    <div className="overflow-x-auto">
                        <table className="w-full min-w-[760px] text-left text-sm">
                            <thead className="bg-slate-50 text-xs uppercase tracking-wide text-slate-500"><tr><th className="px-5 py-3">Scope</th><th className="px-5 py-3">Suggested</th><th className="px-5 py-3">Maximum</th><th className="px-5 py-3">Effective dates</th><th className="px-5 py-3">Status</th><th className="px-5 py-3 text-right">Actions</th></tr></thead>
                            <tbody className="divide-y divide-slate-100">
                                {rules.map((rule) => <tr key={rule.id} className="hover:bg-slate-50/70">
                                    <td className="px-5 py-4"><p className="font-semibold text-slate-800">{scopeLabel(rule)}</p>{rule.notes && <p className="mt-1 max-w-xs truncate text-xs text-slate-500">{rule.notes}</p>}</td>
                                    <td className="px-5 py-4 font-medium tabular-nums">{Number(rule.discountPercent).toFixed(2)}%</td>
                                    <td className="px-5 py-4 font-medium tabular-nums">{Number(rule.maxDiscountPercent).toFixed(2)}%</td>
                                    <td className="px-5 py-4 text-xs text-slate-600">{rule.effectiveFrom || 'Any date'} – {rule.effectiveTo || 'No end'}</td>
                                    <td className="px-5 py-4"><span className={`rounded-full px-2.5 py-1 text-xs font-semibold ${rule.isActive ? 'bg-emerald-50 text-emerald-700' : 'bg-slate-100 text-slate-500'}`}>{rule.isActive ? 'Active' : 'Inactive'}</span></td>
                                    <td className="px-5 py-4"><div className="flex justify-end gap-2">
                                        {confirmingDeleteId === rule.id ? (
                                            <>
                                                <button type="button" onClick={() => removeRule(rule)} disabled={deletingId === rule.id} className="rounded-lg bg-red-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-red-700 disabled:opacity-60">{deletingId === rule.id ? 'Deleting…' : 'Confirm delete'}</button>
                                                <button type="button" onClick={() => setConfirmingDeleteId(null)} disabled={deletingId === rule.id} className="rounded-lg border border-slate-200 px-3 py-1.5 text-xs font-semibold text-slate-600 hover:bg-slate-50">Cancel</button>
                                            </>
                                        ) : (
                                            <>
                                                <button type="button" onClick={() => editRule(rule)} aria-label={`Edit rule ${rule.id}`} className="rounded-lg p-2 text-slate-500 hover:bg-slate-100 hover:text-slate-900"><Pencil size={15} /></button>
                                                <button type="button" onClick={() => setConfirmingDeleteId(rule.id)} aria-label={`Delete rule ${rule.id}`} className="rounded-lg p-2 text-slate-500 hover:bg-red-50 hover:text-red-700"><Trash2 size={15} /></button>
                                            </>
                                        )}
                                    </div></td>
                                </tr>)}
                            </tbody>
                        </table>
                    </div>
                )}
            </section>
        </div>
    );
};

export default DiscountsPage;
