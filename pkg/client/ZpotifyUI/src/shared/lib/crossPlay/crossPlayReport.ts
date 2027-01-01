import type { PlaybackQueue, PlaybackQueueItem } from '@/processes/crossPlayPlayback.ts';
import { isPositiveId } from '@/shared/lib/crossPlay/crossPlayCommand.ts';

const MAX_QUEUE_ITEMS = 500;
const MAX_CONTEXT_TYPE_LENGTH = 64;
const MAX_CONTEXT_ID_LENGTH = 128;

export interface LocalPlaybackSnapshot {
    trackPath: string | null;
    fileId?: string;
    songId?: string;
    positionMs: number;
    isPlaying: boolean;
    queue: PlaybackQueueItem[];
    queueIndex: number;
    queueSourceId: string | null;
    queueSourceType: string;
}

export function buildPlaybackQueue(snapshot: LocalPlaybackSnapshot): PlaybackQueue {
    const tracks: PlaybackQueueItem[] = [];
    const indexByOriginal = new Map<number, number>();

    snapshot.queue.forEach((item, originalIndex) => {
        if (tracks.length >= MAX_QUEUE_ITEMS || !isPositiveId(item.fileId)) return;
        indexByOriginal.set(originalIndex, tracks.length);
        tracks.push({
            fileId: item.fileId,
            songId: isPositiveId(item.songId) ? item.songId : undefined,
        });
    });

    const mappedIndex = indexByOriginal.get(snapshot.queueIndex);
    const currentIndex =
        tracks.length === 0 || mappedIndex === undefined ? 0 : Math.min(mappedIndex, tracks.length - 1);

    return {
        tracks,
        currentIndex,
        contextType: (snapshot.queueSourceType || '').slice(0, MAX_CONTEXT_TYPE_LENGTH),
        contextId: (snapshot.queueSourceId || '').slice(0, MAX_CONTEXT_ID_LENGTH),
    };
}

export function localSignature(snapshot: LocalPlaybackSnapshot): string {
    const queueIds = snapshot.queue.map((item) => item.fileId ?? '').join(',');
    return `${snapshot.trackPath ?? ''}|${snapshot.isPlaying}|${snapshot.fileId ?? ''}|${snapshot.queueIndex}|${snapshot.queue.length}|${queueIds}`;
}

export function sleep(delayMs: number, signal: AbortSignal): Promise<void> {
    return new Promise((resolve) => {
        if (signal.aborted) {
            resolve();
            return;
        }
        function finish() {
            clearTimeout(timer);
            signal.removeEventListener('abort', finish);
            resolve();
        }
        const timer = setTimeout(finish, delayMs);
        signal.addEventListener('abort', finish, { once: true });
    });
}
