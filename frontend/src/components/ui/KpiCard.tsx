import React from 'react';
import { Link } from 'react-router-dom';
import type { LucideIcon } from 'lucide-react';

export type KpiTone = 'teal' | 'emerald' | 'amber' | 'rose' | 'slate';

export interface KpiCardProps {
    label: string;
    value: React.ReactNode;
    subtitle?: React.ReactNode;
    delta?: string;
    deltaType?: 'positive' | 'negative';
    icon?: LucideIcon;
    tone?: KpiTone;
    to?: string;
    onClick?: () => void;
    loading?: boolean;
    footer?: React.ReactNode;
    className?: string;
}

const ICON_TONE_CLASSES: Record<KpiTone, string> = {
    teal: 'bg-[#F0FDFA] text-[#0F766E] border-[#99F6E4]/70',
    emerald: 'bg-[#ECFDF5] text-[#047857] border-[#A7F3D0]/70',
    amber: 'bg-[#FFFBEB] text-[#B45309] border-[#FDE68A]/70',
    rose: 'bg-[#FEF2F2] text-[#B91C1C] border-[#FECACA]/70',
    slate: 'bg-[#F1F5F9] text-[#475569] border-[#CBD5E1]/70',
};

/**
 * Unified Swiss Ceramic Minimalist KPI card matching mobile KpiCard tokens.
 */
export const KpiCard: React.FC<KpiCardProps> = ({
    label,
    value,
    subtitle,
    delta,
    deltaType = 'positive',
    icon: Icon,
    tone = 'teal',
    to,
    onClick,
    loading = false,
    footer,
    className = '',
}) => {
    const body = (
        <div
            className={`bg-white border border-slate-200 rounded-xl p-4 xl:p-5 flex flex-col justify-between transition-all hover:border-teal-300 hover:shadow-sm ${className}`}
        >
            <div className="flex items-start justify-between gap-2.5">
                <div className="min-w-0 flex-1">
                    <span className="block text-[11px] font-bold uppercase tracking-wide text-slate-500 leading-tight">
                        {label}
                    </span>
                    {loading ? (
                        <div className="h-8 w-28 bg-slate-100 animate-pulse rounded-md mt-2" />
                    ) : (
                        <div className="text-xl xl:text-2xl font-extrabold text-slate-900 mt-1.5 tabular-nums tracking-tight whitespace-nowrap">
                            {value}
                        </div>
                    )}
                </div>
                {Icon && (
                    <div
                        aria-hidden="true"
                        className={`shrink-0 p-2.5 rounded-lg border ${ICON_TONE_CLASSES[tone]}`}
                    >
                        <Icon size={18} />
                    </div>
                )}
            </div>

            {(delta || subtitle || footer) && (
                <div className="mt-4 pt-3 border-t border-slate-100 flex items-center justify-between gap-2 text-xs">
                    {footer ?? (
                        <div className="flex items-center gap-2 min-w-0">
                            {delta && (
                                <span
                                    className={`font-bold ${
                                        deltaType === 'negative' ? 'text-[#B91C1C]' : 'text-[#047857]'
                                    }`}
                                >
                                    {delta}
                                </span>
                            )}
                            {subtitle && (
                                <span className="text-slate-600 font-medium truncate">{subtitle}</span>
                            )}
                        </div>
                    )}
                </div>
            )}
        </div>
    );

    if (to) {
        return (
            <Link to={to} className="block group focus:outline-none focus-visible:ring-2 focus-visible:ring-teal-700 rounded-xl">
                {body}
            </Link>
        );
    }

    if (onClick) {
        return (
            <button
                type="button"
                onClick={onClick}
                className="w-full text-left group focus:outline-none focus-visible:ring-2 focus-visible:ring-teal-700 rounded-xl"
            >
                {body}
            </button>
        );
    }

    return body;
};

export default KpiCard;
