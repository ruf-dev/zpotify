import { describe, expect, it, vi } from 'vitest';

import { PlaybackCommandType } from '@/processes/crossPlayPlayback.ts';
import type { PlaybackCommand, PlaybackQueue } from '@/processes/crossPlayPlayback.ts';
import { CrossPlayPlayerAdapter, executePlaybackCommand } from '@/processes/crossPlayCommands.ts';
import type { ResolvedPlaybackQueue } from '@/processes/crossPlayTracks.ts';
import { CommandDeduplicator } from '@/shared/lib/crossPlay/crossPlayCommand.ts';
import type { QueueTrack } from '@/widgets/MusicPlayer/usePlayer.ts';

const target = { deviceId: 'device-1', streamId: 'stream-1' };
const nowMs = 1_700_000_000_000;

const sampleTracks: QueueTrack[] = [
    {
        filePath: 'artist/a.mp3',
        fileId: '11',
        songId: '101',
        info: { title: 'A', artist: 'X', artists: [], cover: null },
    },
    {
        filePath: 'artist/b.mp3',
        fileId: '12',
        songId: '102',
        info: { title: 'B', artist: 'X', artists: [], cover: null },
    },
];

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

function makeCommand(overrides: Partial<PlaybackCommand>): PlaybackCommand {
    return {
        commandId: 'cmd-1',
        targetStreamId: 'stream-1',
        targetDeviceId: 'device-1',
        expiresAt: { seconds: String(nowMs / 1000 + 20), nanos: 0 } as PlaybackCommand['expiresAt'],
        ...overrides,
    } as PlaybackCommand;
}

describe('executePlaybackCommand', () => {
    it('maps transport commands to explicit adapter methods', async () => {
        const player = makePlayer();
        const deps = {
            player,
            resolveQueue: vi.fn().mockResolvedValue({ tracks: [], startIndex: 0 }),
            dedup: new CommandDeduplicator(),
            now: () => nowMs,
        };

        await executePlaybackCommand(
            makeCommand({ type: PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PLAY }),
            target,
            deps,
        );
        await executePlaybackCommand(
            makeCommand({ commandId: 'cmd-2', type: PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PAUSE }),
            target,
            deps,
        );
        await executePlaybackCommand(
            makeCommand({ commandId: 'cmd-3', type: PlaybackCommandType.PLAYBACK_COMMAND_TYPE_NEXT }),
            target,
            deps,
        );
        await executePlaybackCommand(
            makeCommand({ commandId: 'cmd-4', type: PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PREVIOUS }),
            target,
            deps,
        );
        await executePlaybackCommand(
            makeCommand({
                commandId: 'cmd-5',
                type: PlaybackCommandType.PLAYBACK_COMMAND_TYPE_SEEK,
                positionMs: '42500',
            }),
            target,
            deps,
        );

        expect(player.resume).toHaveBeenCalledTimes(1);
        expect(player.pause).toHaveBeenCalledTimes(1);
        expect(player.playNext).toHaveBeenCalledTimes(1);
        expect(player.playPrev).toHaveBeenCalledTimes(1);
        expect(player.seekMs).toHaveBeenCalledWith(42500);
    });

    it('resolves PLAY_QUEUE and starts at the adjusted index with offset', async () => {
        const player = makePlayer();
        const queue: PlaybackQueue = { currentIndex: 0 };
        const resolved: ResolvedPlaybackQueue = { tracks: sampleTracks, startIndex: 1 };
        const resolveQueue = vi.fn().mockResolvedValue(resolved);
        const deps = { player, resolveQueue, dedup: new CommandDeduplicator(), now: () => nowMs };

        const applied = await executePlaybackCommand(
            makeCommand({
                type: PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PLAY_QUEUE,
                queue,
                positionMs: '8000',
            }),
            target,
            deps,
        );

        expect(applied).toBe('cmd-1');
        expect(resolveQueue).toHaveBeenCalledWith(queue);
        expect(player.playQueue).toHaveBeenCalledWith(sampleTracks, 1, 8000);
    });

    it('uses zero offset for PLAY_QUEUE when positionMs is absent', async () => {
        const player = makePlayer();
        const deps = {
            player,
            resolveQueue: vi.fn().mockResolvedValue({ tracks: sampleTracks, startIndex: 0 }),
            dedup: new CommandDeduplicator(),
            now: () => nowMs,
        };
        await executePlaybackCommand(
            makeCommand({ type: PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PLAY_QUEUE, queue: { tracks: [] } }),
            target,
            deps,
        );
        expect(player.playQueue).toHaveBeenCalledWith(sampleTracks, 0, 0);
    });
});

describe('executePlaybackCommand dedup and filtering', () => {
    it('deduplicates repeated commandIds and skips expired or foreign commands', async () => {
        const player = makePlayer();
        const deps = {
            player,
            resolveQueue: vi.fn().mockResolvedValue({ tracks: [], startIndex: 0 }),
            dedup: new CommandDeduplicator(),
            now: () => nowMs,
        };

        const first = await executePlaybackCommand(
            makeCommand({ type: PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PAUSE }),
            target,
            deps,
        );
        const duplicate = await executePlaybackCommand(
            makeCommand({ type: PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PAUSE }),
            target,
            deps,
        );
        const wrongTarget = await executePlaybackCommand(
            makeCommand({ commandId: 'cmd-foreign', targetStreamId: 'other-stream' }),
            target,
            deps,
        );
        const expired = await executePlaybackCommand(
            makeCommand({
                commandId: 'cmd-expired',
                expiresAt: { seconds: String(nowMs / 1000 - 5) } as PlaybackCommand['expiresAt'],
            }),
            target,
            deps,
        );

        expect(first).toBe('cmd-1');
        expect(duplicate).toBeNull();
        expect(wrongTarget).toBeNull();
        expect(expired).toBeNull();
        expect(player.pause).toHaveBeenCalledTimes(1);
    });

    it('returns null without touching player when PLAY_QUEUE resolves to nothing playable', async () => {
        const player = makePlayer();
        const deps = {
            player,
            resolveQueue: vi.fn().mockResolvedValue({ tracks: [], startIndex: 0 }),
            dedup: new CommandDeduplicator(),
            now: () => nowMs,
        };
        const applied = await executePlaybackCommand(
            makeCommand({ type: PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PLAY_QUEUE, queue: { tracks: [] } }),
            target,
            deps,
        );
        expect(applied).toBeNull();
        expect(player.playQueue).not.toHaveBeenCalled();
    });
});
