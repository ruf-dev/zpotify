import { Button } from '@vervstack/chures';

import { useDialog } from '@/app/hooks/Dialog.tsx';
import { useCrossPlayStore } from '@/shared/model/crossPlayStore.ts';
import { DevicesIcon } from '@/assets/icons/DevicesIcon.tsx';
import DevicesDialog from '@/dialogs/Devices/DevicesDialog.tsx';
import cls from '@/pages/segments/PlayerBarSegment/components/DevicesButton/DevicesButton.module.css';

export default function DevicesButton() {
    const capabilitiesEnabled = useCrossPlayStore((state) => state.capabilitiesEnabled);
    const OpenDialog = useDialog((state) => state.OpenDialog);

    function handleOpenDevices(event: React.MouseEvent<HTMLButtonElement>) {
        event.stopPropagation();
        OpenDialog(<DevicesDialog />);
    }

    if (!capabilitiesEnabled) return null;

    return (
        <Button
            variant="unstyled"
            className={cls.DevicesButton}
            aria-label="Devices"
            data-tooltip-id="root-tooltip"
            data-tooltip-content="Devices"
            onClick={handleOpenDevices}
        >
            <DevicesIcon className={cls.DevicesIcon} />
        </Button>
    );
}
