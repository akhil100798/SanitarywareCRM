import { describe, expect, it, vi } from 'vitest';
import { applyLineItemDiscountResolutions, resolveLineItemDiscounts } from '../utils/discountResolution';

describe('customer-specific line item discount resolution', () => {
    it('re-resolves every product for the selected customer and updates the cap hint', async () => {
        const resolveDiscount = vi.fn(async (productId, customerId) => ({ data: {
            discountPercent: customerId === 'wholesale' ? 12 : 4,
            maxDiscountPercent: 15,
            matchedScope: 'CATEGORY',
        } }));
        const items = [
            { productId: 7, quantity: 2, unitPrice: 100, discountPercentage: 1 },
            { productId: 9, quantity: 1, unitPrice: 50, discountPercentage: 0 },
            { productId: '', quantity: 1, unitPrice: 10 },
            { productId: 11, quantity: 1, unitPrice: 100, discountPercentage: 8, discountManuallyOverridden: true },
        ];

        const resolutions = await resolveLineItemDiscounts(items, 'wholesale', resolveDiscount);
        const updated = applyLineItemDiscountResolutions(items, resolutions);

        expect(resolveDiscount).toHaveBeenCalledTimes(2);
        expect(resolveDiscount).toHaveBeenNthCalledWith(1, 7, 'wholesale');
        expect(resolveDiscount).toHaveBeenNthCalledWith(2, 9, 'wholesale');
        expect(updated[0]).toMatchObject({
            discountPercentage: 12,
            suggestedDiscountPercent: 12,
            maxDiscountPercent: 15,
            matchedScope: 'CATEGORY',
            lineTotal: 176,
        });
        expect(updated[1].lineTotal).toBe(44);
        expect(updated[2]).toEqual(items[2]);
        expect(updated[3]).toEqual(items[3]);
    });
});
