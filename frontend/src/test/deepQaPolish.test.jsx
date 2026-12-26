import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { round2, formatINR, calculateDocumentTotals } from '../utils/documentTotals';
import CustomerListPage from '../pages/customers/CustomerListPage';
import customerService from '../services/customerService';

vi.mock('../services/customerService', () => ({
    default: {
        getAll: vi.fn(),
        search: vi.fn(),
        delete: vi.fn(),
    },
}));

vi.mock('react-hot-toast', () => ({
    default: {
        success: vi.fn(),
        error: vi.fn(),
    },
}));

describe('Deep QA polish regressions', () => {
    beforeEach(() => {
        vi.clearAllMocks();
    });

    it('rounds currency totals strictly to 2 decimal places without 3-decimal leaks', () => {
        const quoteLine = round2(3 * 412 * (1 - 7.5 / 100));
        expect(quoteLine).toBe(1143.3);
        const quoteTotals = calculateDocumentTotals({
            items: [{ lineTotal: quoteLine }],
            taxPercentage: 18,
            discount: 0,
        });
        expect(quoteTotals.subtotal).toBe(1143.3);
        expect(quoteTotals.taxAmount).toBe(205.79);
        expect(quoteTotals.total).toBe(1349.09);
        expect(formatINR(quoteTotals.taxAmount)).toBe('205.79');
        expect(formatINR(quoteTotals.total)).toBe('1,349.09');

        const orderLine = round2(3 * 333.33 * (1 - 7.5 / 100));
        expect(orderLine).toBe(924.99);
        expect(formatINR(orderLine)).toBe('924.99');
    });

    it('filters /customers live when typing a substring without pressing Enter', async () => {
        customerService.getAll.mockResolvedValue({
            data: {
                content: [
                    { id: 1, name: 'Walk-in Customer', phoneNumber: '9999999999', isActive: true },
                    { id: 2, name: '<img src=x onerror=alert(1)>', phoneNumber: '8888888888', isActive: true },
                ],
                totalPages: 1,
                totalElements: 2,
                number: 0,
            },
        });
        customerService.search.mockResolvedValue({
            data: {
                content: [
                    { id: 2, name: '<img src=x onerror=alert(1)>', phoneNumber: '8888888888', isActive: true },
                ],
                totalPages: 1,
                totalElements: 1,
                number: 0,
            },
        });

        render(
            <MemoryRouter>
                <CustomerListPage />
            </MemoryRouter>
        );

        await waitFor(() => {
            expect(screen.getByText('Walk-in Customer')).toBeInTheDocument();
        });

        const searchInput = screen.getByLabelText('Search customers');
        fireEvent.change(searchInput, { target: { value: 'onerror' } });

        await waitFor(() => {
            expect(customerService.search).toHaveBeenCalledWith('onerror', { page: 0, size: 20 });
        }, { timeout: 1500 });

        await waitFor(() => {
            expect(screen.queryByText('Walk-in Customer')).not.toBeInTheDocument();
            expect(screen.getByText('<img src=x onerror=alert(1)>')).toBeInTheDocument();
        });
    });
});
