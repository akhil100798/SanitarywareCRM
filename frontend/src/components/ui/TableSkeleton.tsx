import React from 'react';

export interface TableSkeletonProps {
    rows?: number;
    columns?: number;
    label?: string;
    asTableRows?: boolean;
}

/**
 * Swiss Ceramic skeleton loader for tables and data grids.
 */
export const TableSkeleton: React.FC<TableSkeletonProps> = ({
    rows = 5,
    columns = 5,
    label = 'Loading records...',
    asTableRows = true,
}) => {
    if (asTableRows) {
        return (
            <>
                {Array.from({ length: rows }).map((_, rowIdx) => (
                    <tr
                        key={`skeleton-row-${rowIdx}`}
                        aria-hidden={rowIdx > 0}
                        className="animate-pulse border-b border-slate-100"
                    >
                        {Array.from({ length: columns }).map((__, colIdx) => (
                            <td key={`skeleton-cell-${rowIdx}-${colIdx}`} className="px-6 py-4">
                                <div
                                    className={`h-3.5 rounded bg-slate-100 ${
                                        colIdx === 0
                                            ? 'w-36'
                                            : colIdx === columns - 1
                                                ? 'w-16 ml-auto'
                                                : 'w-24'
                                    }`}
                                />
                                {colIdx === 0 && (
                                    <div className="h-2.5 w-24 rounded bg-slate-100/80 mt-2" />
                                )}
                            </td>
                        ))}
                    </tr>
                ))}
                <tr className="sr-only" role="status" aria-live="polite">
                    <td colSpan={columns}>
                        <span>{label}</span>
                    </td>
                </tr>
            </>
        );
    }

    return (
        <div role="status" aria-live="polite" aria-busy="true" className="p-6 space-y-4 animate-pulse">
            <span className="sr-only">{label}</span>
            {Array.from({ length: rows }).map((_, idx) => (
                <div key={`skeleton-card-${idx}`} className="flex items-center justify-between gap-4 py-2 border-b border-slate-100 last:border-0">
                    <div className="space-y-2 flex-1">
                        <div className="h-4 w-48 rounded bg-slate-100" />
                        <div className="h-3 w-32 rounded bg-slate-100/80" />
                    </div>
                    <div className="h-6 w-20 rounded-full bg-slate-100" />
                </div>
            ))}
        </div>
    );
};

export default TableSkeleton;
