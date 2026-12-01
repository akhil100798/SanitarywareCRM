import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { ReportsPage } from '../pages/reports/ReportsPage';
import reportService from '../services/reportService';

vi.mock('../services/reportService', () => ({
    default: {
        getSalesSummary: vi.fn(),
        getGstTaxSummary: vi.fn(),
        getPaymentAging: vi.fn(),
        getDeadStock: vi.fn(),
        getBrandMargins: vi.fn(),
        getCustomerOutstanding: vi.fn(),
        getDistributorOutstanding: vi.fn(),
        getPaymentSummary: vi.fn(),
        getPurchaseSummary: vi.fn(),
        getInventorySummary: vi.fn(),
        exportGstTaxSummary: vi.fn(),
        exportPaymentAging: vi.fn(),
    }
}));

vi.mock('react-hot-toast', () => ({
    default: {
        success: vi.fn(),
        error: vi.fn()
    }
}));

describe('ReportsPage P3 Modules', () => {
    beforeEach(() => {
        vi.clearAllMocks();
    });

    it('renders GST Tax Summary with real ReportDTO fields, HSN breakdown, and invoices', async () => {
        reportService.getSalesSummary.mockResolvedValueOnce({
            data: { totalSales: 100000, totalOrders: 5 }
        });

        reportService.getGstTaxSummary.mockResolvedValueOnce({
            data: {
                totalInvoices: 12,
                totalTaxableAmount: 200000,
                totalCgst: 18000,
                totalSgst: 18000,
                totalIgst: 0,
                totalTax: 36000,
                totalInvoiceAmount: 236000,
                hsnBreakdowns: [
                    {
                        hsnCode: '6910',
                        taxRate: 18,
                        taxableAmount: 200000,
                        cgstAmount: 18000,
                        sgstAmount: 18000,
                        igstAmount: 0,
                        totalTax: 36000
                    }
                ],
                invoices: [
                    {
                        invoiceNumber: 'INV-2026-001',
                        invoiceDate: '2026-11-15',
                        customerName: 'Acme Builders',
                        gstin: '27AAAAA0000A1Z5',
                        taxableAmount: 100000,
                        cgstAmount: 9000,
                        sgstAmount: 9000,
                        igstAmount: 0,
                        totalTax: 18000,
                        invoiceTotal: 118000
                    }
                ]
            }
        });

        render(<ReportsPage />);

        const gstTab = screen.getByRole('tab', { name: /gst tax summary/i });
        fireEvent.click(gstTab);

        await waitFor(() => {
            expect(reportService.getGstTaxSummary).toHaveBeenCalled();
        });

        expect(await screen.findByText('HSN Code Breakdown (GSTR-1 Table 12)')).toBeInTheDocument();
        expect(screen.getByText('6910')).toBeInTheDocument();
        expect(screen.getByText('INV-2026-001')).toBeInTheDocument();
        expect(screen.getByText('Acme Builders')).toBeInTheDocument();
        expect(screen.getByText('27AAAAA0000A1Z5')).toBeInTheDocument();
        expect(screen.getByText('₹2,36,000')).toBeInTheDocument();
        expect(screen.getByText('₹1,18,000')).toBeInTheDocument();
        expect(screen.getAllByText('₹36,000').length).toBeGreaterThanOrEqual(2);
    });

    it('renders Payment Aging Schedule with real ReportDTO fields and age buckets', async () => {
        reportService.getSalesSummary.mockResolvedValueOnce({
            data: { totalSales: 50000 }
        });

        reportService.getPaymentAging.mockResolvedValueOnce({
            data: {
                totalOutstanding: 75000,
                totalCustomers: 1,
                bucket0To30: 25000,
                bucket31To60: 20000,
                bucket61To90: 15000,
                bucket90Plus: 15000,
                items: [
                    {
                        customerId: 101,
                        customerName: 'Premier Interiors',
                        phoneNumber: '9876543210',
                        customerType: 'CONTRACTOR',
                        totalOutstanding: 75000,
                        bucket0To30: 25000,
                        bucket31To60: 20000,
                        bucket61To90: 15000,
                        bucket90Plus: 15000
                    }
                ]
            }
        });

        render(<ReportsPage />);

        const agingTab = screen.getByRole('tab', { name: /payment aging buckets/i });
        fireEvent.click(agingTab);

        await waitFor(() => {
            expect(reportService.getPaymentAging).toHaveBeenCalled();
        });

        expect(await screen.findByText('Customer Receivables Aging Schedule')).toBeInTheDocument();
        expect(screen.getByText('Premier Interiors')).toBeInTheDocument();
        expect(screen.getByText('CONTRACTOR')).toBeInTheDocument();
        expect(screen.getByText('9876543210')).toBeInTheDocument();
        expect(screen.getAllByText('₹75,000').length).toBeGreaterThanOrEqual(2);
    });

    it('renders Dead Stock report using dormantDays query param and real ReportDTO fields', async () => {
        reportService.getSalesSummary.mockResolvedValueOnce({
            data: { totalSales: 50000 }
        });

        reportService.getDeadStock.mockResolvedValue({
            data: {
                totalDormantProducts: 1,
                totalDormantStock: 15,
                totalDormantValue: 45000,
                items: [
                    {
                        productId: 201,
                        productName: 'Legacy Ceramic Basin',
                        sku: 'BAS-LEG-01',
                        brandName: 'Jaquar',
                        categoryName: 'Wash Basins',
                        currentStock: 15,
                        unitPrice: 3000,
                        stockValue: 45000,
                        lastSaleDate: '2026-05-10',
                        daysDormant: 195
                    }
                ]
            }
        });

        render(<ReportsPage />);

        const deadStockTab = screen.getByRole('tab', { name: /dead-stock/i });
        fireEvent.click(deadStockTab);

        await waitFor(() => {
            expect(reportService.getDeadStock).toHaveBeenCalledWith({ dormantDays: 90 });
        });

        expect(await screen.findByText('Legacy Ceramic Basin')).toBeInTheDocument();
        expect(screen.getByText('BAS-LEG-01')).toBeInTheDocument();
        expect(screen.getByText('195 days')).toBeInTheDocument();
        expect(screen.getAllByText('₹45,000').length).toBeGreaterThanOrEqual(2);

        // Clicking Refresh must preserve dormantDays and never pass SyntheticEvent
        const refreshButton = screen.getByRole('button', { name: /refresh/i });
        fireEvent.click(refreshButton);

        await waitFor(() => {
            expect(reportService.getDeadStock).toHaveBeenLastCalledWith({ dormantDays: 90 });
        });
    });

    it('renders Brand Gross Margins report with real ReportDTO fields', async () => {
        reportService.getSalesSummary.mockResolvedValueOnce({
            data: { totalSales: 50000 }
        });

        reportService.getBrandMargins.mockResolvedValueOnce({
            data: {
                totalRevenue: 500000,
                totalCost: 350000,
                totalGrossMargin: 150000,
                overallMarginPercentage: 30.0,
                items: [
                    {
                        brandId: 5,
                        brandName: 'Kohler',
                        unitsSold: 25,
                        revenue: 500000,
                        costOfGoodsSold: 350000,
                        grossMargin: 150000,
                        marginPercentage: 30.0
                    }
                ]
            }
        });

        render(<ReportsPage />);

        const brandMarginsTab = screen.getByRole('tab', { name: /brand gross margins/i });
        fireEvent.click(brandMarginsTab);

        await waitFor(() => {
            expect(reportService.getBrandMargins).toHaveBeenCalled();
        });

        expect(await screen.findByText('Brand-Wise Gross Margins & Profitability (1)')).toBeInTheDocument();
        expect(screen.getByText('Kohler')).toBeInTheDocument();
        expect(screen.getByText('25')).toBeInTheDocument();
        expect(screen.getAllByText('₹5,00,000').length).toBeGreaterThanOrEqual(2);
        expect(screen.getAllByText('30%').length).toBeGreaterThanOrEqual(2);
    });
});
