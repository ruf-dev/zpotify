import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { PlaybackClientType, PlaybackCommandType } from '@/processes/crossPlayPlayback.ts';
import type {
    PlaybackStream,
    ReportPlaybackStateRequest,
    WatchPlaybackResponse,
} from '@/processes/crossPlayPlayback.ts';
import type { NotifyStreamEntityArrival } from '@/app/api/zpotify';
import { CrossPlayBridge, CrossPlayBridgeApi } from '@/shared/lib/crossPlay/CrossPlayBridge.ts';
import { buildPlaybackQueue, LocalPlaybackSnapshot } from '@/shared/lib/crossPlay/crossPlayReport.ts';
import { useCrossPlayStore } from '@/shared/model/crossPlayStore.ts';
import { CrossPlayPlayerAdapter } from '@/processes/crossPlayCommands.ts';

function makePlayer(): CrossPlayPlayerAdapter {
    return {
        resume: vi.fn(),
        pause: vi.fn(),
        playNext: vi.fn(),
        playPrev: vi.fn(),
        seekMs: vi.fn(),
        playQueue: vi.fn(),
    };
}

function makeSnapshot(overrides: Partial<LocalPlaybackSnapshot> = {}): LocalPlaybackSnapshot {
    return {
        trackPath: 'music/101.mp3',
        fileId: '101',
        songId: '1001',
        positionMs: 1500,
        isPlaying: true,
        queue: [{ fileId: '101', songId: '1001' }, { fileId: '0' }, { fileId: '102', songId: '1002' }],
        queueIndex: 2,
        queueSourceId: 'playlist-1',
        queueSourceType: 'PLAYBACK_SOURCE_TYPE_PLAYLIST',
        ...overrides,
    };
}

interface FakeHarness {
    api: CrossPlayBridgeApi & {
        getPlaybackCapabilities: ReturnType<typeof vi.fn>;
        reportPlaybackState: ReturnType<typeof vi.fn>;
        watchPlayback: ReturnType<typeof vi.fn>;
        closePlaybackStream: ReturnType<typeof vi.fn>;
    };
    reports: ReportPlaybackStateRequest[];
    notifiers: NotifyStreamEntityArrival<WatchPlaybackResponse>[];
    signals: (AbortSignal | undefined)[];
}

function makeApi(enabled = true): FakeHarness {
    const reports: ReportPlaybackStateRequest[] = [];
    const notifiers: NotifyStreamEntityArrival<WatchPlaybackResponse>[] = [];
    const signals: (AbortSignal | undefined)[] = [];

    const api: FakeHarness['api'] = {
        getPlaybackCapabilities: vi.fn().mockResolvedValue({ enabled }),
        reportPlaybackState: vi.fn().mockImplementation((req: ReportPlaybackStateRequest) => {
            reports.push(req);
            return Promise.resolve({ accepted: true });
        }),
        watchPlayback: vi
            .fn()
            .mockImplementation(
                (_req: unknown, notifier: NotifyStreamEntityArrival<WatchPlaybackResponse>, signal?: AbortSignal) => {
                    notifiers.push(notifier);
                    signals.push(signal);
                    return new Promise<void>((resolve) => {
                        if (!signal) return;
                        if (signal.aborted) {
                            resolve();
                            return;
                        }
                        signal.addEventListener('abort', () => resolve(), { once: true });
                    });
                },
            ),
        closePlaybackStream: vi.fn().mockResolvedValue({}),
    };
    return { api, reports, notifiers, signals };
}

function baseOptions(harness: FakeHarness, player: CrossPlayPlayerAdapter, snapshot: LocalPlaybackSnapshot) {
    return {
        player,
        api: harness.api,
        getSnapshot: () => snapshot,
        subscribe: vi.fn().mockReturnValue(vi.fn()),
        storage: window.localStorage,
        deviceName: 'Chrome on TestOS',
    };
}

describe('CrossPlayBridge', () => {
    beforeEach(() => {
        vi.useFakeTimers();
        window.localStorage.clear();
        useCrossPlayStore.getState().resetSession();
        useCrossPlayStore.getState().setDeviceId('');
    });

    afterEach(() => {
        vi.useRealTimers();
    });

    it('builds report queue with filtered positive fileIds and valid currentIndex', () => {
        const queue = buildPlaybackQueue(makeSnapshot());
        expect(queue.tracks).toEqual([
            { fileId: '101', songId: '1001' },
            { fileId: '102', songId: '1002' },
        ]);
        expect(queue.currentIndex).toBe(1);

        const fallbackIndex = buildPlaybackQueue(makeSnapshot({ queueIndex: 1 })).currentIndex;
        expect(fallbackIndex).toBe(0);

        const emptyQueue = buildPlaybackQueue(makeSnapshot({ queue: [], queueIndex: 3 }));
        expect(emptyQueue).toMatchObject({ tracks: [], currentIndex: 0 });
    });

    it('does not start workers when cross-play capabilities are disabled', async () => {
        const harness = makeApi(false);
        const player = makePlayer();
        const bridge = new CrossPlayBridge(baseOptions(harness, player, makeSnapshot()));

        bridge.setAccount('user-a');
        await vi.advanceTimersByTimeAsync(6000);

        expect(useCrossPlayStore.getState().capabilitiesEnabled).toBe(false);
        expect(harness.api.reportPlaybackState).not.toHaveBeenCalled();
        expect(harness.api.watchPlayback).not.toHaveBeenCalled();
        bridge.reset();
    });
});

describe('CrossPlayBridge commands and session teardown', () => {
    beforeEach(() => {
        vi.useFakeTimers();
        window.localStorage.clear();
        useCrossPlayStore.getState().resetSession();
        useCrossPlayStore.getState().setDeviceId('');
    });

    afterEach(() => {
        vi.useRealTimers();
    });

    it('reports monotonic clientSeq, watches commands without auto-applying snapshots, and closes on stop', async () => {
        const harness = makeApi(true);
        const player = makePlayer();
        const bridge = new CrossPlayBridge(baseOptions(harness, player, makeSnapshot()));

        bridge.setAccount('user-a');
        await vi.advanceTimersByTimeAsync(0);

        expect(useCrossPlayStore.getState().capabilitiesEnabled).toBe(true);
        expect(harness.reports).toHaveLength(1);
        expect(harness.reports[0]).toMatchObject({
            fileId: '101',
            songId: '1001',
            positionMs: '1500',
            isPlaying: true,
            clientType: PlaybackClientType.PLAYBACK_CLIENT_TYPE_WEB,
            clientSeq: '1',
            lastAppliedCommandId: '',
            deviceName: 'Chrome on TestOS',
        });
        expect(harness.api.watchPlayback).toHaveBeenCalledTimes(1);

        await vi.advanceTimersByTimeAsync(5000);
        expect(harness.reports.length).toBeGreaterThanOrEqual(2);
        const lastBeforeCommandSeq = Number(harness.reports[harness.reports.length - 1].clientSeq);
        expect(lastBeforeCommandSeq).toBeGreaterThan(1);

        const remoteStream: PlaybackStream = { streamId: 'other-stream', deviceId: 'other-device' };
        harness.notifiers[0]({ snapshot: { streams: [remoteStream] } });
        expect(useCrossPlayStore.getState().streams).toEqual([remoteStream]);
        expect(useCrossPlayStore.getState().connected).toBe(true);
        expect(player.resume).not.toHaveBeenCalled();
        expect(player.pause).not.toHaveBeenCalled();
        expect(player.seekMs).not.toHaveBeenCalled();

        const streamId = harness.reports[0].streamId ?? '';
        const deviceId = harness.reports[0].deviceId ?? '';
        const command: WatchPlaybackResponse = {
            command: {
                commandId: 'cmd-pause-1',
                targetStreamId: streamId,
                targetDeviceId: deviceId,
                type: PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PAUSE,
                expiresAt: { seconds: String(Math.floor(Date.now() / 1000) + 20), nanos: 0 } as never,
            },
        };
        harness.notifiers[0](command);
        await vi.advanceTimersByTimeAsync(20);
        harness.notifiers[0](command);
        await vi.advanceTimersByTimeAsync(20);

        expect(player.pause).toHaveBeenCalledTimes(1);
        expect(harness.reports[harness.reports.length - 1].lastAppliedCommandId).toBe('cmd-pause-1');

        bridge.setAccount(null);
        expect(harness.signals[0]?.aborted).toBe(true);
        expect(useCrossPlayStore.getState().streams).toEqual([]);
        expect(useCrossPlayStore.getState().capabilitiesEnabled).toBe(false);
        expect(harness.api.closePlaybackStream).toHaveBeenCalledTimes(1);
        expect(harness.api.closePlaybackStream).toHaveBeenCalledWith({ streamId, deviceId });

        const reportCountAtStop = harness.reports.length;
        harness.notifiers[0]({ snapshot: { streams: [] } });
        await vi.advanceTimersByTimeAsync(20000);
        expect(harness.reports).toHaveLength(reportCountAtStop);
        expect(harness.api.watchPlayback).toHaveBeenCalledTimes(1);

        const secondHarness = makeApi(true);
        const secondBridge = new CrossPlayBridge(baseOptions(secondHarness, player, makeSnapshot()));
        secondBridge.setAccount('user-a');
        await vi.advanceTimersByTimeAsync(0);
        expect(Number(secondHarness.reports[0].clientSeq)).toBeGreaterThan(lastBeforeCommandSeq);
        secondBridge.reset();
    });

    it('skips reporting without positive fileId and ignores stale sockets after account switch', async () => {
        const harness = makeApi(true);
        const player = makePlayer();
        const snapshot = makeSnapshot({ fileId: undefined, trackPath: null });
        const bridge = new CrossPlayBridge(baseOptions(harness, player, snapshot));

        bridge.setAccount('user-a');
        await vi.advanceTimersByTimeAsync(0);
        expect(harness.api.watchPlayback).toHaveBeenCalledTimes(1);
        expect(harness.reports).toHaveLength(0);

        const oldNotifier = harness.notifiers[0];
        oldNotifier({ snapshot: { streams: [{ streamId: 'old-1' }] } });
        expect(useCrossPlayStore.getState().streams).toHaveLength(1);

        bridge.setAccount('user-b');
        await vi.advanceTimersByTimeAsync(0);
        expect(harness.signals[0]?.aborted).toBe(true);
        expect(useCrossPlayStore.getState().streams).toEqual([]);
        expect(harness.api.watchPlayback).toHaveBeenCalledTimes(2);

        oldNotifier({ snapshot: { streams: [{ streamId: 'stale-after-switch' }] } });
        expect(useCrossPlayStore.getState().streams).toEqual([]);
        bridge.reset();
    });
});
