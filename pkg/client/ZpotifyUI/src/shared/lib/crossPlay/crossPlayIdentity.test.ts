import { describe, expect, it } from 'vitest';

import {
    getCrossPlayDeviceId,
    getCrossPlayDeviceName,
    getCrossPlayStreamId,
    nextClientSeq,
} from '@/shared/lib/crossPlay/crossPlayIdentity.ts';

function makeMemoryStorage(initial: Map<string, string> = new Map()): {
    storage: Storage;
    data: Map<string, string>;
} {
    const data = new Map(initial);
    const storage: Storage = {
        get length() {
            return data.size;
        },
        clear: () => data.clear(),
        getItem: (key: string) => data.get(key) ?? null,
        key: (index: number) => Array.from(data.keys())[index] ?? null,
        removeItem: (key: string) => {
            data.delete(key);
        },
        setItem: (key: string, value: string) => {
            data.set(key, value);
        },
    };
    return { storage, data };
}

describe('crossPlayIdentity', () => {
    it('persists stable deviceId and streamId across reloads', () => {
        const first = makeMemoryStorage();
        const deviceId = getCrossPlayDeviceId(first.storage);
        const streamId = getCrossPlayStreamId(first.storage);

        const second = makeMemoryStorage(first.data);
        expect(getCrossPlayDeviceId(second.storage)).toBe(deviceId);
        expect(getCrossPlayStreamId(second.storage)).toBe(streamId);
        expect(deviceId).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/);
    });

    it('keeps clientSeq monotonic across simulated reloads and writes before returning', () => {
        const first = makeMemoryStorage();
        expect(nextClientSeq(first.storage)).toBe('1');
        expect(first.data.get('zpotify-crossplay-client-seq-v1')).toBe('1');
        expect(nextClientSeq(first.storage)).toBe('2');

        const second = makeMemoryStorage(first.data);
        expect(nextClientSeq(second.storage)).toBe('3');
        expect(nextClientSeq(second.storage)).toBe('4');
        expect(second.data.get('zpotify-crossplay-client-seq-v1')).toBe('4');
    });

    it('recovers from a corrupt persisted counter', () => {
        const broken = makeMemoryStorage(new Map([['zpotify-crossplay-client-seq-v1', 'not-a-number']]));
        expect(nextClientSeq(broken.storage)).toBe('1');
        expect(nextClientSeq(broken.storage)).toBe('2');
    });

    it('builds a bounded human-readable browser device name', () => {
        const nav = {
            userAgent:
                'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 Chrome/120.0.0.0 Safari/537.36',
            platform: 'MacIntel',
        } as Navigator;
        expect(getCrossPlayDeviceName(nav)).toBe('Chrome on MacIntel');
    });
});
