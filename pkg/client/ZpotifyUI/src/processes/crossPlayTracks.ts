import type { PlaybackQueue, PlaybackQueueItem } from '@/processes/crossPlayPlayback.ts';
import type { SongBase } from '@/app/api/zpotify';
import { fileService } from '@/shared/api/FileService.ts';
import { songsService } from '@/shared/api/Songs.ts';
import { buildCoverUrl } from '@/shared/lib/coverUrl.ts';
import { isPositiveId } from '@/shared/lib/crossPlay/crossPlayCommand.ts';
import { toQueueTracks } from '@/widgets/MusicPlayer/toQueueTracks.ts';
import type { QueueTrack } from '@/widgets/MusicPlayer/usePlayer.ts';

const MAX_CACHE_SONGS = 400;
const MAX_CACHE_TRACKS = 1000;
const MAX_CACHE_FILE_MAP = 2000;
const MAX_QUEUE_LOOKUPS = 500;
const RESOLVE_CONCURRENCY = 8;

export interface ResolvedPlaybackQueue {
    tracks: QueueTrack[];
    startIndex: number;
}

const songCache = new Map<string, SongBase>();
const songInFlight = new Map<string, Promise<SongBase | null>>();
const fileToSongCache = new Map<string, string>();
const trackCache = new Map<string, QueueTrack>();
const trackInFlight = new Map<string, Promise<QueueTrack | null>>();

export function clearCrossPlayTrackCache(): void {
    songCache.clear();
    songInFlight.clear();
    fileToSongCache.clear();
    trackCache.clear();
    trackInFlight.clear();
}

export function computeAdjustedStartIndex(originalIndices: number[], desiredOriginalIndex: number): number {
    if (originalIndices.length === 0) return 0;
    const exact = originalIndices.indexOf(desiredOriginalIndex);
    if (exact !== -1) return exact;
    for (let i = 0; i < originalIndices.length; i += 1) {
        if (originalIndices[i] > desiredOriginalIndex) return i;
    }
    return originalIndices.length - 1;
}

export function getTrackTitleBySongId(songId: string | undefined): Promise<string | null> {
    if (!isPositiveId(songId)) return Promise.resolve(null);
    return getSongById(songId).then((song) => song?.title || null);
}

export function getTrackDurationMsBySongId(songId: string | undefined): Promise<number | null> {
    if (!isPositiveId(songId)) return Promise.resolve(null);
    return getSongById(songId).then((song) =>
        song?.durationSec && song.durationSec > 0 ? Math.round(song.durationSec * 1000) : null,
    );
}

export function resolveTrackByIds(item: PlaybackQueueItem): Promise<QueueTrack | null> {
    const fileId = isPositiveId(item.fileId) ? item.fileId : undefined;
    const songId = isPositiveId(item.songId) ? item.songId : undefined;
    if (!fileId && !songId) return Promise.resolve(null);

    const key = fileId ? `f:${fileId}` : `s:${songId}`;
    const cached = trackCache.get(key);
    if (cached) return Promise.resolve(cached);

    const inflight = trackInFlight.get(key);
    if (inflight) return inflight;

    const promise = resolveTrackUncached(fileId, songId)
        .then((track) => {
            if (track) {
                setBounded(trackCache, key, track, MAX_CACHE_TRACKS);
                if (isPositiveId(track.fileId)) setBounded(trackCache, `f:${track.fileId}`, track, MAX_CACHE_TRACKS);
            }
            return track;
        })
        .finally(() => {
            trackInFlight.delete(key);
        });
    trackInFlight.set(key, promise);
    return promise;
}

export function resolvePlaybackQueue(queue?: PlaybackQueue): Promise<ResolvedPlaybackQueue> {
    const items = queue?.tracks ?? [];
    if (items.length === 0) return Promise.resolve({ tracks: [], startIndex: 0 });

    return prefillFileToSongMap(items)
        .then(() => {
            const candidates = items
                .map((item, origIndex) => ({ item, origIndex }))
                .filter(({ item }) => isPositiveId(item.fileId) || isPositiveId(item.songId));

            return mapWithConcurrency(candidates, RESOLVE_CONCURRENCY, ({ item, origIndex }) =>
                resolveTrackByIds(item).then((track) => ({ track, origIndex })),
            );
        })
        .then((entries) => {
            const kept = entries.filter(
                (entry): entry is { track: QueueTrack; origIndex: number } => entry.track !== null,
            );
            const tracks = kept.map((entry) => entry.track);
            const desired = clampDesiredIndex(queue?.currentIndex ?? 0, items.length);
            return {
                tracks,
                startIndex: computeAdjustedStartIndex(
                    kept.map((entry) => entry.origIndex),
                    desired,
                ),
            };
        });
}

function clampDesiredIndex(rawIndex: number, itemCount: number): number {
    if (itemCount <= 0 || !Number.isFinite(rawIndex)) return 0;
    return Math.max(0, Math.min(Math.trunc(rawIndex), itemCount - 1));
}

function prefillFileToSongMap(items: PlaybackQueueItem[]): Promise<void> {
    const missing = new Set<string>();
    items.forEach((item) => {
        if (isPositiveId(item.fileId) && !fileToSongCache.has(item.fileId)) {
            missing.add(item.fileId);
        }
    });
    const ids = Array.from(missing).slice(0, MAX_QUEUE_LOOKUPS);
    const chunks: string[][] = [];
    for (let i = 0; i < ids.length; i += 200) {
        chunks.push(ids.slice(i, i + 200));
    }
    return Promise.all(
        chunks.map((chunk) =>
            fileService
                .checkSongsByFileIds(chunk)
                .then((found) => {
                    found.forEach((songId, fileId) => {
                        if (isPositiveId(songId)) setBounded(fileToSongCache, fileId, songId, MAX_CACHE_FILE_MAP);
                    });
                })
                .catch(() => {}),
        ),
    ).then(() => undefined);
}

async function mapWithConcurrency<T, R>(
    items: T[],
    limit: number,
    fn: (item: T, index: number) => Promise<R>,
): Promise<R[]> {
    const results: R[] = new Array(items.length);
    let cursor = 0;

    async function worker(): Promise<void> {
        while (cursor < items.length) {
            const index = cursor;
            cursor += 1;
            results[index] = await fn(items[index], index);
        }
    }

    const workers = Array.from({ length: Math.min(limit, items.length) }, () => worker());
    await Promise.all(workers);
    return results;
}

function getSongById(songId: string): Promise<SongBase | null> {
    const cached = songCache.get(songId);
    if (cached) return Promise.resolve(cached);

    const inflight = songInFlight.get(songId);
    if (inflight) return inflight;

    const promise = songsService
        .GetSong(songId)
        .then((song) => {
            if (!song) return null;
            setBounded(songCache, songId, song, MAX_CACHE_SONGS);
            return song;
        })
        .catch(() => null)
        .finally(() => {
            songInFlight.delete(songId);
        });
    songInFlight.set(songId, promise);
    return promise;
}

function resolveSongIdForFileId(fileId: string): Promise<string | null> {
    const cached = fileToSongCache.get(fileId);
    if (cached) return Promise.resolve(cached);

    return fileService
        .checkSongsByFileIds([fileId])
        .then((found) => {
            const songId = found.get(fileId);
            if (!songId || !isPositiveId(songId)) return null;
            setBounded(fileToSongCache, fileId, songId, MAX_CACHE_FILE_MAP);
            return songId;
        })
        .catch(() => null);
}

function resolveTrackUncached(fileId: string | undefined, songId: string | undefined): Promise<QueueTrack | null> {
    if (fileId) {
        return resolveSongIdForFileId(fileId).then((mappedSongId) => {
            const effectiveSongId = mappedSongId ?? songId;
            if (!effectiveSongId) return fallbackFileTrack(fileId, songId);
            return getSongById(effectiveSongId).then(
                (song) => songToQueueTrack(song, fileId, effectiveSongId) ?? fallbackFileTrack(fileId, effectiveSongId),
            );
        });
    }

    if (songId) {
        return getSongById(songId).then((song) => songToQueueTrack(song));
    }
    return Promise.resolve(null);
}

function songToQueueTrack(song: SongBase | null, fallbackFileId?: string, fallbackSongId?: string): QueueTrack | null {
    if (!song || !song.filePath) return null;
    const track = toQueueTracks([song], buildCoverUrl(song.coverFilePath))[0];
    if (!track || !track.filePath) return null;
    return {
        ...track,
        fileId: track.fileId || fallbackFileId,
        songId: track.songId || fallbackSongId,
    };
}

function fallbackFileTrack(fileId: string, songId?: string): Promise<QueueTrack | null> {
    return fileService
        .GetFile({ fileId })
        .then((response) => {
            const path = response.file?.path;
            if (!path) return null;
            return {
                filePath: path,
                fileId,
                songId,
                info: {
                    title: null,
                    artist: null,
                    artists: [],
                    cover: null,
                },
            };
        })
        .catch(() => null);
}

function setBounded<K, V>(map: Map<K, V>, key: K, value: V, maxSize: number): void {
    if (map.has(key)) map.delete(key);
    map.set(key, value);
    while (map.size > maxSize) {
        const oldest = map.keys().next().value;
        if (oldest === undefined) break;
        map.delete(oldest);
    }
}
