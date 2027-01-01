import { Outlet, useNavigate } from 'react-router-dom';
import cn from 'classnames';
import { useEffect } from 'react';

import { useDialog } from '@/app/hooks/Dialog.tsx';
import ClipboardMagnetPromptDialog from '@/dialogs/ClipboardMagnetPrompt/ClipboardMagnetPromptDialog.tsx';
import { useClipboardMagnetDetector, type DetectedMagnet } from '@/features/upload/useClipboardMagnetDetector.ts';
import cls from '@/app/layouts/MainLayout.module.css';
import useUser from '@/entities/user/useUser.ts';
import { Path } from '@/app/routing/paths.ts';
import HeaderPart from '@/widgets/Header/HeaderPart.tsx';
import MusicPlayerWithLogo from '@/widgets/MusicPlayer/MusicPlayerWithLogo.tsx';
import useAudioPlayer from '@/widgets/MusicPlayer/usePlayer.ts';
import { useUISettings } from '@/entities/ui-settings/useUISettings.ts';
import { useSidebarUI } from '@/shared/model/sidebarUIStore.ts';
import SidebarSegment from '@/pages/segments/SidebarSegment/SidebarSegment.tsx';
import PlayerBarSegment from '@/pages/segments/PlayerBarSegment/PlayerBarSegment.tsx';
import MobileNavSegment from '@/pages/segments/MobileNavSegment/MobileNavSegment.tsx';
import MobilePlayerSegment from '@/pages/segments/MobilePlayerSegment/MobilePlayerSegment.tsx';
import { useCrossPlayBridgeController } from '@/widgets/MusicPlayer/crossPlay/useCrossPlayBridgeController.ts';

export default function MainLayout() {
    const authStatus = useUser((state) => state.authStatus);
    const navigate = useNavigate();
    const showSidebar = useUISettings((state) => state.showSidebar);
    const showPlayerBar = useUISettings((state) => state.showPlayerBar);
    const isSidebarCollapsed = useSidebarUI((state) => state.isCollapsed);

    const OpenDialog = useDialog((state) => state.OpenDialog);

    function handleMagnetDetected(magnet: DetectedMagnet) {
        OpenDialog(<ClipboardMagnetPromptDialog {...magnet} />);
    }

    useClipboardMagnetDetector(handleMagnetDetected);
    useCrossPlayBridgeController();

    const audioPlayer = useAudioPlayer();
    const effectiveShowPlayerBar = showPlayerBar && audioPlayer.trackPath !== null;

    const isOfflineLibraryPath = window.location.pathname === Path.DownloadsPage;

    useEffect(() => {
        if (authStatus === 'unauthenticated' && !isOfflineLibraryPath) {
            const path = window.location.pathname;
            if (path !== Path.HomePage && path !== Path.IntiPage) {
                sessionStorage.setItem('zpotify-return-path', path);
            }
            navigate(Path.IntiPage);
        }
    }, [authStatus, isOfflineLibraryPath]);

    if (authStatus === 'unauthenticated' && !isOfflineLibraryPath) {
        return null;
    }

    return (
        <div className={cls.MainLayoutContainer}>
            <div className={cls.MainArea}>
                {showSidebar && (
                    <div className={cn(cls.SidebarSpacer, isSidebarCollapsed && cls.SidebarSpacerCollapsed)} />
                )}

                <div className={cls.CenterContent}>
                    <div className={cls.Content}>
                        <Outlet />
                    </div>
                    <div className={cls.Header}>
                        <HeaderPart />
                    </div>
                </div>

                {showSidebar && <SidebarSegment />}
            </div>

            <div className={cn(cls.PlayerBarSpacer, effectiveShowPlayerBar && cls.PlayerBarSpacerVisible)} />
            <div className={cls.MobileNavSpacer} />
            <div className={cn(cls.PlayerBar, effectiveShowPlayerBar && cls.PlayerBarVisible)}>
                <PlayerBarSegment />
            </div>

            <MobileNavSegment />
            <MobilePlayerSegment />

            {!showPlayerBar && (
                <div className={cls.Player}>
                    <MusicPlayerWithLogo audioPlayer={audioPlayer} />
                </div>
            )}
        </div>
    );
}
