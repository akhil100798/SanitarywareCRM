import React from 'react';
import { Link } from 'react-router-dom';
import type { LucideIcon } from 'lucide-react';
import { Inbox } from 'lucide-react';

export interface EmptyStateProps {
    icon?: LucideIcon;
    title: string;
    description?: string;
    actionLabel?: string;
    actionTo?: string;
    onAction?: () => void;
    secondaryActionLabel?: string;
    onSecondaryAction?: () => void;
}

/**
 * Swiss Ceramic empty state with crisp Lucide icon and primary CTA.
 */
export const EmptyState: React.FC<EmptyStateProps> = ({
    icon: Icon = Inbox,
    title,
    description,
    actionLabel,
    actionTo,
    onAction,
    secondaryActionLabel,
    onSecondaryAction,
}) => {
    return (
        <div className="flex flex-col items-center justify-center text-center py-12 px-6">
            <div
                aria-hidden="true"
                className="w-12 h-12 rounded-xl bg-[#F0FDFA] border border-[#99F6E4]/70 text-[#0F766E] flex items-center justify-center mb-3"
            >
                <Icon size={22} />
            </div>
            <h3 className="text-sm font-bold text-slate-900">{title}</h3>
            {description && (
                <p className="text-xs text-slate-500 mt-1 max-w-sm">{description}</p>
            )}
            {(actionLabel || secondaryActionLabel) && (
                <div className="mt-4 flex flex-wrap items-center justify-center gap-2.5">
                    {actionLabel && actionTo && (
                        <Link to={actionTo} className="btn-primary text-xs px-4 py-2">
                            {actionLabel}
                        </Link>
                    )}
                    {actionLabel && !actionTo && onAction && (
                        <button type="button" onClick={onAction} className="btn-primary text-xs px-4 py-2">
                            {actionLabel}
                        </button>
                    )}
                    {secondaryActionLabel && onSecondaryAction && (
                        <button
                            type="button"
                            onClick={onSecondaryAction}
                            className="btn-secondary text-xs px-3.5 py-2"
                        >
                            {secondaryActionLabel}
                        </button>
                    )}
                </div>
            )}
        </div>
    );
};

export default EmptyState;
