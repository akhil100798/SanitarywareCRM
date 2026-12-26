export const round2 = (value) => {
    const n = Number(value);
    if (!Number.isFinite(n)) return 0;
    return Math.round((n + Number.EPSILON) * 100) / 100;
};

export const formatINR = (value) => {
    const rounded = round2(value);
    return rounded.toLocaleString('en-IN', {
        minimumFractionDigits: 2,
        maximumFractionDigits: 2,
    });
};

export const calculateDocumentTotals = ({ items = [], taxPercentage, discount, shippingCharge }) => {
    const subtotal = round2(items.reduce((sum, item) => sum + round2(item.lineTotal), 0));
    const taxAmount = round2(subtotal * (Number(taxPercentage) || 0) / 100);
    const total = Math.max(0, round2(subtotal + taxAmount + (Number(shippingCharge) || 0) - (Number(discount) || 0)));
    return { subtotal, taxAmount, total };
};
