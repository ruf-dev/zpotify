import { beforeEach, describe, expect, it } from 'vitest';

import {
    removeStreamFromList,
    sortStreamsForUi,
    upsertStreamInList,
    useCrossPlayStore,
} from '@/shared/model/crossPlayStore.ts';
import type { PlaybackStream } from '@/app/api/zpotify';

function stream(overrides: Partial<PlaybackStream>): PlaybackStream {
    return {
        streamId: 's1',
        deviceId: 'd1',
        isOnline: true,
        updatedAt: { seconds: '100', nanos: 0 } as never,
        ...overrides,
    } as PlaybackStream;
}

describe('crossPlayStore stream reducers', () => {
    beforeEach(() => {
        useCrossPlayStore.setState({ capabilitiesEnabled: false, connected: false, streams: [], deviceId: '' });
    });

    it('upserts replacing by streamId without duplicates and removes by streamId', () => {
        const initial = [stream({ streamId: 'a', positionMs: '10' }), stream({ streamId: 'b' })];
        const replaced = upsertStreamInList(initial, stream({ streamId: 'a', positionMs: '99' }));
        expect(replaced).toHaveLength(2);
        expect(replaced.find((s) => s.streamId === 'a')?.positionMs).toBe('99');

        const inserted = upsertStreamInList(replaced, stream({ streamId: 'c' }));
        expect(inserted.map((s) => s.streamId)).toEqual(['a', 'b', 'c']);
        expect(removeStreamFromList(inserted, 'b').map((s) => s.streamId)).toEqual(['a', 'c']);
        expect(removeStreamFromList(inserted, undefined)).toHaveLength(3);
    });

    it('sorts local stream first, then online before offline, then newest first', () => {
        const local = stream({ streamId: 'local', deviceId: 'me', isOnline: false });
        const onlineOld = stream({
            streamId: 'online-old',
            deviceId: 'd2',
            isOnline: true,
            updatedAt: { seconds: '100' } as never,
        });
        const onlineNew = stream({
            streamId: 'online-new',
            deviceId: 'd3',
            isOnline: true,
            updatedAt: { seconds: '200' } as never,
        });
        const offlineOther = stream({ streamId: 'offline', deviceId: 'd4', isOnline: false });

        const sorted = sortStreamsForUi([offlineOther, onlineOld, local, onlineNew], 'me');
        expect(sorted.map((s) => s.streamId)).toEqual(['local', 'online-new', 'online-old', 'offline']);
    });

    it('applies snapshot, upsert and removal through the Zustand store', () => {
        const store = useCrossPlayStore.getState();
        store.applySnapshot([stream({ streamId: 'a' })]);
        store.upsertStream(stream({ streamId: 'b', deviceName: 'Phone' }));
        expect(useCrossPlayStore.getState().streams.map((s) => s.streamId)).toEqual(['a', 'b']);

        useCrossPlayStore.getState().removeStream('a');
        expect(useCrossPlayStore.getState().streams.map((s) => s.streamId)).toEqual(['b']);

        useCrossPlayStore.getState().setConnected(true);
        useCrossPlayStore.getState().setCapabilitiesEnabled(true);
        useCrossPlayStore.getState().resetSession();
        const reset = useCrossPlayStore.getState();
        expect(reset.streams).toEqual([]);
        expect(reset.connected).toBe(false);
        expect(reset.capabilitiesEnabled).toBe(false);
    });
});
