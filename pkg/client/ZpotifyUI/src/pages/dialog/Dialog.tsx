import { useDialog } from '@/app/hooks/Dialog.tsx';
import DialogLayer from '@/pages/dialog/components/DialogLayer/DialogLayer.tsx';

export default function Dialog() {
    const { layers } = useDialog();

    return (
        <>
            {layers.map((children, idx) => (
                <DialogLayer key={idx} isTop={idx === layers.length - 1}>
                    {children}
                </DialogLayer>
            ))}
        </>
    );
}
