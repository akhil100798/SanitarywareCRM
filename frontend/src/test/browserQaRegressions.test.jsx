import { afterEach, describe, expect, it, vi } from 'vitest';
import { useState } from 'react';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import CustomerFormPage from '../pages/customers/CustomerFormPage';
import DiscountsPage from '../pages/discounts/DiscountsPage';
import ProductSearchSelect from '../components/ProductSearchSelect';
import PaymentListPage from '../pages/payments/PaymentListPage';
import QuotationFormPage from '../pages/quotations/QuotationFormPage';
import OrderFormPage from '../pages/orders/OrderFormPage';
import customerService from '../services/customerService';
import discountRuleService from '../services/discountRuleService';
import paymentService from '../services/paymentService';
import { productService, brandService, categoryService } from '../services/productService';

vi.mock('../services/customerService', () => ({ default: { create: vi.fn(), getById: vi.fn(), update: vi.fn() } }));
vi.mock('../services/discountRuleService', () => ({ default: { getAll: vi.fn(), create: vi.fn(), update: vi.fn(), delete: vi.fn() } }));
vi.mock('../services/paymentService', () => ({ default: { getAll: vi.fn(), sendWhatsApp: vi.fn() } }));
vi.mock('../services/productService', () => ({
    productService: { getAll: vi.fn() },
    brandService: { getActive: vi.fn() },
    categoryService: { getActive: vi.fn() },
}));
vi.mock('react-hot-toast', () => ({ default: { error: vi.fn(), success: vi.fn(), loading: vi.fn() } }));
vi.mock('../hooks/useKeyboardShortcuts', () => ({ default: vi.fn() }));

const emptyList = { data: [] };
const renderInRouter = (node, initialEntries = ['/']) => render(
    <MemoryRouter initialEntries={initialEntries}>{node}</MemoryRouter>
);

afterEach(() => vi.resetAllMocks());

describe('live browser QA regressions', () => {
    it('releases customer save state and reports timed out requests', async () => {
        customerService.create.mockRejectedValueOnce({ code: 'ECONNABORTED' });
        renderInRouter(<CustomerFormPage />);

        fireEvent.change(screen.getByLabelText('Full Name *'), { target: { value: 'Test Customer' } });
        fireEvent.change(screen.getByLabelText('Phone Number *'), { target: { value: '9876543210' } });
        fireEvent.click(screen.getByRole('button', { name: 'Save Customer' }));

        await waitFor(() => expect(screen.getByRole('button', { name: 'Save Customer' })).toBeEnabled());
        expect(await screen.findByText('Save Customer')).toBeInTheDocument();
        expect((await import('react-hot-toast')).default.error).toHaveBeenCalledWith(
            'Customer save timed out. Check your connection and try again.'
        );
    });

    it('leaves the customer edit loading state after a timed out load', async () => {
        customerService.getById.mockRejectedValueOnce({ code: 'ECONNABORTED' });
        render(
            <MemoryRouter initialEntries={['/customers/edit/17']}>
                <Routes>
                    <Route path="/customers/edit/:id" element={<CustomerFormPage />} />
                    <Route path="/customers" element={<p>Customer directory</p>} />
                </Routes>
            </MemoryRouter>
        );

        expect(await screen.findByText('Customer directory')).toBeInTheDocument();
        expect(screen.queryByText('Assembling customer record...')).not.toBeInTheDocument();
        expect((await import('react-hot-toast')).default.error).toHaveBeenCalledWith(
            'Customer request timed out. Check your connection and try again.'
        );
    });

    it('clears discount submit state before a slow rules refresh finishes', async () => {
        let resolveRefresh;
        discountRuleService.getAll
            .mockImplementationOnce(() => new Promise((resolve) => { resolveRefresh = resolve; }))
            .mockResolvedValueOnce(emptyList);
        brandService.getActive.mockResolvedValue(emptyList);
        categoryService.getActive.mockResolvedValue({ data: [{ id: 2, name: 'CPVC Pipes' }] });
        discountRuleService.create.mockResolvedValue({ data: { id: 1 } });
        renderInRouter(<DiscountsPage />);

        fireEvent.change(screen.getByLabelText('Category'), { target: { value: '2' } });
        fireEvent.change(screen.getByLabelText('Suggested discount (%)'), { target: { value: '5' } });
        fireEvent.change(screen.getByLabelText('Maximum sales discount (%)'), { target: { value: '10' } });
        fireEvent.click(screen.getByRole('button', { name: 'Add rule' }));

        await waitFor(() => expect(screen.getByRole('button', { name: 'Add rule' })).toBeEnabled());
        await waitFor(() => expect(resolveRefresh).toBeTypeOf('function'));
        resolveRefresh(emptyList);
    });

    it('deletes a discount rule and updates the visible list', async () => {
        discountRuleService.getAll.mockResolvedValue({ data: [{
            id: 12, brandId: null, categoryId: 3, customerType: null,
            discountPercent: 5, maxDiscountPercent: 10, isActive: true,
        }] });
        brandService.getActive.mockResolvedValue(emptyList);
        categoryService.getActive.mockResolvedValue({ data: [{ id: 3, name: 'CPVC Pipes' }] });
        discountRuleService.delete.mockResolvedValue({ status: 204 });
        vi.spyOn(window, 'confirm').mockReturnValue(true);
        renderInRouter(<DiscountsPage />);

        await screen.findByRole('button', { name: 'Delete rule 12' });
        expect(screen.getAllByText('CPVC Pipes').length).toBeGreaterThan(0);
        fireEvent.click(screen.getByRole('button', { name: 'Delete rule 12' }));
        await waitFor(() => expect(screen.getByText('No discount rules configured')).toBeInTheDocument());
        expect(discountRuleService.delete).toHaveBeenCalledWith(12);
    });

    it('loads and displays initial active product choices when the selector opens empty', async () => {
        productService.getAll.mockResolvedValue({ data: { content: [{
            id: 5, name: 'CPVC Pipe', sku: 'SKU-5', sellingPrice: 100, gstRate: 18,
            stockQuantity: 3, isAvailable: true,
        }] } });
        const Wrapper = () => {
            const [products, setProducts] = useState([]);
            return <ProductSearchSelect value="" onChange={vi.fn()} products={products} onProductsUpdate={(next) => setProducts(next)} />;
        };
        render(<Wrapper />);
        fireEvent.click(screen.getByRole('button', { name: 'Select Product' }));

        expect(await screen.findByText('CPVC Pipe')).toBeInTheDocument();
        expect(screen.getByText('GST: 18%')).toBeInTheDocument();
        expect(productService.getAll).toHaveBeenCalledWith({ isActive: true, isAvailable: true, size: 50 });
    });

    it('provides a Record Payment link beside CSV export', async () => {
        paymentService.getAll.mockResolvedValue(emptyList);
        renderInRouter(<PaymentListPage />);

        const recordPayment = await screen.findByRole('link', { name: 'Record Payment' });
        expect(recordPayment).toHaveAttribute('href', '/payments/new');
        expect(screen.getByRole('button', { name: /Export CSV/ })).toBeInTheDocument();
    });

    it('offers customer creation when quotations and orders have no active customers', async () => {
        customerService.getActive = vi.fn().mockResolvedValue(emptyList);
        productService.getAll.mockResolvedValue({ data: { content: [] } });
        const { unmount } = renderInRouter(<QuotationFormPage />);
        expect(await screen.findByText(/No active customers found/)).toBeInTheDocument();
        expect(screen.getByRole('link', { name: 'Create a customer' })).toHaveAttribute('href', '/customers/new');
        unmount();

        renderInRouter(<OrderFormPage />);
        expect(await screen.findByText(/No active customers found/)).toBeInTheDocument();
        expect(screen.getByRole('link', { name: 'Create a customer' })).toHaveAttribute('href', '/customers/new');
    });

    it('keeps the quotation form usable and shows the actual customer-load error', async () => {
        customerService.getActive.mockRejectedValueOnce({ response: { data: { message: 'Customer access denied' } } });
        productService.getAll.mockResolvedValueOnce({ data: { content: [] } });
        renderInRouter(<QuotationFormPage />);

        expect(await screen.findByText('Create Sales Quotation')).toBeInTheDocument();
        expect((await import('react-hot-toast')).default.error).toHaveBeenCalledWith('Customer access denied');
        expect(screen.queryByText('Something went wrong')).not.toBeInTheDocument();
    });
});
