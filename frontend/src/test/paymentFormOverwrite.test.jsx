import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import PaymentFormPage from '../pages/payments/PaymentFormPage';
import orderService from '../services/orderService';

vi.mock('../services/orderService', () => ({
    default: {
        getById: vi.fn(),
        getAll: vi.fn(),
    },
}));

vi.mock('../services/paymentService', () => ({
    default: {
        create: vi.fn(),
    },
}));

vi.mock('../store/authStore', () => ({
    useAuthStore: (selector) => selector({ user: { id: 1, role: 'ADMIN' } }),
}));

describe('PaymentFormPage async order load and amount overwrite regression', () => {
    beforeEach(() => {
        vi.clearAllMocks();
        sessionStorage.clear();
    });

    it('shows loading state (not "not found") while fetching and preserves user-typed amount when order resolves late', async () => {
        let resolveOrder;
        orderService.getById.mockReturnValue(
            new Promise((resolve) => {
                resolveOrder = resolve;
            })
        );

        render(
            <MemoryRouter initialEntries={['/payments/new?orderId=420001']}>
                <Routes>
                    <Route path="/payments/new" element={<PaymentFormPage />} />
                </Routes>
            </MemoryRouter>
        );

        // Must NOT flash "not found" while request is in flight
        expect(screen.queryByText(/Order details not found or failed to load/i)).not.toBeInTheDocument();
        expect(screen.getByLabelText(/Loading order details/i)).toBeInTheDocument();

        // Cashier types partial payment before order fetch resolves
        const amountInput = screen.getByRole('spinbutton');
        fireEvent.change(amountInput, { target: { value: '500' } });
        expect(amountInput.value).toBe('500');

        // Late order response arrives with full balance
        resolveOrder({
            data: {
                id: 420001,
                orderNumber: 'ORD-20261226-897005',
                total: 1699.2,
                balanceAmount: 1699.2,
            },
        });

        await waitFor(() => {
            expect(screen.getByText('ORD-20261226-897005')).toBeInTheDocument();
        });

        // User-typed partial amount MUST NOT be overwritten
        expect(amountInput.value).toBe('500');
    });

    it('prefills balanceAmount when cashier has not edited the amount', async () => {
        orderService.getById.mockResolvedValue({
            data: {
                id: 420001,
                orderNumber: 'ORD-20261226-897005',
                total: 1699.2,
                balanceAmount: 1699.2,
            },
        });

        render(
            <MemoryRouter initialEntries={['/payments/new?orderId=420001']}>
                <Routes>
                    <Route path="/payments/new" element={<PaymentFormPage />} />
                </Routes>
            </MemoryRouter>
        );

        await waitFor(() => {
            expect(screen.getByText('ORD-20261226-897005')).toBeInTheDocument();
        });

        const amountInput = screen.getByRole('spinbutton');
        await waitFor(() => {
            expect(amountInput.value).toBe('1699.2');
        });
    });
});
