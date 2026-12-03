import React from 'react';

export type StatusTone = 'success' | 'warning' | 'danger' | 'info' | 'neutral';

export interface StatusPillProps {
    label?: string;
    status?: string | null;
    type?: StatusTone;
    size?: 'sm' | 'md';
    className?: string;
}

const SUCCESS_STATUSES = new Set([
    'PAID', 'DELIVERED', 'ACCEPTED', 'ACTIVE', 'IN STOCK',
    'RESOLVED', 'SUCCESS', 'CONFIRMED', 'SYNCED', 'RECEIVED', 'AVAILABLE',
]);

const WARNING_STATUSES = new Set([
    'PENDING', 'PENDING_SYNC', 'SYNCING', 'PARTIAL', 'PROCESSING',
    'SENT', 'LOW STOCK', 'DISPATCHED', 'QUEUED', 'READY_TO_SHIP',
    'SHIPPED', 'ORDERED', 'PARTIALLY_RECEIVED',
]);

const DANGER_STATUSES = new Set([
    'UNPAID', 'CANCELLED', 'REJECTED', 'INACTIVE', 'EXPIRED',
    'OUT OF STOCK', 'OVERDUE', 'FAILED', 'HIGH', 'SYNC_ERROR',
    'CONFLICT', 'UNAVAILABLE', 'CRITICAL',
]);

const NEUTRAL_STATUSES = new Set([
    'DRAFT', 'ARCHIVED', 'UNKNOWN',
]);

const TONE_CLASSES: Record<StatusTone, string> = {
    success: 'bg-[#ECFDF5] text-[#047857] border-[#A7F3D0]',
    warning: 'bg-[#FFFBEB] text-[#B45309] border-[#FDE68A]',
    danger: 'bg-[#FEF2F2] text-[#B91C1C] border-[#FECACA]',
    info: 'bg-[#F0FDFA] text-[#0F766E] border-[#99F6E4]',
    neutral: 'bg-[#F1F5F9] text-[#475569] border-[#CBD5E1]',
};

export function resolveStatusTone(status?: string | null, explicitType?: StatusTone): StatusTone {
    if (explicitType) return explicitType;
    const normalized = String(status ?? '').trim().toUpperCase().replace(/_/g, ' ');
    const underscored = String(status ?? '').trim().toUpperCase();
    if (SUCCESS_STATUSES.has(normalized) || SUCCESS_STATUSES.has(underscored)) return 'success';
    if (WARNING_STATUSES.has(normalized) || WARNING_STATUSES.has(underscored)) return 'warning';
    if (DANGER_STATUSES.has(normalized) || DANGER_STATUSES.has(underscored)) return 'danger';
    if (NEUTRAL_STATUSES.has(normalized) || NEUTRAL_STATUSES.has(underscored)) return 'neutral';
    return 'info';
}

/**
 * Unified Swiss Ceramic Minimalist status pill matching mobile StatusPill tokens.
 */
export const StatusPill: React.FC<StatusPillProps> = ({
    label,
    status,
    type,
    size = 'sm',
    className = '',
}) => {
    const displayLabel = label ?? status ?? '';
    if (!displayLabel) return null;

    const tone = resolveStatusTone(displayLabel, type);
    const sizeClasses = size === 'md'
        ? 'px-3 py-1 text-xs'
        : 'px-2.5 py-0.5 text-[11px]';

    return (
        <span
            className={`inline-flex items-center justify-center rounded-full border font-bold tracking-wide uppercase whitespace-nowrap ${TONE_CLASSES[tone]} ${sizeClasses} ${className}`}
        >
            {displayLabel}
        </span>
    );
};

export default StatusPill;
