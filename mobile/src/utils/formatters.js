export const formatMoney = (value) => {
  const number = Number(value || 0);
  return `INR ${number.toLocaleString('en-IN', { maximumFractionDigits: 2 })}`;
};

export const formatDate = (value) => {
  if (!value) return '-';
  const raw = String(value).trim();
  if (!raw) return '-';
  // Keep plain YYYY-MM-DD strings stable while formatting full ISO timestamps cleanly.
  if (raw.includes('T')) {
    const parsed = new Date(raw);
    if (!Number.isNaN(parsed.getTime())) {
      return parsed.toLocaleString('en-IN', {
        day: '2-digit',
        month: 'short',
        year: 'numeric',
        hour: '2-digit',
        minute: '2-digit'
      });
    }
  }
  return raw;
};

export const todayIso = () => new Date().toISOString().split('T')[0];

export const addDaysIso = (days) => {
  const date = new Date();
  date.setDate(date.getDate() + days);
  return date.toISOString().split('T')[0];
};

export const joinAddress = (item) =>
  [item?.billingAddress || item?.shippingAddress || item?.address, item?.city, item?.state, item?.pincode]
    .filter(Boolean)
    .join(', ');
