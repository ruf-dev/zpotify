import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { act, cleanup, renderHook, waitFor } from '@testing-library/react';

import type { IPlaylistService } from '@/shared/api/PlaylistService.ts';
import type { Toaster } from '@/shared/lib/toaster/ToasterZ.ts';
import { usePlaylistListRefresh } from '@/entities/playlist/usePlaylistListRefresh.ts';
import { useSaveButtonWidget } from '@/widgets/PlaylistScreen/widgets/PlaylistControls/Widget/SaveButtonWidget/useSaveButtonWidget.ts';

const followedUuids = new Set<string>();
let isNetworkDown = false;

function failIfNetworkDown(): Promise<void> {
    return isNetworkDown ? Promise.reject(new Error('network down')) : Promise.resolve();
}

vi.mock('@/shared/api/PlaylistService.ts', () => ({
    playlistService: {
        FollowPlaylist: (uuid: string) =>
            failIfNetworkDown().then(() => {
                followedUuids.add(uuid);
            }),
        UnfollowPlaylist: (uuid: string) =>
            failIfNetworkDown().then(() => {
                followedUuids.delete(uuid);
            }),
    } as Partial<IPlaylistService> as IPlaylistService,
}));

const toasterCatchMock = vi.fn();
vi.mock('@/shared/lib/toaster/ToasterZ.ts', () => ({
    useToaster: () => ({ catch: toasterCatchMock }) as Partial<Toaster> as Toaster,
}));

function renderSaveButton(isSaved: boolean) {
    return renderHook(() => useSaveButtonWidget({ uuid: 'album-1', isSaved }));
}

describe('useSaveButtonWidget', () => {
    beforeEach(() => {
        followedUuids.clear();
        isNetworkDown = false;
        usePlaylistListRefresh.setState({ version: 0 });
    });

    afterEach(() => {
        cleanup();
        vi.clearAllMocks();
    });

    it('refreshes the playlist list after a successful follow', async () => {
        const { result } = renderSaveButton(false);

        act(() => result.current.handleToggleSave());

        await waitFor(() => expect(usePlaylistListRefresh.getState().version).toBe(1));
        expect(followedUuids.has('album-1')).toBe(true);
        expect(result.current.saved).toBe(true);
    });

    it('refreshes the playlist list after a successful unfollow', async () => {
        followedUuids.add('album-1');
        const { result } = renderSaveButton(true);

        act(() => result.current.handleToggleSave());

        await waitFor(() => expect(usePlaylistListRefresh.getState().version).toBe(1));
        expect(followedUuids.has('album-1')).toBe(false);
        expect(result.current.saved).toBe(false);
    });

    it('rolls back saved and does not refresh when the request fails', async () => {
        isNetworkDown = true;
        followedUuids.add('album-1');
        const { result } = renderSaveButton(true);

        act(() => result.current.handleToggleSave());

        await waitFor(() => expect(toasterCatchMock).toHaveBeenCalledTimes(1));
        expect(result.current.saved).toBe(true);
        expect(usePlaylistListRefresh.getState().version).toBe(0);
        expect(followedUuids.has('album-1')).toBe(true);
    });
});
