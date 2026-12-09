import { afterEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import OrderFormPage from '../pages/orders/OrderFormPage';
import OrderReturnModal from '../components/OrderReturnModal';
import { useAuthStore } from '../store/authStore';
import orderService from '../services/orderService';
import paymentService from '../services/paymentService';
import customerService from '../services/customerService';
import { productService } from '../services/productService';

vi.mock('../services/orderService', () => ({
    default: {
        create: vi.fn(),
        update: vi.fn(),
        getById: vi.fn(),
        processReturn: vi.fn(),
        getReturns: vi.fn(),
    }
}));
vi.mock('../services/paymentService', () => ({
    default: {
        create: vi.fn(),
    }
}));
vi.mock('../services/customerService', () => ({
    default: {
        getActive: vi.fn(),
    }
}));
vi.mock('../services/productService', () => ({
    productService: {
        getAll: vi.fn(),
        search: vi.fn(),
    }
}));
vi.mock('react-hot-toast', () => ({ default: { error: vi.fn(), success: vi.fn() } }));
vi.mock('../hooks/useKeyboardShortcuts', () => ({ default: vi.fn() }));

afterEach(() => {
    vi.resetAllMocks();
    useAuthStore.setState({ user: null, token: null, isAuthenticated: false });
});

describe('billing partial payment and customer returns', () => {
    it('creates an order and immediately records a partial payment from billing page', async () => {
        useAuthStore.setState({ user: { id: 7, role: 'SALES' }, token: 'tok', isAuthenticated: true });
        customerService.getActive.mockResolvedValue({ data: [{ id: 11, name: 'Kaveri Builders' }] });
        productService.getAll.mockResolvedValue({
            data: { content: [{ id: 5, name: 'Basin Mixer', sku: 'BM-5', sellingPrice: 1000, stockQuantity: 20 }] }
        });
        orderService.create.mockResolvedValue({
            data: { id: 88, orderNumber: 'ORD-0088', total: 1180, balanceAmount: 1180 }
        });
        paymentService.create.mockResolvedValue({ data: { id: 501 } });

        render(
            <MemoryRouter initialEntries={['/orders/new']}>
                <OrderFormPage />
            </MemoryRouter>
        );

        const customerSelect = await screen.findByDisplayValue('Select Customer');
        fireEvent.change(customerSelect, { target: { value: '11' } });
        fireEvent.click(screen.getByRole('button', { name: /Add Product Item/i }));
        fireEvent.click(screen.getByRole('button', { name: 'Select Product' }));
        fireEvent.click(await screen.findByText('Basin Mixer'));

        fireEvent.click(screen.getByRole('button', { name: 'Partial Pay' }));
        const partialInput = screen.getByLabelText('Partial payment amount');
        fireEvent.change(partialInput, { target: { value: '400' } });

        fireEvent.click(screen.getByRole('button', { name: /Place Order/i }));

        await waitFor(() => expect(orderService.create).toHaveBeenCalledTimes(1));
        await waitFor(() => expect(paymentService.create).toHaveBeenCalledWith(
            expect.objectContaining({
                orderId: 88,
                amount: 400,
                paymentMethod: 'UPI'
            }),
            expect.any(String)
        ));
    });

    it('processes customer item return and shows adjusted bill / refund preview', async () => {
        const mockOrder = {
            id: 90,
            orderNumber: 'ORD-0090',
            status: 'DELIVERED',
            subtotal: 2000,
            taxPercentage: 18,
            taxAmount: 360,
            discount: 0,
            shippingCharge: 0,
            total: 2360,
            paidAmount: 2360,
            balanceAmount: 0,
            items: [
                { id: 301, productId: 5, productName: 'Wall Hung WC', productSku: 'WC-1', quantity: 2, unitPrice: 1000, discountPercentage: 0, lineTotal: 2000 }
            ]
        };
        orderService.processReturn.mockResolvedValue({ data: { returnNumber: 'RET-001', returnedTotal: 1180 } });
        const onSuccess = vi.fn();

        render(<OrderReturnModal open order={mockOrder} onClose={vi.fn()} onSuccess={onSuccess} />);

        const qtyInput = screen.getByLabelText('Return quantity for Wall Hung WC');
        fireEvent.change(qtyInput, { target: { value: '1' } });

        expect(screen.getByText('Refund Payable to Customer')).toBeInTheDocument();
        expect(screen.getByText('-₹1,180')).toBeInTheDocument();

        fireEvent.click(screen.getByRole('button', { name: /Confirm Return \(1\)/i }));

        await waitFor(() => expect(orderService.processReturn).toHaveBeenCalledWith(90, expect.objectContaining({
            items: [{ orderItemId: 301, quantity: 1 }],
            refundMethod: 'CASH',
            restock: true
        })));
        expect(onSuccess).toHaveBeenCalled();
    });
});
