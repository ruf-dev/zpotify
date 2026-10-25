import React, { useEffect, type DragEvent, type MouseEvent } from 'react';

import cls from '@/pages/dialog/components/DialogLayer/DialogLayer.module.css';
import { useDialog } from '@/app/hooks/Dialog.tsx';
import { useBackGuard } from '@/shared/lib/useBackGuard';

interface Props {
    children: React.JSX.Element[];
    isTop: boolean;
}

export default function DialogLayer({ children, isTop }: Props) {
    const { CloseDialog } = useDialog();

    useBackGuard(true, CloseDialog);

    useEffect(() => {
        if (!isTop) return undefined;

        function handleKeyDown(e: KeyboardEvent) {
            if (e.key === 'Escape') {
                CloseDialog();
            }
        }

        window.addEventListener('keydown', handleKeyDown);
        return () => window.removeEventListener('keydown', handleKeyDown);
    }, [isTop, CloseDialog]);

    function handleMouseDown(e: MouseEvent<HTMLDivElement>) {
        if (isTop && e.target === e.currentTarget) CloseDialog();
    }

    function handleDragOver(e: DragEvent<HTMLDivElement>) {
        e.preventDefault();
    }

    function handleDrop(e: DragEvent<HTMLDivElement>) {
        e.preventDefault();
    }

    return (
        <div
            className={cls.DialogLayerContainer}
            onMouseDown={handleMouseDown}
            onDragOver={handleDragOver}
            onDrop={handleDrop}
        >
            {children.map((v, idx) => {
                return <React.Fragment key={idx}>{v}</React.Fragment>;
            })}
        </div>
    );
}
