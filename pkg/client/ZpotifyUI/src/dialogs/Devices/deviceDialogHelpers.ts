import { PlaybackClientType, PlaybackSourceType } from '@/processes/playbackEvents.ts';
import type { PlaybackQueue, PlaybackStream } from '@/processes/crossPlayPlayback.ts';
import { isPositiveId } from '@/shared/lib/crossPlay/crossPlayCommand.ts';
import { resolvePlaybackQueue, resolveTrackByIds, ResolvedPlaybackQueue } from '@/processes/crossPlayTracks.ts';
import { formatDuration } from '@/shared/lib/time.ts';

export function clientTypeShortLabel(clientType?: PlaybackClientType): string {
    switch (clientType) {
        case PlaybackClientType.PLAYBACK_CLIENT_TYPE_WEB:
            return 'Web';
        case PlaybackClientType.PLAYBACK_CLIENT_TYPE_ANDROID:
            return 'Android';
        case PlaybackClientType.PLAYBACK_CLIENT_TYPE_DESKTOP:
            return 'Desktop';
        default:
            return 'Device';
    }
}

export function songIdForStream(stream: PlaybackStream): string | undefined {
    if (isPositiveId(stream.songId)) return stream.songId;
    const tracks = stream.queue?.tracks ?? [];
    if (tracks.length === 0) return undefined;
    const rawIndex = stream.queue?.currentIndex ?? 0;
    const index = Math.max(0, Math.min(Math.trunc(rawIndex), tracks.length - 1));
    const songId = tracks[index]?.songId;
    return isPositiveId(songId) ? songId : undefined;
}

export function collectUnrequestedSongIds(streams: PlaybackStream[], requested: Set<string>): string[] {
    const result: string[] = [];
    const batch = new Set<string>();
    streams.forEach((stream) => {
        const songId = songIdForStream(stream);
        if (!songId || requested.has(songId) || batch.has(songId)) return;
        batch.add(songId);
        result.push(songId);
    });
    return result;
}

export function streamTrackTitle(
    stream: PlaybackStream,
    titles: Record<string, string>,
    isLocal: boolean,
    localTitle: string | null,
): string {
    if (isLocal && localTitle) return localTitle;
    const songId = songIdForStream(stream);
    if (songId && titles[songId]) return titles[songId];
    return 'Audio stream';
}

export function formatStreamPosition(positionMs: number): string {
    return formatDuration(Math.floor(Math.max(0, positionMs) / 1000));
}

export function streamDurationForLocalPlayer(durationSec: number, isLocal: boolean): number | null {
    if (!isLocal || !Number.isFinite(durationSec) || durationSec <= 0) return null;
    return Math.round(durationSec * 1000);
}

export async function resolveStreamForLocalPlay(stream: PlaybackStream): Promise<ResolvedPlaybackQueue> {
    const queue = stream.queue;
    if (queue?.tracks && queue.tracks.length > 0) {
        const resolved = await resolvePlaybackQueue(queue);
        if (resolved.tracks.length > 0) return resolved;
    }

    if (isPositiveId(stream.fileId)) {
        const single = await resolveTrackByIds({ fileId: stream.fileId, songId: stream.songId });
        if (single) return { tracks: [single], startIndex: 0 };
    }

    return { tracks: [], startIndex: 0 };
}

export function buildLocalPlayContext(queue?: PlaybackQueue): {
    sourceId: string;
    sourceType: PlaybackSourceType;
} {
    const rawType = queue?.contextType as PlaybackSourceType | undefined;
    const sourceType =
        rawType && (Object.values(PlaybackSourceType) as string[]).includes(rawType)
            ? rawType
            : PlaybackSourceType.PLAYBACK_SOURCE_TYPE_PLAYLIST;
    return {
        sourceId: queue?.contextId || 'cross-play',
        sourceType,
    };
}

export function extractCommandErrorMessage(err: unknown): string {
    if (err && typeof err === 'object') {
        const candidate = err as { title?: unknown; message?: unknown };
        if (typeof candidate.title === 'string' && candidate.title.trim()) return candidate.title;
        if (typeof candidate.message === 'string' && candidate.message.trim()) return candidate.message;
    }
    return 'Could not deliver command to device';
}

export function commandPositionPayload(positionMs?: number): { positionMs?: string } {
    if (positionMs === undefined || !Number.isFinite(positionMs)) return {};
    return { positionMs: String(Math.max(0, Math.round(positionMs))) };
}

export function primaryStreamSongId(stream: PlaybackStream): string | undefined {
    if (stream.songId && Number(stream.songId) > 0) return stream.songId;
    const tracks = stream.queue?.tracks ?? [];
    const index = stream.queue?.currentIndex ?? 0;
    const item = tracks[index] ?? tracks[0];
    return item?.songId && Number(item.songId) > 0 ? item.songId : undefined;
}

export function streamDurationMs(
    stream: PlaybackStream,
    isLocal: boolean,
    localDurationSec: number,
    songDurationsMs: Record<string, number>,
): number | null {
    const local = streamDurationForLocalPlayer(localDurationSec, isLocal);
    if (local !== null) return local;
    const songId = primaryStreamSongId(stream);
    return songId ? (songDurationsMs[songId] ?? null) : null;
}
