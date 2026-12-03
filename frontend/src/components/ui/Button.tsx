import React, { useState } from 'react';
import { Loader2 } from 'lucide-react';

export type ButtonVariant = 'primary' | 'secondary' | 'danger' | 'outline';

export interface ButtonProps extends React.ButtonHTMLAttributes<HTMLButtonElement> {
    loading?: boolean;
    variant?: ButtonVariant;
}

const VARIANT_STYLES: Record<ButtonVariant, string> = {
    primary: 'bg-[#0F766E] hover:bg-[#115E59] text-white shadow-sm focus:ring-[#0F766E]',
    secondary: 'bg-slate-100 hover:bg-slate-200 text-slate-800 border border-slate-200 focus:ring-slate-400',
    danger: 'bg-[#DC2626] hover:bg-[#B91C1C] text-white shadow-sm focus:ring-[#DC2626]',
    outline: 'bg-white border border-slate-200 hover:bg-slate-50 text-slate-700 focus:ring-[#0F766E]',
};

/**
 * Reusable Swiss Ceramic Button component with async debouncing and loading indicator.
 */
export const Button: React.FC<ButtonProps> = ({
    children,
    onClick,
    loading: externalLoading,
    disabled,
    type = 'button',
    className = '',
    variant = 'primary',
    ...props
}) => {
    const [internalLoading, setInternalLoading] = useState(false);
    const isLoading = Boolean(externalLoading || internalLoading);

    const handleClick = async (e: React.MouseEvent<HTMLButtonElement>) => {
        if (isLoading || disabled) {
            e.preventDefault();
            return;
        }

        if (onClick) {
            const result = onClick(e) as unknown;
            if (result && typeof (result as Promise<unknown>).then === 'function') {
                setInternalLoading(true);
                try {
                    await (result as Promise<unknown>);
                } finally {
                    setInternalLoading(false);
                }
            }
        }
    };

    return (
        <button
            type={type}
            disabled={disabled || isLoading}
            onClick={handleClick}
            className={`inline-flex items-center justify-center font-semibold px-4 py-2 rounded-xl transition-colors focus:outline-none focus:ring-2 focus:ring-offset-2 disabled:opacity-50 disabled:cursor-not-allowed ${VARIANT_STYLES[variant]} ${className}`}
            {...props}
        >
            {isLoading && <Loader2 className="w-4 h-4 mr-2 animate-spin" aria-hidden="true" />}
            {children}
        </button>
    );
};

export default Button;
