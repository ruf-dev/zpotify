import { Button, ModalClose } from '@vervstack/chures';
import cn from 'classnames';

import { useDialog } from '@/app/hooks/Dialog.tsx';
import DeviceStreamRow from '@/dialogs/Devices/components/DeviceStreamRow/DeviceStreamRow.tsx';
import { useDevicesDialog } from '@/dialogs/Devices/useDevicesDialog.ts';
import cls from '@/dialogs/Devices/DevicesDialog.module.css';

export default function DevicesDialog() {
    const CloseDialog = useDialog((state) => state.CloseDialog);
    const dialog = useDevicesDialog();

    return (
        <div className={cls.DevicesDialogContainer} role="dialog" aria-label="Devices">
            <div className={cls.HeaderRow}>
                <h2 className={cls.Title}>Devices</h2>
                <div className={cls.ConnectionStatus}>
                    <span className={cn(cls.StatusDot, dialog.connected && cls.StatusDotOnline)} />
                    <span className={cls.ConnectionText}>{dialog.connected ? 'Live' : 'Connecting'}</span>
                </div>
                <ModalClose className={cls.CloseButton} onClick={CloseDialog} />
            </div>

            {dialog.errorMessage && (
                <div className={cls.ErrorBanner} role="alert">
                    <span className={cls.ErrorText}>{dialog.errorMessage}</span>
                    <Button variant="unstyled" className={cls.DismissButton} onClick={dialog.dismissError}>
                        Dismiss
                    </Button>
                </div>
            )}

            <div className={cls.ListWrapper}>
                {dialog.rows.length === 0 && (
                    <div className={cls.EmptyState}>
                        <p className={cls.EmptyTitle}>No active devices</p>
                        <p className={cls.EmptyHint}>Start playing music on another device to see it here.</p>
                    </div>
                )}

                {dialog.rows.map((row) => (
                    <DeviceStreamRow key={row.key} row={row} actions={dialog.actions} />
                ))}
            </div>
        </div>
    );
}
