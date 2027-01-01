// Icon geometry from lucide v1.34.0 (ISC license) — IconNode tuples rendered into React SVG elements.
import { createElement } from 'react';
import { MonitorSpeaker } from 'lucide';

interface DevicesIconProps {
    className?: string;
}

export function DevicesIcon({ className }: DevicesIconProps) {
    return (
        <svg
            className={className}
            width="18"
            height="18"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth={2}
            strokeLinecap="round"
            strokeLinejoin="round"
        >
            {MonitorSpeaker.map(([tag, attrs], index) => createElement(tag, { ...attrs, key: index }))}
        </svg>
    );
}
