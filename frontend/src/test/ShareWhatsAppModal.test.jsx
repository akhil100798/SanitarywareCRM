import { describe, it, expect, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import ShareWhatsAppModal from '../pages/quotations/ShareWhatsAppModal';

vi.mock('react-hot-toast', () => ({
    default: {
        success: vi.fn(),
        error: vi.fn(),
        loading: vi.fn()
    }
}));

vi.mock('../services/quotationService', () => ({
    default: {
        sendWhatsApp: vi.fn(),
        downloadPdf: vi.fn()
    }
}));

describe('ShareWhatsAppModal', () => {
    it('renders cleanly when toggled from closed/null to open without React hook-order errors', () => {
        const quotation = {
            id: 42,
            quotationNumber: 'QT-2026-042',
            customerName: 'Ramesh Sharma',
            customerPhone: '9876543210',
            subtotal: 10000,
            taxAmount: 1800,
            total: 11800,
            shareToken: 'share-token-xyz',
            items: [{ id: 1 }]
        };

        const { rerender } = render(
            <ShareWhatsAppModal isOpen={false} onClose={() => {}} quotation={null} />
        );
        expect(screen.queryByText('Share Quotation via WhatsApp')).not.toBeInTheDocument();

        rerender(
            <ShareWhatsAppModal isOpen={true} onClose={() => {}} quotation={quotation} />
        );

        expect(screen.getByText('Share Quotation via WhatsApp')).toBeInTheDocument();
        expect(screen.getByText('Quote: QT-2026-042')).toBeInTheDocument();
        expect(screen.getByDisplayValue('Ramesh Sharma')).toBeInTheDocument();
        expect(screen.getByDisplayValue('9876543210')).toBeInTheDocument();
    });
});
