import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import { useAuthStore } from '../store/authStore';
import ProtectedRoute from '../components/ProtectedRoute';
import DashboardLayout from '../components/DashboardLayout';
import QuotationListPage from '../pages/quotations/QuotationListPage';
import QuotationFormPage from '../pages/quotations/QuotationFormPage';
import OrderFormPage from '../pages/orders/OrderFormPage';
import ProductListPage from '../pages/products/ProductListPage';
import quotationService from '../services/quotationService';
import customerService from '../services/customerService';
import { productService, brandService, categoryService } from '../services/productService';
import orderService from '../services/orderService';

vi.mock('react-hot-toast', () => ({
    default: {
        success: vi.fn(),
        error: vi.fn(),
        loading: vi.fn()
    }
}));

vi.mock('../services/quotationService', () => ({
    default: {
        getAll: vi.fn(),
        getById: vi.fn()
    }
}));

vi.mock('../services/customerService', () => ({
    default: {
        getActive: vi.fn()
    }
}));

vi.mock('../services/productService', () => ({
    productService: { getAll: vi.fn() },
    brandService: { getActive: vi.fn(), getAll: vi.fn() },
    categoryService: { getActive: vi.fn(), getAll: vi.fn() }
}));

vi.mock('../services/orderService', () => ({
    default: {
        getById: vi.fn()
    }
}));

const routerFuture = { v7_startTransition: true, v7_relativeSplatPath: true };

describe('Role-Based UI Gating (Sprint 2)', () => {
    beforeEach(() => {
        vi.clearAllMocks();
        global.fetch = vi.fn().mockResolvedValue({
            json: async () => ({ status: 'UP', database: 'UP' })
        });
    });

    it('denies MANAGER from /users route and hides User Management in DashboardLayout', () => {
        useAuthStore.setState({
            user: { id: 2, username: 'qamanager', fullName: 'QA Manager', role: 'MANAGER' },
            isAuthenticated: true
        });

        render(
            <MemoryRouter future={routerFuture} initialEntries={['/users']}>
                <Routes>
                    <Route
                        path="/users"
                        element={
                            <ProtectedRoute allowedRoles={['ADMIN']}>
                                <div>User Management Content</div>
                            </ProtectedRoute>
                        }
                    />
                </Routes>
            </MemoryRouter>
        );

        expect(screen.getByText('Access denied')).toBeInTheDocument();
        expect(screen.queryByText('User Management Content')).not.toBeInTheDocument();
        expect(screen.queryByRole('link', { name: /user management/i })).not.toBeInTheDocument();
    });

    it('renders proper DashboardLayout titles and User Management link for ADMIN', () => {
        useAuthStore.setState({
            user: { id: 1, username: 'qaadmin', fullName: 'QA Admin', role: 'ADMIN' },
            isAuthenticated: true
        });

        render(
            <MemoryRouter future={routerFuture} initialEntries={['/payments']}>
                <DashboardLayout>
                    <div>Payments Body</div>
                </DashboardLayout>
            </MemoryRouter>
        );

        expect(screen.getByRole('heading', { name: 'Payments & Receipts' })).toBeInTheDocument();
        expect(screen.getByRole('link', { name: /user management/i })).toBeInTheDocument();
    });

    it('hides Back-to-Back PO button from SALES on QuotationListPage and QuotationFormPage', async () => {
        useAuthStore.setState({
            user: { id: 3, username: 'qasales', fullName: 'QA Sales', role: 'SALES' },
            isAuthenticated: true
        });

        quotationService.getAll.mockResolvedValueOnce({
            data: {
                content: [
                    {
                        id: 11,
                        quotationNumber: 'QT-11',
                        customerName: 'Ramesh',
                        quotationDate: '2026-12-01',
                        validUntil: '2026-12-08',
                        total: 1000,
                        subtotal: 847.46,
                        status: 'SENT'
                    }
                ]
            }
        });

        render(
            <MemoryRouter future={routerFuture}>
                <QuotationListPage />
            </MemoryRouter>
        );

        expect(await screen.findByText('QT-11')).toBeInTheDocument();
        expect(screen.queryByTitle('Generate Back-to-Back Purchase Orders')).not.toBeInTheDocument();

        customerService.getActive.mockResolvedValueOnce({ data: [] });
        productService.getAll.mockResolvedValueOnce({ data: { content: [] } });
        quotationService.getById.mockResolvedValueOnce({
            data: {
                id: 11,
                customerId: 1,
                quotationDate: '2026-12-01',
                validUntil: '2026-12-08',
                taxPercentage: 18,
                discount: 0,
                status: 'SENT',
                items: []
            }
        });

        render(
            <MemoryRouter future={routerFuture} initialEntries={['/quotations/edit/11']}>
                <Routes>
                    <Route path="/quotations/edit/:id" element={<QuotationFormPage />} />
                </Routes>
            </MemoryRouter>
        );

        await waitFor(() => {
            expect(quotationService.getById).toHaveBeenCalledWith('11');
        });
        expect(screen.queryByRole('button', { name: /generate back-to-back po/i })).not.toBeInTheDocument();
    });

    it('hides Bill Pad upload controls from SALES on OrderFormPage', async () => {
        useAuthStore.setState({
            user: { id: 3, username: 'qasales', fullName: 'QA Sales', role: 'SALES' },
            isAuthenticated: true
        });

        customerService.getActive.mockResolvedValueOnce({ data: [] });
        productService.getAll.mockResolvedValueOnce({ data: { content: [] } });
        orderService.getById.mockResolvedValueOnce({
            data: {
                id: 15,
                customerId: 1,
                orderDate: '2026-12-01',
                status: 'PENDING',
                taxPercentage: 18,
                discount: 0,
                shippingCharge: 0,
                billPadImageUrl: '',
                items: []
            }
        });

        render(
            <MemoryRouter future={routerFuture} initialEntries={['/orders/edit/15']}>
                <Routes>
                    <Route path="/orders/edit/:id" element={<OrderFormPage />} />
                </Routes>
            </MemoryRouter>
        );

        await waitFor(() => {
            expect(orderService.getById).toHaveBeenCalledWith('15');
        });
        expect(screen.queryByText('Upload Reference Image')).not.toBeInTheDocument();
    });

    it('hides Brands link from SALES and hides both Brands and Categories from WAREHOUSE on ProductListPage', async () => {
        brandService.getActive.mockResolvedValue({ data: [] });
        categoryService.getActive.mockResolvedValue({ data: [] });
        productService.getAll.mockResolvedValue({ data: { content: [], totalPages: 0, totalElements: 0, number: 0 } });

        useAuthStore.setState({
            user: { id: 3, username: 'qasales', role: 'SALES' },
            isAuthenticated: true
        });

        const { unmount } = render(
            <MemoryRouter future={routerFuture}>
                <ProductListPage />
            </MemoryRouter>
        );

        await waitFor(() => {
            expect(productService.getAll).toHaveBeenCalled();
        });
        expect(screen.queryByRole('link', { name: /manage brands/i })).not.toBeInTheDocument();
        expect(screen.getByRole('link', { name: /manage categories/i })).toBeInTheDocument();

        unmount();

        useAuthStore.setState({
            user: { id: 4, username: 'qawarehouse', role: 'WAREHOUSE' },
            isAuthenticated: true
        });

        render(
            <MemoryRouter future={routerFuture}>
                <ProductListPage />
            </MemoryRouter>
        );

        await waitFor(() => {
            expect(productService.getAll).toHaveBeenCalledTimes(2);
        });
        expect(screen.queryByRole('link', { name: /manage brands/i })).not.toBeInTheDocument();
        expect(screen.queryByRole('link', { name: /manage categories/i })).not.toBeInTheDocument();
    });
});
