export async function resolveLineItemDiscounts(items, customerId, resolveDiscount) {
    return Promise.all(items.map(async (item) => {
        if (!item.productId || item.discountManuallyOverridden) return null;
        try {
            const response = await resolveDiscount(item.productId, customerId);
            return { productId: String(item.productId), data: response?.data ?? response };
        } catch {
            return null;
        }
    }));
}

export function applyLineItemDiscountResolutions(items, resolutions) {
    return items.map((item) => {
        if (!item.productId || item.discountManuallyOverridden) return item;
        const resolution = resolutions.find((entry) => entry?.productId === String(item.productId))?.data;
        if (!resolution) return item;

        const discountPercentage = resolution.discountPercent ?? 0;
        const unitPrice = Number(item.unitPrice) || 0;
        const quantity = Number(item.quantity) || 0;
        return {
            ...item,
            discountPercentage,
            suggestedDiscountPercent: discountPercentage,
            maxDiscountPercent: resolution.maxDiscountPercent,
            matchedScope: resolution.matchedScope,
            lineTotal: unitPrice * quantity * (1 - (Number(discountPercentage) || 0) / 100),
        };
    });
}
