import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { Package, TrendingUp } from 'lucide-react';
import { StatusPill, resolveStatusTone } from '../components/ui/StatusPill';
import { KpiCard } from '../components/ui/KpiCard';
import { TableSkeleton } from '../components/ui/TableSkeleton';
import { EmptyState } from '../components/ui/EmptyState';
import useKeyboardShortcuts from '../hooks/useKeyboardShortcuts';
import DashboardLayout from '../components/DashboardLayout';
import { useAuthStore } from '../store/authStore';
import checkDatabaseHealth from '../services/healthService';
import type { components, paths } from '../types/openapi.generated';
import type { BrandDTO, OrderDTO, ProductDTO, QuotationDTO } from '../types/dto';

vi.mock('../services/healthService', () => ({
    default: vi.fn().mockResolvedValue(true),
}));

const ShortcutHarness = ({ onEscape }: { onEscape: () => void }) => {
    useKeyboardShortcuts({ onEscape });
    return (
        <div>
            <input data-search-input="true" aria-label="Primary Search" />
            <textarea aria-label="Notes Box" />
        </div>
    );
};

describe('Phase 4 Swiss Ceramic UI, Navigation, Shortcuts, and TypeScript Contracts', () => {
    beforeEach(() => {
        vi.clearAllMocks();
        vi.mocked(checkDatabaseHealth).mockResolvedValue(true);
    });

    it('resolves Swiss Ceramic status tones and renders StatusPill cleanly', () => {
        expect(resolveStatusTone('PAID')).toBe('success');
        expect(resolveStatusTone('READY_TO_SHIP')).toBe('warning');
        expect(resolveStatusTone('OVERDUE')).toBe('danger');
        expect(resolveStatusTone('DRAFT')).toBe('neutral');
        expect(resolveStatusTone('CUSTOM', 'info')).toBe('info');

        const { container } = render(<StatusPill status="PAID" />);
        const badge = container.querySelector('span');
        expect(badge).toHaveTextContent('PAID');
        expect(badge?.className).toContain('bg-[#ECFDF5]');
        expect(badge?.className).toContain('text-[#047857]');
    });

    it('renders KpiCard with tabular-nums, loading skeleton, and interactive navigation', () => {
        const { rerender } = render(
            <MemoryRouter>
                <KpiCard
                    label="Gross Revenue"
                    value="₹1,25,000"
                    delta="+14%"
                    deltaType="positive"
                    subtitle="vs last month"
                    icon={TrendingUp}
                    to="/payments"
                />
            </MemoryRouter>
        );

        expect(screen.getByText('Gross Revenue')).toBeInTheDocument();
        expect(screen.getByText('₹1,25,000').className).toContain('tabular-nums');
        expect(screen.getByRole('link')).toHaveAttribute('href', '/payments');

        rerender(
            <MemoryRouter>
                <KpiCard label="Gross Revenue" value="₹0" loading />
            </MemoryRouter>
        );
        expect(screen.queryByText('₹0')).not.toBeInTheDocument();
    });

    it('renders TableSkeleton and EmptyState with actionable CTA and secondary reset', () => {
        const onAction = vi.fn();
        const onReset = vi.fn();

        render(
            <div>
                <table>
                    <tbody>
                        <TableSkeleton rows={3} columns={4} label="Loading products..." />
                    </tbody>
                </table>
                <EmptyState
                    icon={Package}
                    title="No products found"
                    description="Adjust filters or create a new SKU."
                    actionLabel="Add Product"
                    onAction={onAction}
                    secondaryActionLabel="Clear filters"
                    onSecondaryAction={onReset}
                />
            </div>
        );

        expect(screen.getByRole('status')).toHaveTextContent('Loading products...');
        fireEvent.click(screen.getByRole('button', { name: 'Add Product' }));
        fireEvent.click(screen.getByRole('button', { name: 'Clear filters' }));
        expect(onAction).toHaveBeenCalledTimes(1);
        expect(onReset).toHaveBeenCalledTimes(1);
    });

    it('supports global "/" search focus shortcut and Escape callback outside editable controls', () => {
        const onEscape = vi.fn();
        render(<ShortcutHarness onEscape={onEscape} />);

        const searchInput = screen.getByLabelText('Primary Search');
        const notesBox = screen.getByLabelText('Notes Box');

        fireEvent.keyDown(document.body, { key: '/' });
        expect(document.activeElement).toBe(searchInput);

        notesBox.focus();
        fireEvent.keyDown(notesBox, { key: '/' });
        expect(document.activeElement).toBe(notesBox);

        fireEvent.keyDown(window, { key: 'Escape' });
        expect(onEscape).toHaveBeenCalledTimes(1);
    });

    it('promotes Brands as top-level sidebar item in Swiss Ceramic DashboardLayout for ADMIN/MANAGER only', () => {
        useAuthStore.setState({
            user: { id: 1, username: 'admin', fullName: 'Store Admin', role: 'ADMIN' },
            isAuthenticated: true,
        });

        const { container, rerender } = render(
            <MemoryRouter initialEntries={['/brands']}>
                <DashboardLayout>
                    <div>Brands View</div>
                </DashboardLayout>
            </MemoryRouter>
        );

        expect(container.firstElementChild?.className).toContain('bg-[#F8FAFC]');
        expect(screen.getByRole('link', { name: /Store Admin ADMIN/i })).toHaveAttribute('href', '/profile');
        const brandsLink = screen.getByRole('link', { name: /^brands$/i });
        expect(brandsLink).toHaveAttribute('href', '/brands');
        expect(brandsLink).toHaveAttribute('aria-current', 'page');

        useAuthStore.setState({
            user: { id: 2, username: 'sales1', fullName: 'Sales User', role: 'SALES' },
            isAuthenticated: true,
        });

        rerender(
            <MemoryRouter initialEntries={['/dashboard']}>
                <DashboardLayout>
                    <div>Dashboard View</div>
                </DashboardLayout>
            </MemoryRouter>
        );

        expect(screen.queryByRole('link', { name: /^brands$/i })).not.toBeInTheDocument();
    });

    it('compiles strict OpenAPI DTO contracts against Spring Boot generated types', () => {
        type BrandSchema = components['schemas']['BrandDTO'];
        type ProductPathGet = paths['/api/products']['get']['response'];

        const brandSample: BrandDTO = { id: 1, name: 'Jaquar', isActive: true };
        const productSample: ProductDTO = {
            id: 10,
            sku: 'JQ-101',
            name: 'Basin Mixer',
            categoryId: 2,
            brandId: 1,
            mrp: 5200,
            sellingPrice: 4500,
            stockQuantity: 12,
            isActive: true,
        };
        const quotationSample: QuotationDTO = {
            id: 20,
            quotationNumber: 'QT-20',
            customerId: 5,
            validUntil: '2026-12-31',
            items: [{ productId: 10, quantity: 1, unitPrice: 4500 }],
            total: 4500,
        };
        const orderSample: OrderDTO = {
            id: 30,
            orderNumber: 'ORD-30',
            status: 'PENDING',
            items: [{ productId: 10, quantity: 1, unitPrice: 4500 }],
            total: 4500,
        };
        const typedBrand: BrandSchema = brandSample;
        const pageCheck: ProductPathGet = { content: [productSample], totalElements: 1 };

        expect(typedBrand.name).toBe('Jaquar');
        expect(quotationSample.quotationNumber).toBe('QT-20');
        expect(orderSample.status).toBe('PENDING');
        expect(pageCheck.content).toHaveLength(1);
    });
});
