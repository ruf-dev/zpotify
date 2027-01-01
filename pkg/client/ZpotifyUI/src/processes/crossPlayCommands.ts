import { PlaybackCommandType } from '@/processes/crossPlayPlayback.ts';
import type { PlaybackCommand, PlaybackQueue } from '@/processes/crossPlayPlayback.ts';
import {
    CommandDeduplicator,
    CommandTarget,
    isCommandEligible,
    toNonNegativeInt,
} from '@/shared/lib/crossPlay/crossPlayCommand.ts';
import type { ResolvedPlaybackQueue } from '@/processes/crossPlayTracks.ts';
import type { QueueTrack } from '@/widgets/MusicPlayer/usePlayer.ts';

export interface CrossPlayPlayerAdapter {
    resume: () => void;
    pause: () => void;
    playNext: () => void;
    playPrev: () => void;
    seekMs: (positionMs: number) => void;
    playQueue: (tracks: QueueTrack[], startIndex: number, offsetMs: number) => void;
}

export interface CommandDispatchDeps {
    player: CrossPlayPlayerAdapter;
    resolveQueue: (queue?: PlaybackQueue) => Promise<ResolvedPlaybackQueue>;
    dedup: CommandDeduplicator;
    now?: () => number;
}

export function executePlaybackCommand(
    command: PlaybackCommand,
    target: CommandTarget,
    deps: CommandDispatchDeps,
): Promise<string | null> {
    const { player, resolveQueue, dedup } = deps;
    const now = deps.now ?? (() => Date.now());

    if (!isCommandEligible(command, target, now())) return Promise.resolve(null);
    const commandId = command.commandId;
    if (!commandId || !dedup.markSeen(commandId)) return Promise.resolve(null);

    switch (command.type) {
        case PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PLAY:
            player.resume();
            return Promise.resolve(commandId);
        case PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PAUSE:
            player.pause();
            return Promise.resolve(commandId);
        case PlaybackCommandType.PLAYBACK_COMMAND_TYPE_NEXT:
            player.playNext();
            return Promise.resolve(commandId);
        case PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PREVIOUS:
            player.playPrev();
            return Promise.resolve(commandId);
        case PlaybackCommandType.PLAYBACK_COMMAND_TYPE_SEEK:
            player.seekMs(toNonNegativeInt(command.positionMs));
            return Promise.resolve(commandId);
        case PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PLAY_QUEUE: {
            const queue = command.queue;
            const offsetMs = toNonNegativeInt(command.positionMs);
            return Promise.resolve()
                .then(() => resolveQueue(queue))
                .then((resolved) => {
                    if (resolved.tracks.length === 0) return null;
                    player.playQueue(resolved.tracks, resolved.startIndex, offsetMs);
                    return commandId;
                })
                .catch(() => null);
        }
        default:
            return Promise.resolve(null);
    }
}
