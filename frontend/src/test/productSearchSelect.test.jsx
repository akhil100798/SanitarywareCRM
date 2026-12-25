import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import ProductSearchSelect from '../components/ProductSearchSelect';

vi.mock('../services/productService', () => ({
    productService: {
        search: vi.fn().mockResolvedValue({ data: { content: [] } }),
        getAll: vi.fn().mockResolvedValue({ data: { content: [] } }),
    },
}));

describe('ProductSearchSelect active product filtering', () => {
    const products = [
        { id: 1, name: 'Active Basin', sku: 'ACT-01', sellingPrice: 500, isActive: true, isAvailable: true },
        { id: 2, name: 'Inactive Closet', sku: 'INA-01', sellingPrice: 1200, isActive: false, isAvailable: true },
        { id: 3, name: 'Unavailable Tap', sku: 'UNA-01', sellingPrice: 300, isActive: true, isAvailable: false },
    ];

    it('excludes inactive and unavailable products from dropdown options', () => {
        render(
            <ProductSearchSelect
                value=""
                onChange={vi.fn()}
                products={products}
                placeholder="Select Product"
            />
        );

        fireEvent.click(screen.getByRole('button'));

        expect(screen.getByText('Active Basin')).toBeInTheDocument();
        expect(screen.queryByText('Inactive Closet')).not.toBeInTheDocument();
        expect(screen.queryByText('Unavailable Tap')).not.toBeInTheDocument();
    });

    it('still displays an already-selected deactivated product name on edit screens', () => {
        render(
            <ProductSearchSelect
                value={2}
                onChange={vi.fn()}
                products={products}
                placeholder="Select Product"
            />
        );

        expect(screen.getByText('Inactive Closet (INA-01)')).toBeInTheDocument();
    });
});
