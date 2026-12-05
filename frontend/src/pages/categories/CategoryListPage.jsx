import { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { Plus, Search, Edit, Trash2, ArrowLeft, FolderTree, X } from 'lucide-react';
import { categoryService } from '../../services/productService';
import toast from 'react-hot-toast';
import CategoryFormModal from './CategoryFormModal';
import { useAuthStore } from '../../store/authStore';
import { StatusPill } from '../../components/ui/StatusPill';
import { TableSkeleton } from '../../components/ui/TableSkeleton';
import { EmptyState } from '../../components/ui/EmptyState';

const CategoryListPage = () => {
    const navigate = useNavigate();
    const user = useAuthStore((state) => state.user);
    const canManageCategories = ['ADMIN', 'MANAGER'].includes(user?.role);
    const [categories, setCategories] = useState([]);
    const [loading, setLoading] = useState(true);
    const [searchQuery, setSearchQuery] = useState('');
    const [isModalOpen, setIsModalOpen] = useState(false);
    const [selectedCategory, setSelectedCategory] = useState(null);

    useEffect(() => {
        fetchCategories();
    }, []);

    const fetchCategories = async () => {
        try {
            setLoading(true);
            const response = await categoryService.getAll();
            setCategories(response.data);
        } catch (error) {
            toast.error('Failed to fetch categories');
        } finally {
            setLoading(false);
        }
    };

    const handleCreate = () => {
        setSelectedCategory(null);
        setIsModalOpen(true);
    };

    const handleEdit = (category) => {
        setSelectedCategory(category);
        setIsModalOpen(true);
    };

    const handleDelete = async (id) => {
        if (window.confirm('Are you sure you want to deactivate this category?')) {
            try {
                await categoryService.delete(id);
                toast.success('Category deactivated successfully');
                fetchCategories();
            } catch (error) {
                toast.error('Failed to deactivate category');
            }
        }
    };

    const filteredCategories = categories.filter(category =>
        category.name.toLowerCase().includes(searchQuery.toLowerCase()) ||
        (category.description && category.description.toLowerCase().includes(searchQuery.toLowerCase())) ||
        (category.parentName && category.parentName.toLowerCase().includes(searchQuery.toLowerCase()))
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
                        <h1 className="text-2xl font-bold text-gray-900">Categories</h1>
                        <p className="text-gray-500">Manage your product category tree.</p>
                    </div>
                </div>
                {canManageCategories && (
                    <button
                        type="button"
                        onClick={handleCreate}
                        aria-label="Add Category"
                        className="btn-primary text-sm"
                    >
                        <Plus size={18} aria-hidden="true" />
                        <span>Add Category</span>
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
                            aria-label="Search categories"
                            placeholder="Search categories... (Press /)"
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
                    <table className="w-full text-left">
                        <thead className="bg-[#F8FAFC] text-slate-600 text-xs font-bold uppercase tracking-wider border-b border-slate-200">
                            <tr>
                                <th className="px-6 py-4 text-left">Category Name</th>
                                <th className="px-6 py-4 text-left">Parent Category</th>
                                <th className="px-6 py-4 text-left">Description</th>
                                <th className="px-6 py-4">Status</th>
                                <th className="px-6 py-4 text-right">Actions</th>
                            </tr>
                        </thead>
                        <tbody className="divide-y divide-slate-100 text-sm">
                            {loading ? (
                                <TableSkeleton rows={5} columns={5} label="Loading categories..." />
                            ) : filteredCategories.length === 0 ? (
                                <tr>
                                    <td colSpan="5">
                                        <EmptyState
                                            icon={FolderTree}
                                            title="No categories found"
                                            description={searchQuery ? 'No categories matched your search.' : 'Create product categories to structure your sanitaryware catalog.'}
                                            actionLabel={canManageCategories ? 'Add Category' : undefined}
                                            onAction={canManageCategories ? handleCreate : undefined}
                                            secondaryActionLabel={searchQuery ? 'Clear search' : undefined}
                                            onSecondaryAction={searchQuery ? () => setSearchQuery('') : undefined}
                                        />
                                    </td>
                                </tr>
                            ) : (
                                filteredCategories.map((c) => (
                                    <tr key={c.id} className="hover:bg-[#F8FAFC] transition-colors">
                                        <td className="px-6 py-4 font-semibold text-slate-900 text-left">
                                            <div className="flex items-center space-x-2">
                                                <FolderTree size={16} className="text-[#0F766E]" aria-hidden="true" />
                                                <span>{c.name}</span>
                                            </div>
                                        </td>
                                        <td className="px-6 py-4 text-slate-600 text-left">
                                            {c.parentName ? (
                                                <StatusPill label={c.parentName} type="info" />
                                            ) : (
                                                <span className="text-slate-400 italic">None (Root)</span>
                                            )}
                                        </td>
                                        <td className="px-6 py-4 text-slate-600 text-left max-w-xs truncate" title={c.description}>
                                            {c.description || '-'}
                                        </td>
                                        <td className="px-6 py-4 text-center">
                                            <StatusPill label={c.isActive ? 'Active' : 'Inactive'} />
                                        </td>
                                        <td className="px-6 py-4 text-right">
                                            {canManageCategories && (
                                                <div className="flex items-center justify-end space-x-2">
                                                    <button
                                                        type="button"
                                                        onClick={() => handleEdit(c)}
                                                        className="inline-flex min-h-[40px] min-w-[40px] items-center justify-center p-1.5 text-slate-500 hover:text-[#0F766E] rounded-lg hover:bg-[#F0FDFA] transition-colors sm:min-h-[36px] sm:min-w-[36px]"
                                                        title="Edit Category"
                                                        aria-label={`Edit category ${c.name}`}
                                                    >
                                                        <Edit size={18} aria-hidden="true" />
                                                    </button>
                                                    <button
                                                        type="button"
                                                        onClick={() => handleDelete(c.id)}
                                                        className="inline-flex min-h-[40px] min-w-[40px] items-center justify-center p-1.5 text-slate-500 hover:text-[#DC2626] rounded-lg hover:bg-[#FEF2F2] transition-colors sm:min-h-[36px] sm:min-w-[36px]"
                                                        title="Deactivate Category"
                                                        aria-label={`Deactivate category ${c.name}`}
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

            {canManageCategories && (
                <CategoryFormModal
                    isOpen={isModalOpen}
                    onClose={() => setIsModalOpen(false)}
                    onSuccess={fetchCategories}
                    initialData={selectedCategory}
                    categories={categories}
                />
            )}
        </div>
    );
};

export default CategoryListPage;
