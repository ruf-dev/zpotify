import { describe, expect, it } from 'vitest';

import { CommandDeduplicator, isCommandEligible, timestampToMs } from '@/shared/lib/crossPlay/crossPlayCommand.ts';
import type { PlaybackCommand } from '@/app/api/zpotify';

const target = { deviceId: 'device-1', streamId: 'stream-1' };
const nowMs = 1_700_000_000_000;

function makeCommand(overrides: Partial<PlaybackCommand> = {}): PlaybackCommand {
    return {
        commandId: 'cmd-1',
        targetStreamId: 'stream-1',
        targetDeviceId: 'device-1',
        expiresAt: { seconds: String(nowMs / 1000 + 20), nanos: 0 },
        ...overrides,
    } as PlaybackCommand;
}

describe('crossPlayCommand eligibility', () => {
    it('accepts a non-expired command targeted to this stream/device', () => {
        expect(isCommandEligible(makeCommand(), target, nowMs)).toBe(true);
    });

    it('rejects commands for another stream or device', () => {
        expect(isCommandEligible(makeCommand({ targetStreamId: 'stream-other' }), target, nowMs)).toBe(false);
        expect(isCommandEligible(makeCommand({ targetDeviceId: 'device-other' }), target, nowMs)).toBe(false);
    });

    it('requires at least one target identifier and a non-empty commandId', () => {
        expect(
            isCommandEligible(makeCommand({ targetStreamId: undefined, targetDeviceId: undefined }), target, nowMs),
        ).toBe(false);
        expect(isCommandEligible(makeCommand({ commandId: '' }), target, nowMs)).toBe(false);
    });

    it('rejects expired or unparseable expiries', () => {
        expect(
            isCommandEligible(
                makeCommand({ expiresAt: { seconds: String(nowMs / 1000 - 1) } as never }),
                target,
                nowMs,
            ),
        ).toBe(false);
        expect(isCommandEligible(makeCommand({ expiresAt: 'bad-date' as never }), target, nowMs)).toBe(false);
        expect(
            isCommandEligible(makeCommand({ expiresAt: new Date(nowMs + 5000).toISOString() as never }), target, nowMs),
        ).toBe(true);
    });

    it('deduplicates command ids within a bounded 256-entry window', () => {
        const dedup = new CommandDeduplicator(256);
        expect(dedup.markSeen('cmd-a')).toBe(true);
        expect(dedup.markSeen('cmd-a')).toBe(false);

        for (let i = 0; i < 300; i += 1) {
            expect(dedup.markSeen(`cmd-${i}`)).toBe(true);
        }
        expect(dedup.has('cmd-a')).toBe(false);
        expect(dedup.markSeen('cmd-a')).toBe(true);
        expect(dedup.has('cmd-299')).toBe(true);
        expect(dedup.markSeen('cmd-299')).toBe(false);
    });

    it('converts Timestamp shapes safely to milliseconds', () => {
        expect(timestampToMs({ seconds: '1700000000', nanos: 500_000_000 })).toBe(1_700_000_000_500);
        expect(timestampToMs('2023-11-14T22:13:20Z')).toBe(1_700_000_000_000);
        expect(timestampToMs('not-a-date')).toBeNull();
        expect(timestampToMs(undefined)).toBeNull();
    });
});
