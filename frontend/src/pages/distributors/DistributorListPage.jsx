import { useState, useEffect } from 'react';
import { Link } from 'react-router-dom';
import { Plus, Search, Filter, Edit, Trash2, Mail, Phone, MapPin, X, Truck } from 'lucide-react';
import distributorService from '../../services/distributorService';
import toast from 'react-hot-toast';
import { StatusPill } from '../../components/ui/StatusPill';
import { TableSkeleton } from '../../components/ui/TableSkeleton';
import { EmptyState } from '../../components/ui/EmptyState';

const DistributorListPage = () => {
    const [distributors, setDistributors] = useState([]);
    const [loading, setLoading] = useState(true);
    const [searchQuery, setSearchQuery] = useState('');

    useEffect(() => {
        fetchDistributors();
    }, []);

    const fetchDistributors = async (query = '') => {
        try {
            setLoading(true);
            const response = await distributorService.getAllDistributors(0, 100, query);
            setDistributors(response.content);
        } catch (error) {
            toast.error('Failed to fetch distributors');
            console.error(error);
        } finally {
            setLoading(false);
        }
    };

    const handleSearch = (e) => {
        e.preventDefault();
        fetchDistributors(searchQuery);
    };

    const handleToggleStatus = async (id) => {
        if (window.confirm('Are you sure you want to toggle the status of this distributor?')) {
            try {
                await distributorService.toggleActiveStatus(id);
                toast.success('Status updated successfully');
                fetchDistributors(searchQuery);
            } catch (error) {
                toast.error('Failed to update status');
            }
        }
    };

    const handleDelete = async (id) => {
        if (window.confirm('Are you sure you want to delete this distributor?')) {
            try {
                await distributorService.deleteDistributor(id);
                toast.success('Distributor deleted successfully');
                fetchDistributors(searchQuery);
            } catch (error) {
                toast.error('Failed to delete distributor');
            }
        }
    };

    const maskAccountNumber = (acc) => {
        if (!acc) return null;
        const str = String(acc).trim();
        if (str.length <= 4) return str;
        return 'XXXX-XXXX-' + str.slice(-4);
    };

    return (
        <div className="space-y-6">
            <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
                <div>
                    <h1 className="text-2xl font-bold text-gray-900">Distributors</h1>
                    <p className="text-gray-500">Manage your suppliers and distributors.</p>
                </div>
                <Link
                    to="/distributors/new"
                    aria-label="Add Distributor"
                    className="btn-primary text-sm"
                >
                    <Plus size={18} aria-hidden="true" />
                    <span>Add Distributor</span>
                </Link>
            </div>

            <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
                <div className="p-4 border-b border-slate-200 flex flex-col md:flex-row gap-4">
                    <form onSubmit={handleSearch} className="relative flex-1">
                        <Search className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-400" size={18} aria-hidden="true" />
                        <input
                            type="text"
                            data-search-input="true"
                            aria-label="Search distributors"
                            placeholder="Search distributors by name, phone... (Press /)"
                            className="input-field pl-10 pr-9 py-2 text-sm"
                            value={searchQuery}
                            onChange={(e) => setSearchQuery(e.target.value)}
                        />
                        {searchQuery && searchQuery.length > 0 && (
                            <button
                                type="button"
                                onClick={() => {
                                    setSearchQuery('');
                                    fetchDistributors();
                                }}
                                className="absolute right-3 top-1/2 -translate-y-1/2 text-gray-400 hover:text-gray-600 p-0.5 rounded transition-colors"
                                title="Clear search"
                                aria-label="Clear search"
                            >
                                <X size={16} />
                            </button>
                        )}
                    </form>
                    <button className="flex items-center justify-center space-x-2 px-4 py-2 border border-gray-200 rounded-lg hover:bg-gray-50 transition-colors">
                        <Filter size={20} />
                        <span>Filters</span>
                    </button>
                </div>

                <div className="overflow-x-auto">
                    <table className="w-full text-left">
                        <thead className="bg-[#F8FAFC] text-slate-600 text-xs font-bold uppercase tracking-wider border-b border-slate-200">
                            <tr>
                                <th className="px-6 py-4">Distributor</th>
                                <th className="px-6 py-4">Contact Info</th>
                                <th className="px-6 py-4">Location</th>
                                <th className="px-6 py-4">Balance</th>
                                <th className="px-6 py-4">Status</th>
                                <th className="px-6 py-4 text-right">Actions</th>
                            </tr>
                        </thead>
                        <tbody className="divide-y divide-slate-100">
                            {loading ? (
                                <TableSkeleton rows={5} columns={6} label="Loading distributors..." />
                            ) : distributors.length === 0 ? (
                                <tr>
                                    <td colSpan="6">
                                        <EmptyState
                                            icon={Truck}
                                            title="No distributors found"
                                            description={searchQuery ? 'No suppliers matched your search.' : 'Add your first sanitaryware supplier or distributor.'}
                                            actionLabel="Add Distributor"
                                            actionTo="/distributors/new"
                                            secondaryActionLabel={searchQuery ? 'Clear search' : undefined}
                                            onSecondaryAction={searchQuery ? () => {
                                                setSearchQuery('');
                                                fetchDistributors();
                                            } : undefined}
                                        />
                                    </td>
                                </tr>
                            ) : (
                                distributors.map((distributor) => (
                                    <tr key={distributor.id} className="hover:bg-gray-50 transition-colors">
                                        <td className="px-6 py-4">
                                            <div className="font-medium text-gray-900">{distributor.name}</div>
                                            <div className="text-xs text-gray-500">Contact: {distributor.contactPerson || '-'}</div>
                                            {distributor.gstNumber && <div className="text-xs text-gray-400 mt-0.5">GST: {distributor.gstNumber}</div>}
                                            {distributor.bankAccountNumber && <div className="text-xs text-slate-400 font-mono mt-0.5">A/C: {maskAccountNumber(distributor.bankAccountNumber)}</div>}
                                        </td>
                                        <td className="px-6 py-4">
                                            {distributor.email && (
                                                <div className="flex items-center text-sm text-gray-600 mb-1">
                                                    <Mail size={14} className="mr-2 text-gray-400" />
                                                    {distributor.email}
                                                </div>
                                            )}
                                            <div className="flex items-center text-sm text-gray-600 mb-1">
                                                <Phone size={14} className="mr-2 text-gray-400" />
                                                {distributor.phoneNumber}
                                            </div>
                                        </td>
                                        <td className="px-6 py-4 text-sm text-gray-600">
                                            <div className="flex items-start">
                                                <MapPin size={14} className="mr-2 mt-0.5 text-gray-400 flex-shrink-0" />
                                                <span>
                                                    {distributor.city ? `${distributor.city}, ` : ''}
                                                    {distributor.state || 'N/A'}
                                                </span>
                                            </div>
                                        </td>
                                        <td className="px-6 py-4">
                                            <div className={`font-medium ${distributor.outstandingBalance > 0 ? 'text-red-600' : 'text-green-600'}`}>
                                                ₹{distributor.outstandingBalance?.toLocaleString('en-IN', { minimumFractionDigits: 2 }) || '0.00'}
                                            </div>
                                        </td>
                                        <td className="px-6 py-4">
                                            <button
                                                type="button"
                                                onClick={() => handleToggleStatus(distributor.id)}
                                                aria-label={`Toggle status for ${distributor.name}`}
                                                className="focus:outline-none focus-visible:ring-2 focus-visible:ring-[#0F766E] rounded-full"
                                            >
                                                <StatusPill label={distributor.isActive ? 'Active' : 'Inactive'} />
                                            </button>
                                        </td>
                                        <td className="px-6 py-4 text-right">
                                            <div className="flex items-center justify-end space-x-2">
                                                <Link
                                                    to={`/distributors/edit/${distributor.id}`}
                                                    className="p-1.5 text-slate-500 hover:text-[#0F766E] hover:bg-[#F0FDFA] transition-colors rounded-lg"
                                                    title="Edit"
                                                    aria-label={`Edit distributor ${distributor.name}`}
                                                >
                                                    <Edit size={18} aria-hidden="true" />
                                                </Link>
                                                <button
                                                    type="button"
                                                    onClick={() => handleDelete(distributor.id)}
                                                    className="p-1.5 text-slate-500 hover:text-[#DC2626] hover:bg-[#FEF2F2] transition-colors rounded-lg"
                                                    title="Delete"
                                                    aria-label={`Delete distributor ${distributor.name}`}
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

export default DistributorListPage;
