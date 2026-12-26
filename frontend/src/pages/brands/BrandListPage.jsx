import { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { Plus, Search, Edit, Trash2, ArrowLeft, Tag, History, X, Download } from 'lucide-react';
import { brandService } from '../../services/productService';
import toast from 'react-hot-toast';
import BrandFormModal from './BrandFormModal';
import BrandCatalogHistoryModal from './BrandCatalogHistoryModal';
import { useAuthStore } from '../../store/authStore';
import { StatusPill } from '../../components/ui/StatusPill';
import { TableSkeleton } from '../../components/ui/TableSkeleton';
import { EmptyState } from '../../components/ui/EmptyState';

const getSafeImageUrl = (url) => {
    if (!url) return null;
    const trimmed = String(url).trim();
    return /^(https?:\/\/|data:image\/)/i.test(trimmed) ? trimmed : null;
};

const formatDisplayFileName = (fileName) => {
    if (!fileName) return '';
    try {
        return decodeURIComponent(fileName);
    } catch {
        return fileName;
    }
};

const BrandListPage = () => {
    const navigate = useNavigate();
    const user = useAuthStore((state) => state.user);
    const canManageBrands = ['ADMIN', 'MANAGER'].includes(user?.role);
    const [brands, setBrands] = useState([]);
    const [loading, setLoading] = useState(true);
    const [searchQuery, setSearchQuery] = useState('');
    const [isModalOpen, setIsModalOpen] = useState(false);
    const [selectedBrand, setSelectedBrand] = useState(null);
    const [historyBrand, setHistoryBrand] = useState(null);

    useEffect(() => {
        fetchBrands();
    }, []);

    const fetchBrands = async () => {
        try {
            setLoading(true);
            const response = await brandService.getAll();
            setBrands(response.data);
        } catch (error) {
            toast.error('Failed to fetch brands');
        } finally {
            setLoading(false);
        }
    };

    const handleCreate = () => {
        setSelectedBrand(null);
        setIsModalOpen(true);
    };

    const handleEdit = (brand) => {
        setSelectedBrand(brand);
        setIsModalOpen(true);
    };

    const handleDelete = async (id) => {
        if (window.confirm('Are you sure you want to delete this brand?')) {
            try {
                await brandService.delete(id);
                toast.success('Brand deleted successfully');
                fetchBrands();
            } catch (error) {
                toast.error('Failed to delete brand');
            }
        }
    };

    const handleDownloadCatalog = async (brand) => {
        if (!brand?.id || !brand?.catalogFileName) return;
        const displayName = formatDisplayFileName(brand.catalogFileName);
        try {
            const response = await brandService.downloadCatalog(brand.id);
            const url = window.URL.createObjectURL(new Blob([response.data], { type: 'application/pdf' }));
            const link = document.createElement('a');
            link.href = url;
            link.setAttribute('download', displayName || `brand-${brand.id}-catalog.pdf`);
            document.body.appendChild(link);
            link.click();
            link.remove();
            window.URL.revokeObjectURL(url);
            toast.success('Catalog PDF downloaded');
        } catch (error) {
            toast.error(error.response?.data?.message || 'Failed to download catalog PDF');
        }
    };

    const filteredBrands = brands.filter(brand =>
        brand.name.toLowerCase().includes(searchQuery.toLowerCase()) ||
        (brand.description && brand.description.toLowerCase().includes(searchQuery.toLowerCase()))
    );

    return (
        <div className="space-y-6">
            <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
                <div className="flex items-center gap-4">
                    <button
                        onClick={() => navigate('/products')}
                        className="p-2 hover:bg-gray-100 rounded-full transition-colors"
                    >
                        <ArrowLeft size={24} className="text-gray-600" />
                    </button>
                    <div>
                        <h1 className="text-2xl font-bold text-gray-900">Brands</h1>
                        <p className="text-gray-500">Manage your product brands.</p>
                    </div>
                </div>
                {canManageBrands && (
                    <button
                        type="button"
                        onClick={handleCreate}
                        aria-label="Add Brand"
                        className="btn-primary text-sm"
                    >
                        <Plus size={18} aria-hidden="true" />
                        <span>Add Brand</span>
                    </button>
                )}
            </div>

            <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
                <div className="p-4 border-b border-slate-200">
                    <div className="relative max-w-md">
                        <Search className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-400" size={18} aria-hidden="true" />
                        <input
                            type="text"
                            data-search-input="true"
                            aria-label="Search brands"
                            placeholder="Search brands... (Press /)"
                            className="input-field pl-10 pr-9 py-2 text-sm"
                            value={searchQuery}
                            onChange={(e) => setSearchQuery(e.target.value)}
                        />
                        {searchQuery && searchQuery.length > 0 && (
                            <button
                                type="button"
                                onClick={() => setSearchQuery('')}
                                className="absolute right-3 top-1/2 -translate-y-1/2 text-gray-400 hover:text-gray-600 p-0.5 rounded transition-colors"
                                title="Clear search"
                                aria-label="Clear search"
                            >
                                <X size={16} />
                            </button>
                        )}
                    </div>
                </div>

                <div className="overflow-x-auto">
                    <table className="w-full min-w-[800px] text-left">
                        <thead className="bg-[#F8FAFC] text-slate-600 text-xs font-bold uppercase tracking-wider border-b border-slate-200">
                            <tr>
                                <th className="px-6 py-4">Brand</th>
                                <th className="px-6 py-4">Description</th>
                                <th className="px-6 py-4">Catalog PDF</th>
                                <th className="px-6 py-4">Status</th>
                                <th className="sticky right-0 z-10 bg-[#F8FAFC] px-6 py-4 text-right shadow-[-8px_0_12px_-8px_rgba(15,23,42,0.2)]">Actions</th>
                            </tr>
                        </thead>
                        <tbody className="divide-y divide-slate-100">
                            {loading ? (
                                <TableSkeleton rows={5} columns={5} label="Loading brands..." />
                            ) : filteredBrands.length === 0 ? (
                                <tr>
                                    <td colSpan="5">
                                        <EmptyState
                                            icon={Tag}
                                            title="No brands found"
                                            description={searchQuery ? 'No brands matched your search query.' : 'Create your first sanitaryware brand to organize products and catalogs.'}
                                            actionLabel={canManageBrands ? 'Add Brand' : undefined}
                                            onAction={canManageBrands ? handleCreate : undefined}
                                            secondaryActionLabel={searchQuery ? 'Clear search' : undefined}
                                            onSecondaryAction={searchQuery ? () => setSearchQuery('') : undefined}
                                        />
                                    </td>
                                </tr>
                            ) : (
                                filteredBrands.map((brand) => (
                                    <tr key={brand.id} className="group hover:bg-gray-50 transition-colors">
                                        <td className="px-6 py-4">
                                            <div className="flex items-center">
                                                <div className="w-10 h-10 rounded bg-gray-100 flex items-center justify-center text-gray-400 mr-3 overflow-hidden">
                                                    {getSafeImageUrl(brand.logoUrl) ? (
                                                        <img src={getSafeImageUrl(brand.logoUrl)} alt={brand.name} className="w-full h-full object-cover" />
                                                    ) : (
                                                        <Tag size={20} />
                                                    )}
                                                </div>
                                                <span className="font-medium text-gray-900">{brand.name}</span>
                                            </div>
                                        </td>
                                        <td className="px-6 py-4 text-gray-500 text-sm max-w-xs truncate">
                                            {brand.description || '-'}
                                        </td>
                                        <td className="px-6 py-4 text-sm text-gray-600">
                                            <div className="flex flex-col gap-1 items-start">
                                                {brand.catalogFileName ? (
                                                    <button
                                                        type="button"
                                                        onClick={() => handleDownloadCatalog(brand)}
                                                        className="inline-flex items-center gap-1 text-left text-[#0F766E] hover:text-[#115E59] hover:underline truncate max-w-[200px]"
                                                        title={`Download ${formatDisplayFileName(brand.catalogFileName)}`}
                                                    >
                                                        <Download size={12} className="shrink-0" aria-hidden="true" />
                                                        <span className="truncate">{formatDisplayFileName(brand.catalogFileName)}</span>
                                                    </button>
                                                ) : (
                                                    <span>No catalog attached</span>
                                                )}
                                                <button
                                                    type="button"
                                                    onClick={() => setHistoryBrand(brand)}
                                                    className="inline-flex items-center space-x-1 text-[11px] font-semibold text-[#0F766E] hover:text-[#115E59] hover:underline"
                                                >
                                                    <History size={12} aria-hidden="true" />
                                                    <span>Versions & Rollback</span>
                                                </button>
                                            </div>
                                        </td>
                                        <td className="px-6 py-4">
                                            <StatusPill label={brand.isActive ? 'Active' : 'Inactive'} />
                                        </td>
                                        <td className="sticky right-0 z-[1] bg-white px-6 py-4 text-right shadow-[-8px_0_12px_-8px_rgba(15,23,42,0.15)] group-hover:bg-gray-50">
                                            {canManageBrands && (
                                                <div className="flex items-center justify-end space-x-2">
                                                    <button
                                                        type="button"
                                                        onClick={() => setHistoryBrand(brand)}
                                                        className="inline-flex min-h-[40px] min-w-[40px] items-center justify-center p-1.5 text-slate-500 hover:text-[#0F766E] transition-colors rounded-lg hover:bg-[#F0FDFA] sm:min-h-[36px] sm:min-w-[36px]"
                                                        title="Catalog Version History"
                                                        aria-label={`Catalog version history for ${brand.name}`}
                                                    >
                                                        <History size={18} aria-hidden="true" />
                                                    </button>
                                                    <button
                                                        type="button"
                                                        onClick={() => handleEdit(brand)}
                                                        className="inline-flex min-h-[40px] min-w-[40px] items-center justify-center p-1.5 text-slate-500 hover:text-[#0F766E] transition-colors rounded-lg hover:bg-[#F0FDFA] sm:min-h-[36px] sm:min-w-[36px]"
                                                        title="Edit Brand"
                                                        aria-label={`Edit brand ${brand.name}`}
                                                    >
                                                        <Edit size={18} aria-hidden="true" />
                                                    </button>
                                                    <button
                                                        type="button"
                                                        onClick={() => handleDelete(brand.id)}
                                                        className="inline-flex min-h-[40px] min-w-[40px] items-center justify-center p-1.5 text-slate-500 hover:text-[#DC2626] transition-colors rounded-lg hover:bg-[#FEF2F2] sm:min-h-[36px] sm:min-w-[36px]"
                                                        title="Delete Brand"
                                                        aria-label={`Delete brand ${brand.name}`}
                                                    >
                                                        <Trash2 size={18} aria-hidden="true" />
                                                    </button>
                                                </div>
                                            )}
                                        </td>
                                    </tr>
                                ))
                            )}
                        </tbody>
                    </table>
                </div>
            </div>

            {canManageBrands && (
                <BrandFormModal
                    isOpen={isModalOpen}
                    onClose={() => setIsModalOpen(false)}
                    onSuccess={fetchBrands}
                    initialData={selectedBrand}
                />
            )}

            <BrandCatalogHistoryModal
                isOpen={!!historyBrand}
                onClose={() => setHistoryBrand(null)}
                brand={historyBrand}
            />
        </div>
    );
};

export default BrandListPage;
