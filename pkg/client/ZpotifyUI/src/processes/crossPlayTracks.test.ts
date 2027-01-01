import { beforeEach, describe, expect, it, vi } from 'vitest';

import { fileService } from '@/shared/api/FileService.ts';
import { songsService } from '@/shared/api/Songs.ts';
import {
    clearCrossPlayTrackCache,
    computeAdjustedStartIndex,
    resolvePlaybackQueue,
    resolveTrackByIds,
} from '@/processes/crossPlayTracks.ts';
import type { PlaybackQueue } from '@/processes/crossPlayPlayback.ts';
import type { SongBase } from '@/app/api/zpotify';

vi.mock('@/shared/api/Songs.ts', () => ({
    songsService: { GetSong: vi.fn() },
}));

vi.mock('@/shared/api/FileService.ts', () => ({
    fileService: {
        checkSongsByFileIds: vi.fn(),
        GetFile: vi.fn(),
    },
}));

function makeSong(id: string, fileId: string): SongBase {
    return {
        id,
        fileId,
        filePath: `music/${fileId}.mp3`,
        title: `Track ${id}`,
        artists: [{ uuid: `artist-${id}`, name: `Artist ${id}` }],
    };
}

describe('crossPlayTracks resolution', () => {
    beforeEach(() => {
        clearCrossPlayTrackCache();
        vi.mocked(songsService.GetSong).mockReset();
        vi.mocked(fileService.checkSongsByFileIds).mockReset();
        vi.mocked(fileService.GetFile).mockReset();
    });

    it('maps fileIds to songs and playable filePaths preserving queue order', async () => {
        vi.mocked(fileService.checkSongsByFileIds).mockResolvedValue(
            new Map([
                ['201', '101'],
                ['202', '102'],
            ]),
        );
        vi.mocked(songsService.GetSong).mockImplementation((songId: string) => {
            const fileId = songId === '101' ? '201' : '202';
            return Promise.resolve(makeSong(songId, fileId));
        });

        const queue: PlaybackQueue = {
            currentIndex: 1,
            contextType: 'playlist',
            contextId: 'pl-1',
            tracks: [{ fileId: '201' }, { fileId: '202' }],
        };
        const result = await resolvePlaybackQueue(queue);

        expect(result.tracks.map((t) => t.filePath)).toEqual(['music/201.mp3', 'music/202.mp3']);
        expect(result.tracks[0].info.title).toBe('Track 101');
        expect(result.tracks[1].fileId).toBe('202');
        expect(result.startIndex).toBe(1);
        expect(fileService.checkSongsByFileIds).toHaveBeenCalledTimes(1);
    });

    it('drops unresolvable items and adjusts startIndex to the nearest playable item', async () => {
        const queue: PlaybackQueue = {
            currentIndex: 2,
            tracks: [{ fileId: '201' }, { fileId: '999' }, { fileId: '998' }, { fileId: '203' }],
        };
        vi.mocked(fileService.checkSongsByFileIds).mockResolvedValue(
            new Map([
                ['201', '101'],
                ['203', '103'],
            ]),
        );
        vi.mocked(songsService.GetSong).mockImplementation((songId: string) => {
            if (songId === '101') return Promise.resolve(makeSong('101', '201'));
            if (songId === '103') return Promise.resolve(makeSong('103', '203'));
            return Promise.reject(new Error('missing'));
        });
        vi.mocked(fileService.GetFile).mockRejectedValue(new Error('no file'));

        const result = await resolvePlaybackQueue(queue);
        expect(result.tracks.map((t) => t.fileId)).toEqual(['201', '203']);
        expect(result.startIndex).toBe(1);
        expect(result.tracks[result.startIndex].fileId).toBe('203');
    });

    it('falls back to GetFile path when no song metadata is linked to a fileId', async () => {
        vi.mocked(fileService.checkSongsByFileIds).mockResolvedValue(new Map());
        vi.mocked(fileService.GetFile).mockResolvedValue({
            file: { id: '555', path: 'orphan/file-555.ogg' },
        });

        const result = await resolveTrackByIds({ fileId: '555' });
        expect(result?.filePath).toBe('orphan/file-555.ogg');
        expect(result?.fileId).toBe('555');
        expect(songsService.GetSong).not.toHaveBeenCalled();
    });

    it('uses cached resolution so repeated lookups do not refetch', async () => {
        vi.mocked(fileService.checkSongsByFileIds).mockResolvedValue(new Map([['201', '101']]));
        vi.mocked(songsService.GetSong).mockResolvedValue(makeSong('101', '201'));

        const first = await resolveTrackByIds({ fileId: '201' });
        const second = await resolveTrackByIds({ fileId: '201' });
        expect(first?.filePath).toBe('music/201.mp3');
        expect(second?.filePath).toBe('music/201.mp3');
        expect(songsService.GetSong).toHaveBeenCalledTimes(1);
        expect(fileService.checkSongsByFileIds).toHaveBeenCalledTimes(1);
    });

    it('computes nearest startIndex cases deterministically', () => {
        expect(computeAdjustedStartIndex([], 0)).toBe(0);
        expect(computeAdjustedStartIndex([0, 3, 5], 3)).toBe(1);
        expect(computeAdjustedStartIndex([0, 3, 5], 4)).toBe(2);
        expect(computeAdjustedStartIndex([1, 3], 0)).toBe(0);
        expect(computeAdjustedStartIndex([0, 1], 9)).toBe(1);
    });
});
