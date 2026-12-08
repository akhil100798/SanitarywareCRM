import { useId } from 'react';

/**
 * Vector monogram matching the PravahDesk SVG Brand Kit.
 */
export const PravahDeskLogo = ({ size = 40, badge = true, className = '' }) => {
    const uid = useId().replace(/:/g, '');
    const bgId = `pd-bg-${uid}`;
    const pId = `pd-p-${uid}`;
    const dId = `pd-d-${uid}`;

    return (
        <svg
            xmlns="http://www.w3.org/2000/svg"
            viewBox="0 0 120 120"
            width={size}
            height={size}
            role="img"
            aria-label="PravahDesk Logo"
            className={className}
        >
            <defs>
                <linearGradient id={bgId} x1="0%" y1="0%" x2="100%" y2="100%">
                    <stop offset="0%" stopColor="#1E293B" />
                    <stop offset="100%" stopColor="#0F172A" />
                </linearGradient>
                <linearGradient id={pId} x1="20%" y1="15%" x2="85%" y2="85%">
                    <stop offset="0%" stopColor="#0D9488" />
                    <stop offset="100%" stopColor="#2DD4BF" />
                </linearGradient>
                <linearGradient id={dId} x1="85%" y1="15%" x2="15%" y2="85%">
                    <stop offset="0%" stopColor="#2DD4BF" />
                    <stop offset="55%" stopColor="#0D9488" />
                    <stop offset="100%" stopColor="#0F766E" />
                </linearGradient>
            </defs>
            {badge ? <rect width="120" height="120" rx="26" fill={`url(#${bgId})`} /> : null}
            <g transform={badge ? 'translate(6, 6) scale(0.9)' : undefined}>
                <path
                    d="M 26.00 90.00 L 26.00 53.00 A 21.00 21.00 0 1 1 68.00 53.00 A 21.00 21.00 0 1 1 26.00 53.00"
                    fill="none"
                    stroke={`url(#${pId})`}
                    strokeWidth="11.5"
                    strokeLinecap="round"
                    strokeLinejoin="round"
                />
                <path
                    d="M 94.00 30.00 L 94.00 67.00 A 21.00 21.00 0 1 1 52.00 67.00 A 21.00 21.00 0 1 1 94.00 67.00"
                    fill="none"
                    stroke={`url(#${dId})`}
                    strokeWidth="11.5"
                    strokeLinecap="round"
                    strokeLinejoin="round"
                />
                <path
                    d="M 59.79 83.33 A 21.00 21.00 0 0 1 52.92 60.87"
                    fill="none"
                    stroke={`url(#${dId})`}
                    strokeWidth="11.5"
                    strokeLinecap="butt"
                />
                <path
                    d="M 60.21 36.67 A 21.00 21.00 0 0 1 67.08 59.13"
                    fill="none"
                    stroke={`url(#${pId})`}
                    strokeWidth="11.5"
                    strokeLinecap="butt"
                />
            </g>
        </svg>
    );
};

export default PravahDeskLogo;
