import React, { useEffect, useMemo, useState } from 'react';
import {
    Building2,
    Loader2,
    Pencil,
    PlusCircle,
    Power,
    RefreshCw,
    Search,
    UserPlus,
    Users,
    X,
} from 'lucide-react';
import toast from 'react-hot-toast';
import { platformStoreService } from '../../services/platformStoreService';
import { StatusPill } from '../../components/ui/StatusPill';
import { TableSkeleton } from '../../components/ui/TableSkeleton';
import { EmptyState } from '../../components/ui/EmptyState';
import type {
    CreatePlatformStoreRequestDTO,
    CreateStoreOwnerRequestDTO,
    PlatformStoreDTO,
    UpdatePlatformStoreRequestDTO,
} from '../../types/dto';

interface AxiosErrorShape {
    response?: {
        data?: {
            message?: string;
        };
    };
}

const getApiError = (error: unknown, fallback: string): string => {
    const err = error as AxiosErrorShape | undefined;
    return err?.response?.data?.message || fallback;
};

const initialCreateForm: CreatePlatformStoreRequestDTO = {
    code: '',
    name: '',
    gstNumber: '',
    contactEmail: '',
    contactPhone: '',
    currencySymbol: 'INR',
    ownerFullName: '',
    ownerUsername: '',
    ownerEmail: '',
    ownerPhoneNumber: '',
    ownerPassword: '',
};

const initialOwnerForm: CreateStoreOwnerRequestDTO = {
    username: '',
    email: '',
    password: '',
    fullName: '',
    phoneNumber: '',
};

const PlatformStoresPage: React.FC = () => {
    const [stores, setStores] = useState<PlatformStoreDTO[]>([]);
    const [loading, setLoading] = useState<boolean>(true);
    const [loadError, setLoadError] = useState<string>('');
    const [searchQuery, setSearchQuery] = useState<string>('');
    const [creating, setCreating] = useState<boolean>(false);
    const [togglingId, setTogglingId] = useState<number | null>(null);
    const [createForm, setCreateForm] = useState<CreatePlatformStoreRequestDTO>(initialCreateForm);

    const [editingStore, setEditingStore] = useState<PlatformStoreDTO | null>(null);
    const [editForm, setEditForm] = useState<UpdatePlatformStoreRequestDTO>({
        name: '',
        gstNumber: '',
        contactEmail: '',
        contactPhone: '',
    });
    const [savingEdit, setSavingEdit] = useState<boolean>(false);

    const [ownerTargetStore, setOwnerTargetStore] = useState<PlatformStoreDTO | null>(null);
    const [ownerForm, setOwnerForm] = useState<CreateStoreOwnerRequestDTO>(initialOwnerForm);
    const [savingOwner, setSavingOwner] = useState<boolean>(false);

    const loadStores = async () => {
        try {
            setLoading(true);
            setLoadError('');
            const data = await platformStoreService.list();
            setStores(data);
        } catch (error) {
            const msg = getApiError(error, 'Failed to load platform stores');
            setLoadError(msg);
            toast.error(msg);
        } finally {
            setLoading(false);
        }
    };

    useEffect(() => {
        void loadStores();
    }, []);

    const metrics = useMemo(() => {
        const total = stores.length;
        const active = stores.filter((s) => Boolean(s.isActive)).length;
        const suspended = total - active;
        const users = stores.reduce((sum, s) => sum + Number(s.userCount ?? 0), 0);
        return { total, active, suspended, users };
    }, [stores]);

    const filteredStores = useMemo(() => {
        const q = searchQuery.trim().toLowerCase();
        if (!q) return stores;
        return stores.filter((s) =>
            (s.name ?? '').toLowerCase().includes(q)
            || (s.code ?? '').toLowerCase().includes(q)
            || (s.contactEmail ?? '').toLowerCase().includes(q)
            || (s.gstNumber ?? '').toLowerCase().includes(q)
        );
    }, [stores, searchQuery]);

    const handleCreateStore = async (e: React.FormEvent) => {
        e.preventDefault();
        try {
            setCreating(true);
            const created = await platformStoreService.create({
                ...createForm,
                code: createForm.code.trim().toUpperCase(),
                name: createForm.name.trim(),
                gstNumber: createForm.gstNumber?.trim() || undefined,
                contactEmail: createForm.contactEmail?.trim() || undefined,
                contactPhone: createForm.contactPhone?.trim() || undefined,
                currencySymbol: createForm.currencySymbol?.trim() || 'INR',
                ownerFullName: createForm.ownerFullName.trim(),
                ownerUsername: createForm.ownerUsername.trim(),
                ownerEmail: createForm.ownerEmail.trim(),
                ownerPhoneNumber: createForm.ownerPhoneNumber?.trim() || undefined,
            });
            setCreateForm(initialCreateForm);
            toast.success(`Store ${created.name} onboarded`);
            await loadStores();
        } catch (error) {
            toast.error(getApiError(error, 'Could not onboard store'));
        } finally {
            setCreating(false);
        }
    };

    const handleToggleStatus = async (store: PlatformStoreDTO) => {
        if (store.id == null) return;
        const nextActive = !store.isActive;
        try {
            setTogglingId(store.id);
            await platformStoreService.updateStatus(store.id, nextActive);
            toast.success(nextActive ? `${store.name} activated` : `${store.name} suspended`);
            await loadStores();
        } catch (error) {
            toast.error(getApiError(error, 'Could not update store status'));
        } finally {
            setTogglingId(null);
        }
    };

    const openEditModal = (store: PlatformStoreDTO) => {
        setEditingStore(store);
        setEditForm({
            name: store.name ?? '',
            gstNumber: store.gstNumber ?? '',
            contactEmail: store.contactEmail ?? '',
            contactPhone: store.contactPhone ?? '',
        });
    };

    const handleSaveEdit = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!editingStore?.id) return;
        try {
            setSavingEdit(true);
            await platformStoreService.update(editingStore.id, {
                name: editForm.name.trim(),
                gstNumber: editForm.gstNumber?.trim() || undefined,
                contactEmail: editForm.contactEmail?.trim() || undefined,
                contactPhone: editForm.contactPhone?.trim() || undefined,
            });
            toast.success(`Updated ${editForm.name.trim()}`);
            setEditingStore(null);
            await loadStores();
        } catch (error) {
            toast.error(getApiError(error, 'Could not update store details'));
        } finally {
            setSavingEdit(false);
        }
    };

    const openAddOwnerModal = (store: PlatformStoreDTO) => {
        setOwnerTargetStore(store);
        setOwnerForm(initialOwnerForm);
    };

    const handleAddOwner = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!ownerTargetStore?.id) return;
        try {
            setSavingOwner(true);
            const createdOwner = await platformStoreService.addOwner(ownerTargetStore.id, {
                ...ownerForm,
                username: ownerForm.username.trim(),
                email: ownerForm.email.trim(),
                fullName: ownerForm.fullName.trim(),
                phoneNumber: ownerForm.phoneNumber?.trim() || undefined,
            });
            toast.success(`Added owner ${createdOwner.username} to ${ownerTargetStore.name}`);
            setOwnerTargetStore(null);
            await loadStores();
        } catch (error) {
            toast.error(getApiError(error, 'Could not add store owner'));
        } finally {
            setSavingOwner(false);
        }
    };

    return (
        <div className="space-y-6">
            {/* Page Header */}
            <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
                <div>
                    <h1 className="text-2xl font-extrabold text-slate-900 tracking-tight">
                        Platform Store Onboarding
                    </h1>
                    <p className="text-sm text-slate-500 mt-1">
                        Provision tenant stores with initial owners, inspect usage metrics, and control access status.
                    </p>
                </div>
                <button
                    type="button"
                    onClick={() => void loadStores()}
                    disabled={loading}
                    className="inline-flex items-center gap-2 px-3.5 py-2 rounded-xl border border-slate-200 bg-white text-slate-700 text-xs font-semibold hover:bg-slate-50 transition-all disabled:opacity-60 self-start sm:self-auto"
                >
                    <RefreshCw size={14} className={loading ? 'animate-spin' : ''} aria-hidden="true" />
                    <span>Refresh</span>
                </button>
            </div>

            {/* KPI Summary Cards */}
            <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
                {[
                    { label: 'Total Stores', value: metrics.total },
                    { label: 'Active Stores', value: metrics.active },
                    { label: 'Suspended Stores', value: metrics.suspended },
                    { label: 'Total Store Users', value: metrics.users },
                ].map((item) => (
                    <div
                        key={item.label}
                        className="bg-white border border-slate-200 rounded-2xl p-4 shadow-sm"
                    >
                        <p className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                            {item.label}
                        </p>
                        <p className="mt-2 text-2xl font-extrabold text-slate-900 tabular-nums">
                            {item.value}
                        </p>
                    </div>
                ))}
            </div>

            {/* Combined Create Store + Initial Owner Form */}
            <section className="bg-white border border-slate-200 rounded-2xl p-6 shadow-sm">
                <div className="flex items-center gap-2 mb-5">
                    <div className="p-2 rounded-xl bg-[#F0FDFA] text-[#0F766E]">
                        <PlusCircle size={18} aria-hidden="true" />
                    </div>
                    <div>
                        <h2 className="text-base font-bold text-slate-900">Onboard New Store</h2>
                        <p className="text-xs text-slate-500">
                            Creates the store record, default settings, and initial store ADMIN owner atomically.
                        </p>
                    </div>
                </div>

                <form onSubmit={handleCreateStore} className="space-y-5">
                    <div>
                        <h3 className="text-xs font-bold uppercase tracking-wider text-slate-500 mb-3">
                            Store Profile
                        </h3>
                        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4">
                            <div>
                                <label htmlFor="store-code" className="block text-xs font-semibold text-slate-700 mb-1">
                                    Store Code *
                                </label>
                                <input
                                    id="store-code"
                                    type="text"
                                    required
                                    maxLength={50}
                                    placeholder="e.g. BLR_SOUTH"
                                    value={createForm.code}
                                    onChange={(e) => setCreateForm((f) => ({ ...f, code: e.target.value }))}
                                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 uppercase focus:border-[#0F766E] focus:ring-2 focus:ring-[#CCFBF1] outline-none"
                                />
                            </div>
                            <div>
                                <label htmlFor="store-name" className="block text-xs font-semibold text-slate-700 mb-1">
                                    Store Name *
                                </label>
                                <input
                                    id="store-name"
                                    type="text"
                                    required
                                    maxLength={150}
                                    placeholder="Apex Sanitaryware Bengaluru"
                                    value={createForm.name}
                                    onChange={(e) => setCreateForm((f) => ({ ...f, name: e.target.value }))}
                                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-[#0F766E] focus:ring-2 focus:ring-[#CCFBF1] outline-none"
                                />
                            </div>
                            <div>
                                <label htmlFor="store-gst" className="block text-xs font-semibold text-slate-700 mb-1">
                                    GST Number
                                </label>
                                <input
                                    id="store-gst"
                                    type="text"
                                    maxLength={20}
                                    placeholder="29ABCDE1234F1Z5"
                                    value={createForm.gstNumber ?? ''}
                                    onChange={(e) => setCreateForm((f) => ({ ...f, gstNumber: e.target.value }))}
                                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-[#0F766E] focus:ring-2 focus:ring-[#CCFBF1] outline-none"
                                />
                            </div>
                            <div>
                                <label htmlFor="store-email" className="block text-xs font-semibold text-slate-700 mb-1">
                                    Contact Email
                                </label>
                                <input
                                    id="store-email"
                                    type="email"
                                    maxLength={100}
                                    placeholder="store@company.com"
                                    value={createForm.contactEmail ?? ''}
                                    onChange={(e) => setCreateForm((f) => ({ ...f, contactEmail: e.target.value }))}
                                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-[#0F766E] focus:ring-2 focus:ring-[#CCFBF1] outline-none"
                                />
                            </div>
                            <div>
                                <label htmlFor="store-phone" className="block text-xs font-semibold text-slate-700 mb-1">
                                    Contact Phone
                                </label>
                                <input
                                    id="store-phone"
                                    type="tel"
                                    maxLength={20}
                                    placeholder="9876543210"
                                    value={createForm.contactPhone ?? ''}
                                    onChange={(e) => setCreateForm((f) => ({ ...f, contactPhone: e.target.value }))}
                                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-[#0F766E] focus:ring-2 focus:ring-[#CCFBF1] outline-none"
                                />
                            </div>
                            <div>
                                <label htmlFor="store-currency" className="block text-xs font-semibold text-slate-700 mb-1">
                                    Currency
                                </label>
                                <input
                                    id="store-currency"
                                    type="text"
                                    maxLength={10}
                                    value={createForm.currencySymbol ?? 'INR'}
                                    onChange={(e) => setCreateForm((f) => ({ ...f, currencySymbol: e.target.value }))}
                                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-[#0F766E] focus:ring-2 focus:ring-[#CCFBF1] outline-none"
                                />
                            </div>
                        </div>
                    </div>

                    <div className="pt-4 border-t border-slate-100">
                        <h3 className="text-xs font-bold uppercase tracking-wider text-slate-500 mb-3">
                            Initial Store Owner (ADMIN)
                        </h3>
                        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4">
                            <div>
                                <label htmlFor="owner-fullname" className="block text-xs font-semibold text-slate-700 mb-1">
                                    Owner Full Name *
                                </label>
                                <input
                                    id="owner-fullname"
                                    type="text"
                                    required
                                    maxLength={100}
                                    placeholder="Rohan Kulkarni"
                                    value={createForm.ownerFullName}
                                    onChange={(e) => setCreateForm((f) => ({ ...f, ownerFullName: e.target.value }))}
                                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-[#0F766E] focus:ring-2 focus:ring-[#CCFBF1] outline-none"
                                />
                            </div>
                            <div>
                                <label htmlFor="owner-username" className="block text-xs font-semibold text-slate-700 mb-1">
                                    Owner Username *
                                </label>
                                <input
                                    id="owner-username"
                                    type="text"
                                    required
                                    minLength={3}
                                    maxLength={50}
                                    autoComplete="off"
                                    placeholder="rohan_blr"
                                    value={createForm.ownerUsername}
                                    onChange={(e) => setCreateForm((f) => ({ ...f, ownerUsername: e.target.value }))}
                                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-[#0F766E] focus:ring-2 focus:ring-[#CCFBF1] outline-none"
                                />
                            </div>
                            <div>
                                <label htmlFor="owner-email" className="block text-xs font-semibold text-slate-700 mb-1">
                                    Owner Email *
                                </label>
                                <input
                                    id="owner-email"
                                    type="email"
                                    required
                                    maxLength={100}
                                    placeholder="rohan@company.com"
                                    value={createForm.ownerEmail}
                                    onChange={(e) => setCreateForm((f) => ({ ...f, ownerEmail: e.target.value }))}
                                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-[#0F766E] focus:ring-2 focus:ring-[#CCFBF1] outline-none"
                                />
                            </div>
                            <div>
                                <label htmlFor="owner-phone" className="block text-xs font-semibold text-slate-700 mb-1">
                                    Owner Phone
                                </label>
                                <input
                                    id="owner-phone"
                                    type="tel"
                                    maxLength={15}
                                    placeholder="9876543211"
                                    value={createForm.ownerPhoneNumber ?? ''}
                                    onChange={(e) => setCreateForm((f) => ({ ...f, ownerPhoneNumber: e.target.value }))}
                                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-[#0F766E] focus:ring-2 focus:ring-[#CCFBF1] outline-none"
                                />
                            </div>
                            <div>
                                <label htmlFor="owner-password" className="block text-xs font-semibold text-slate-700 mb-1">
                                    Temporary Password *
                                </label>
                                <input
                                    id="owner-password"
                                    type="password"
                                    required
                                    minLength={8}
                                    maxLength={100}
                                    autoComplete="new-password"
                                    placeholder="Minimum 8 characters"
                                    value={createForm.ownerPassword}
                                    onChange={(e) => setCreateForm((f) => ({ ...f, ownerPassword: e.target.value }))}
                                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-[#0F766E] focus:ring-2 focus:ring-[#CCFBF1] outline-none"
                                />
                            </div>
                            <div className="flex items-end">
                                <button
                                    type="submit"
                                    disabled={creating}
                                    className="w-full sm:w-auto inline-flex items-center justify-center gap-2 rounded-xl bg-[#0F766E] px-5 py-2.5 text-sm font-semibold text-white hover:bg-[#0D9488] transition-all disabled:opacity-60 shadow-sm"
                                >
                                    {creating ? (
                                        <Loader2 size={16} className="animate-spin" aria-hidden="true" />
                                    ) : (
                                        <Building2 size={16} aria-hidden="true" />
                                    )}
                                    <span>{creating ? 'Onboarding...' : 'Create Store & Owner'}</span>
                                </button>
                            </div>
                        </div>
                    </div>
                </form>
            </section>

            {/* Stores Table */}
            <section className="bg-white border border-slate-200 rounded-2xl shadow-sm overflow-hidden">
                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 px-6 py-4 border-b border-slate-200">
                    <div className="flex items-center gap-2">
                        <Building2 size={18} className="text-[#0F766E]" aria-hidden="true" />
                        <h2 className="text-base font-bold text-slate-900">Tenant Stores</h2>
                        <span className="text-xs font-semibold text-slate-500 tabular-nums ml-1">
                            ({filteredStores.length} of {stores.length})
                        </span>
                    </div>
                    <div className="relative w-full sm:w-72">
                        <Search size={15} className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-400" aria-hidden="true" />
                        <input
                            type="text"
                            value={searchQuery}
                            onChange={(e) => setSearchQuery(e.target.value)}
                            aria-label="Search tenant stores"
                            placeholder="Search by name, code, or email..."
                            className="w-full pl-9 pr-8 py-1.5 rounded-xl border border-slate-200 text-xs focus:outline-none focus:ring-2 focus:ring-[#0F766E]/25 focus:border-[#0F766E]"
                        />
                        {searchQuery && (
                            <button
                                type="button"
                                onClick={() => setSearchQuery('')}
                                aria-label="Clear store search"
                                className="absolute right-2.5 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600"
                            >
                                <X size={14} aria-hidden="true" />
                            </button>
                        )}
                    </div>
                </div>

                {loadError && !loading && (
                    <div role="alert" className="p-6 text-center space-y-3">
                        <p className="text-sm font-semibold text-[#B91C1C]">{loadError}</p>
                        <button
                            type="button"
                            onClick={() => void loadStores()}
                            className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-slate-900 text-white text-xs font-semibold"
                        >
                            Retry
                        </button>
                    </div>
                )}

                {loading ? (
                    <TableSkeleton asTableRows={false} rows={4} label="Loading tenant stores..." />
                ) : !loadError && filteredStores.length === 0 ? (
                    <EmptyState
                        icon={Building2}
                        title={searchQuery ? 'No matching stores' : 'No stores found'}
                        description={searchQuery
                            ? 'No tenant stores matched your search query.'
                            : 'Use the onboarding form above to provision your first tenant store.'}
                    />
                ) : !loadError ? (
                    <div className="overflow-x-auto">
                        <table className="w-full min-w-[820px] text-left text-sm">
                            <thead className="bg-[#F8FAFC] text-xs font-semibold uppercase tracking-wider text-slate-500 border-b border-slate-200">
                                <tr>
                                    <th className="px-6 py-3.5">Store</th>
                                    <th className="px-6 py-3.5">Contact</th>
                                    <th className="px-6 py-3.5 text-right">Users</th>
                                    <th className="px-6 py-3.5 text-right">Products</th>
                                    <th className="px-6 py-3.5 text-right">Orders</th>
                                    <th className="px-6 py-3.5">Status</th>
                                    <th className="px-6 py-3.5 text-right">Actions</th>
                                </tr>
                            </thead>
                            <tbody className="divide-y divide-slate-100">
                                {filteredStores.map((store) => {
                                    const active = Boolean(store.isActive);
                                    const isToggling = togglingId === store.id;
                                    return (
                                        <tr key={store.id} className="hover:bg-slate-50/70 transition-colors">
                                            <td className="px-6 py-4">
                                                <div className="font-bold text-slate-900">{store.name}</div>
                                                <div className="flex items-center gap-2 mt-0.5 text-xs text-slate-500">
                                                    <span className="font-mono font-semibold text-slate-700">{store.code}</span>
                                                    {store.gstNumber && <span>GST: {store.gstNumber}</span>}
                                                </div>
                                            </td>
                                            <td className="px-6 py-4 text-xs text-slate-600">
                                                <div>{store.contactEmail || '—'}</div>
                                                <div className="text-slate-500 mt-0.5">{store.contactPhone || '—'}</div>
                                            </td>
                                            <td className="px-6 py-4 text-right font-semibold text-slate-800 tabular-nums">
                                                {store.userCount ?? 0}
                                            </td>
                                            <td className="px-6 py-4 text-right font-semibold text-slate-800 tabular-nums">
                                                {store.productCount ?? 0}
                                            </td>
                                            <td className="px-6 py-4 text-right font-semibold text-slate-800 tabular-nums">
                                                {store.orderCount ?? 0}
                                            </td>
                                            <td className="px-6 py-4">
                                                <StatusPill
                                                    label={active ? 'ACTIVE' : 'SUSPENDED'}
                                                    type={active ? 'success' : 'danger'}
                                                />
                                            </td>
                                            <td className="px-6 py-4">
                                                <div className="flex items-center justify-end gap-2">
                                                    <button
                                                        type="button"
                                                        onClick={() => openEditModal(store)}
                                                        aria-label={`Edit store ${store.name}`}
                                                        className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg border border-slate-200 text-xs font-semibold text-slate-700 hover:bg-slate-100"
                                                    >
                                                        <Pencil size={13} aria-hidden="true" />
                                                        <span>Edit</span>
                                                    </button>
                                                    <button
                                                        type="button"
                                                        onClick={() => openAddOwnerModal(store)}
                                                        aria-label={`Add owner to ${store.name}`}
                                                        className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg border border-slate-200 text-xs font-semibold text-[#0F766E] hover:bg-[#F0FDFA]"
                                                    >
                                                        <UserPlus size={13} aria-hidden="true" />
                                                        <span>Owner</span>
                                                    </button>
                                                    <button
                                                        type="button"
                                                        disabled={isToggling}
                                                        onClick={() => void handleToggleStatus(store)}
                                                        aria-label={`${active ? 'Suspend' : 'Activate'} ${store.name}`}
                                                        className={`inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-semibold border transition-all disabled:opacity-60 ${
                                                            active
                                                                ? 'border-[#FECACA] bg-[#FEF2F2] text-[#B91C1C] hover:bg-red-100'
                                                                : 'border-[#A7F3D0] bg-[#ECFDF5] text-[#047857] hover:bg-emerald-100'
                                                        }`}
                                                    >
                                                        {isToggling ? (
                                                            <Loader2 size={13} className="animate-spin" aria-hidden="true" />
                                                        ) : (
                                                            <Power size={13} aria-hidden="true" />
                                                        )}
                                                        <span>{active ? 'Suspend' : 'Activate'}</span>
                                                    </button>
                                                </div>
                                            </td>
                                        </tr>
                                    );
                                })}
                            </tbody>
                        </table>
                    </div>
                ) : null}
            </section>

            {/* Edit Store Modal */}
            {editingStore && (
                <div
                    role="dialog"
                    aria-modal="true"
                    aria-labelledby="edit-store-title"
                    className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/40 backdrop-blur-sm p-4"
                >
                    <div className="bg-white border border-slate-200 rounded-2xl shadow-xl w-full max-w-md p-6">
                        <div className="flex items-center justify-between mb-4">
                            <h3 id="edit-store-title" className="text-base font-bold text-slate-900">
                                Edit Store ({editingStore.code})
                            </h3>
                            <button
                                type="button"
                                onClick={() => setEditingStore(null)}
                                aria-label="Close edit store dialog"
                                className="inline-flex min-h-[40px] min-w-[40px] items-center justify-center p-1.5 rounded-lg text-slate-500 hover:bg-slate-100 sm:min-h-[36px] sm:min-w-[36px]"
                            >
                                <X size={18} aria-hidden="true" />
                            </button>
                        </div>
                        <form onSubmit={handleSaveEdit} className="space-y-4">
                            <div>
                                <label htmlFor="edit-store-name" className="block text-xs font-semibold text-slate-700 mb-1">
                                    Store Name *
                                </label>
                                <input
                                    id="edit-store-name"
                                    type="text"
                                    required
                                    maxLength={150}
                                    value={editForm.name}
                                    onChange={(e) => setEditForm((f) => ({ ...f, name: e.target.value }))}
                                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-[#0F766E] outline-none"
                                />
                            </div>
                            <div>
                                <label htmlFor="edit-store-gst" className="block text-xs font-semibold text-slate-700 mb-1">
                                    GST Number
                                </label>
                                <input
                                    id="edit-store-gst"
                                    type="text"
                                    maxLength={20}
                                    value={editForm.gstNumber ?? ''}
                                    onChange={(e) => setEditForm((f) => ({ ...f, gstNumber: e.target.value }))}
                                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-[#0F766E] outline-none"
                                />
                            </div>
                            <div>
                                <label htmlFor="edit-store-email" className="block text-xs font-semibold text-slate-700 mb-1">
                                    Contact Email
                                </label>
                                <input
                                    id="edit-store-email"
                                    type="email"
                                    maxLength={100}
                                    value={editForm.contactEmail ?? ''}
                                    onChange={(e) => setEditForm((f) => ({ ...f, contactEmail: e.target.value }))}
                                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-[#0F766E] outline-none"
                                />
                            </div>
                            <div>
                                <label htmlFor="edit-store-phone" className="block text-xs font-semibold text-slate-700 mb-1">
                                    Contact Phone
                                </label>
                                <input
                                    id="edit-store-phone"
                                    type="tel"
                                    maxLength={20}
                                    value={editForm.contactPhone ?? ''}
                                    onChange={(e) => setEditForm((f) => ({ ...f, contactPhone: e.target.value }))}
                                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-[#0F766E] outline-none"
                                />
                            </div>
                            <div className="flex justify-end gap-2 pt-2">
                                <button
                                    type="button"
                                    onClick={() => setEditingStore(null)}
                                    className="px-4 py-2 rounded-xl border border-slate-200 text-xs font-semibold text-slate-700 hover:bg-slate-50"
                                >
                                    Cancel
                                </button>
                                <button
                                    type="submit"
                                    disabled={savingEdit}
                                    className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-[#0F766E] text-white text-xs font-semibold hover:bg-[#0D9488] disabled:opacity-60"
                                >
                                    {savingEdit && <Loader2 size={14} className="animate-spin" aria-hidden="true" />}
                                    <span>Save Changes</span>
                                </button>
                            </div>
                        </form>
                    </div>
                </div>
            )}

            {/* Add Store Owner Modal */}
            {ownerTargetStore && (
                <div
                    role="dialog"
                    aria-modal="true"
                    aria-labelledby="add-owner-title"
                    className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/40 backdrop-blur-sm p-4"
                >
                    <div className="bg-white border border-slate-200 rounded-2xl shadow-xl w-full max-w-md p-6">
                        <div className="flex items-center justify-between mb-4">
                            <div className="flex items-center gap-2">
                                <Users size={18} className="text-[#0F766E]" aria-hidden="true" />
                                <h3 id="add-owner-title" className="text-base font-bold text-slate-900">
                                    Add Owner — {ownerTargetStore.name}
                                </h3>
                            </div>
                            <button
                                type="button"
                                onClick={() => setOwnerTargetStore(null)}
                                aria-label="Close add owner dialog"
                                className="inline-flex min-h-[40px] min-w-[40px] items-center justify-center p-1.5 rounded-lg text-slate-500 hover:bg-slate-100 sm:min-h-[36px] sm:min-w-[36px]"
                            >
                                <X size={18} aria-hidden="true" />
                            </button>
                        </div>
                        <form onSubmit={handleAddOwner} className="space-y-4">
                            <div>
                                <label htmlFor="add-owner-fullname" className="block text-xs font-semibold text-slate-700 mb-1">
                                    Full Name *
                                </label>
                                <input
                                    id="add-owner-fullname"
                                    type="text"
                                    required
                                    maxLength={100}
                                    value={ownerForm.fullName}
                                    onChange={(e) => setOwnerForm((f) => ({ ...f, fullName: e.target.value }))}
                                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-[#0F766E] outline-none"
                                />
                            </div>
                            <div>
                                <label htmlFor="add-owner-username" className="block text-xs font-semibold text-slate-700 mb-1">
                                    Username *
                                </label>
                                <input
                                    id="add-owner-username"
                                    type="text"
                                    required
                                    minLength={3}
                                    maxLength={50}
                                    autoComplete="off"
                                    value={ownerForm.username}
                                    onChange={(e) => setOwnerForm((f) => ({ ...f, username: e.target.value }))}
                                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-[#0F766E] outline-none"
                                />
                            </div>
                            <div>
                                <label htmlFor="add-owner-email" className="block text-xs font-semibold text-slate-700 mb-1">
                                    Email *
                                </label>
                                <input
                                    id="add-owner-email"
                                    type="email"
                                    required
                                    maxLength={100}
                                    value={ownerForm.email}
                                    onChange={(e) => setOwnerForm((f) => ({ ...f, email: e.target.value }))}
                                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-[#0F766E] outline-none"
                                />
                            </div>
                            <div>
                                <label htmlFor="add-owner-phone" className="block text-xs font-semibold text-slate-700 mb-1">
                                    Phone Number
                                </label>
                                <input
                                    id="add-owner-phone"
                                    type="tel"
                                    maxLength={15}
                                    value={ownerForm.phoneNumber ?? ''}
                                    onChange={(e) => setOwnerForm((f) => ({ ...f, phoneNumber: e.target.value }))}
                                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-[#0F766E] outline-none"
                                />
                            </div>
                            <div>
                                <label htmlFor="add-owner-password" className="block text-xs font-semibold text-slate-700 mb-1">
                                    Temporary Password *
                                </label>
                                <input
                                    id="add-owner-password"
                                    type="password"
                                    required
                                    minLength={8}
                                    maxLength={100}
                                    autoComplete="new-password"
                                    value={ownerForm.password}
                                    onChange={(e) => setOwnerForm((f) => ({ ...f, password: e.target.value }))}
                                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-[#0F766E] outline-none"
                                />
                            </div>
                            <div className="flex justify-end gap-2 pt-2">
                                <button
                                    type="button"
                                    onClick={() => setOwnerTargetStore(null)}
                                    className="px-4 py-2 rounded-xl border border-slate-200 text-xs font-semibold text-slate-700 hover:bg-slate-50"
                                >
                                    Cancel
                                </button>
                                <button
                                    type="submit"
                                    disabled={savingOwner}
                                    className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-[#0F766E] text-white text-xs font-semibold hover:bg-[#0D9488] disabled:opacity-60"
                                >
                                    {savingOwner && <Loader2 size={14} className="animate-spin" aria-hidden="true" />}
                                    <span>Add Store Owner</span>
                                </button>
                            </div>
                        </form>
                    </div>
                </div>
            )}
        </div>
    );
};

export default PlatformStoresPage;
