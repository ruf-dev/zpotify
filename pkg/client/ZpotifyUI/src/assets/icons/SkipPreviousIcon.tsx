// Icon geometry from lucide v1.34.0 (ISC license) — IconNode tuples rendered into React SVG elements.
import { createElement } from 'react';
import { SkipBack } from 'lucide';

interface SkipPreviousIconProps {
    className?: string;
}

export function SkipPreviousIcon({ className }: SkipPreviousIconProps) {
    return (
        <svg
            className={className}
            width="14"
            height="14"
            viewBox="0 0 24 24"
            fill="currentColor"
            stroke="currentColor"
            strokeWidth={2}
            strokeLinecap="round"
            strokeLinejoin="round"
        >
            {SkipBack.map(([tag, attrs], index) => createElement(tag, { ...attrs, key: index }))}
        </svg>
    );
}
