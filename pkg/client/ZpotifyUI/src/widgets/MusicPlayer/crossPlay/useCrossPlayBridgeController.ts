import { useEffect } from 'react';

import useUser from '@/entities/user/useUser.ts';
import { crossPlayBridge } from '@/widgets/MusicPlayer/crossPlay/crossPlayBridgeInstance.ts';

export function useCrossPlayBridgeController(): void {
    const authStatus = useUser((state) => state.authStatus);
    const username = useUser((state) => state.userData?.username);
    const account = authStatus === 'authenticated' ? (username ?? null) : null;

    useEffect(() => {
        crossPlayBridge.setAccount(account);
        return () => {
            crossPlayBridge.setAccount(null);
        };
    }, [account]);
}
