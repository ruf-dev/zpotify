import { describe, expect, it } from 'vitest';

import { PlaybackClientType } from '@/processes/playbackHistory.ts';
import { deviceKey, deviceOptions, formatTimestamp, historyRows } from '@/pages/history/historyHelpers.ts';

const web = PlaybackClientType.PLAYBACK_CLIENT_TYPE_WEB;
const android = PlaybackClientType.PLAYBACK_CLIENT_TYPE_ANDROID;

describe('history helpers', () => {
    it('groups and inserts dividers by composite (reporterId, clientType) identity', () => {
        const items = [
            { reporterId: 'a', clientType: web },
            { reporterId: 'a', clientType: web },
            { reporterId: 'a', clientType: android },
            { reporterId: 'b', clientType: android },
        ];
        expect(deviceKey(items[0])).not.toBe(deviceKey(items[2]));
        expect(historyRows(items, '').map((row) => row.divider)).toEqual([true, false, true, true]);

        const webRows = historyRows(items, deviceKey(items[0]));
        expect(webRows).toHaveLength(2);
        expect(webRows.every((row) => !row.divider)).toBe(true);
        expect(webRows.every((row) => row.item.clientType === web)).toBe(true);

        const androidARows = historyRows(items, deviceKey(items[2]));
        expect(androidARows).toHaveLength(1);
        expect(androidARows[0].item.clientType).toBe(android);
    });

    it('builds unique device options keyed by reporterId and clientType', () => {
        const options = deviceOptions([
            { reporterId: '12345678-aaaa', clientType: web },
            { reporterId: '12345678-aaaa', clientType: web },
            { reporterId: '12345678-aaaa', clientType: android },
            { clientType: web },
        ]);
        expect(options).toHaveLength(2);
        expect(options.map((o) => o.label).sort()).toEqual(['Android · 12345678', 'Web · 12345678']);
        expect(new Set(options.map((o) => o.key)).size).toBe(2);
    });

    it('formats valid timestamps and handles empty or invalid values', () => {
        expect(formatTimestamp({ seconds: '1700000000', nanos: 0 })).toBe(new Date(1700000000000).toLocaleString());
        expect(formatTimestamp('2023-11-14T22:13:20Z')).toBe(new Date(1700000000000).toLocaleString());
        expect(formatTimestamp({ seconds: 'bad' })).toBe('');
        expect(formatTimestamp(undefined)).toBe('');
        expect(formatTimestamp('bad')).toBe('');
    });
});
