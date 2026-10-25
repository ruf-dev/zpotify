import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { act, cleanup, renderHook, waitFor } from '@testing-library/react';

import type { ListTorrentJobsRequest, TorrentJob, WatchTorrentJobsResponse } from '@/app/api/zpotify';
import type { ITorrentService } from '@/shared/api/TorrentService.ts';
import { useWatchTorrentJobs } from '@/dialogs/AddTrack/screens/useWatchTorrentJobs';

const listTorrentJobsMock = vi.fn();
const watchTorrentJobsMock = vi.fn();
vi.mock('@/shared/api/TorrentService.ts', () => ({
    torrentService: {
        ListTorrentJobs: (req: ListTorrentJobsRequest) => listTorrentJobsMock(req),
        WatchTorrentJobs: (req: unknown, cb: unknown, signal: unknown) => watchTorrentJobsMock(req, cb, signal),
    } as Partial<ITorrentService> as ITorrentService,
}));

type StreamNotifier = (response: WatchTorrentJobsResponse) => void;

function makeJob(overrides: Partial<TorrentJob>): TorrentJob {
    return { id: '1', torrentName: 'ubuntu.torrent', status: 'downloading', ...overrides };
}

function openFakeStream() {
    let notify: StreamNotifier | undefined;

    watchTorrentJobsMock.mockImplementation((_req: unknown, cb: StreamNotifier) => {
        notify = cb;
        return Promise.resolve();
    });

    function emit(job: TorrentJob) {
        if (!notify) {
            throw new Error('stream is not open yet');
        }
        const response: WatchTorrentJobsResponse = { job };
        act(() => {
            notify?.(response);
        });
    }

    return { emit };
}

function getStreamSignal(): AbortSignal {
    const signal = watchTorrentJobsMock.mock.calls[0]?.[2];
    if (!(signal instanceof AbortSignal)) {
        throw new Error('stream was not started with an AbortSignal');
    }
    return signal;
}

describe('useWatchTorrentJobs', () => {
    beforeEach(() => {
        listTorrentJobsMock.mockResolvedValue({ jobs: [] });
        watchTorrentJobsMock.mockResolvedValue(undefined);
    });

    afterEach(() => {
        cleanup();
        vi.clearAllMocks();
    });

    it('should start watching torrent jobs on mount', async () => {
        const { result } = renderHook(() => useWatchTorrentJobs());

        await waitFor(() => expect(result.current.loading).toBe(false));

        expect(watchTorrentJobsMock).toHaveBeenCalledWith(
            { folderName: undefined, limit: 3 },
            expect.any(Function),
            expect.any(AbortSignal),
        );
    });

    it('should pass the correct limit to the request', async () => {
        const { result } = renderHook(() => useWatchTorrentJobs(undefined, 5));

        await waitFor(() => expect(result.current.loading).toBe(false));

        expect(watchTorrentJobsMock).toHaveBeenCalledWith(
            { folderName: undefined, limit: 5 },
            expect.any(Function),
            expect.any(AbortSignal),
        );
    });

    it('should load the initial job list for the given folder', async () => {
        const job1 = makeJob({ id: '1' });
        const job2 = makeJob({ id: '2' });
        listTorrentJobsMock.mockResolvedValue({ jobs: [job1, job2] });

        const { result } = renderHook(() => useWatchTorrentJobs('Movies'));

        await waitFor(() => expect(result.current.jobs).toEqual([job1, job2]));

        expect(listTorrentJobsMock).toHaveBeenCalledWith({ folderName: 'Movies' });
    });

    it('should trim the initial job list to the limit', async () => {
        listTorrentJobsMock.mockResolvedValue({
            jobs: [makeJob({ id: '1' }), makeJob({ id: '2' }), makeJob({ id: '3' }), makeJob({ id: '4' })],
        });

        const { result } = renderHook(() => useWatchTorrentJobs(undefined, 2));

        await waitFor(() => expect(result.current.loading).toBe(false));

        expect(result.current.jobs.map((job) => job.id)).toEqual(['1', '2']);
    });

    it('should keep watching and stop loading when the initial list fails', async () => {
        listTorrentJobsMock.mockRejectedValue(new Error('list error'));

        const { result } = renderHook(() => useWatchTorrentJobs());

        await waitFor(() => expect(result.current.loading).toBe(false));

        expect(result.current.jobs).toEqual([]);
        expect(watchTorrentJobsMock).toHaveBeenCalledTimes(1);
    });

    it('should reload the list and restart the stream when folderName changes', async () => {
        const { result, rerender } = renderHook(({ folder }: { folder: string }) => useWatchTorrentJobs(folder), {
            initialProps: { folder: 'Movies' },
        });

        await waitFor(() => expect(result.current.loading).toBe(false));

        rerender({ folder: 'Books' });

        await waitFor(() => expect(listTorrentJobsMock).toHaveBeenLastCalledWith({ folderName: 'Books' }));
        expect(watchTorrentJobsMock).toHaveBeenCalledTimes(2);
    });

    it('should update job state when the stream emits a job', async () => {
        const { emit } = openFakeStream();

        const { result } = renderHook(() => useWatchTorrentJobs());

        await waitFor(() => expect(watchTorrentJobsMock).toHaveBeenCalled());

        emit(makeJob({ id: '1', torrentName: 'ubuntu.torrent' }));

        await waitFor(() => {
            expect(result.current.jobs).toContainEqual(expect.objectContaining({ id: '1' }));
        });
    });

    it('should update existing job when same id appears in stream', async () => {
        const { emit } = openFakeStream();

        const { result } = renderHook(() => useWatchTorrentJobs());

        await waitFor(() => expect(watchTorrentJobsMock).toHaveBeenCalled());

        emit(makeJob({ id: '1', status: 'downloading' }));

        await waitFor(() => {
            expect(result.current.jobs[0]?.status).toBe('downloading');
        });

        emit(makeJob({ id: '1', status: 'done' }));

        await waitFor(() => {
            expect(result.current.jobs[0]?.status).toBe('done');
        });

        expect(result.current.jobs).toHaveLength(1);
    });

    it('should limit displayed jobs to the newest ones within the limit', async () => {
        const { emit } = openFakeStream();

        const { result } = renderHook(() => useWatchTorrentJobs(undefined, 2));

        await waitFor(() => expect(watchTorrentJobsMock).toHaveBeenCalled());

        emit(makeJob({ id: '1' }));
        emit(makeJob({ id: '2' }));
        emit(makeJob({ id: '3' }));
        emit(makeJob({ id: '4' }));

        await waitFor(() => {
            expect(result.current.jobs.map((job) => job.id)).toEqual(['4', '3']);
        });
    });

    it('should set loading to false after stream resolves', async () => {
        const { result } = renderHook(() => useWatchTorrentJobs());

        expect(result.current.loading).toBe(true);

        await waitFor(() => expect(result.current.loading).toBe(false));
    });

    it('should set loading to false even if stream rejects', async () => {
        watchTorrentJobsMock.mockRejectedValue(new Error('stream error'));

        const { result } = renderHook(() => useWatchTorrentJobs());

        expect(result.current.loading).toBe(true);

        await waitFor(() => expect(result.current.loading).toBe(false));
    });

    it('should abort the stream signal on unmount', async () => {
        const { unmount } = renderHook(() => useWatchTorrentJobs());

        await waitFor(() => expect(watchTorrentJobsMock).toHaveBeenCalled());

        const signal = getStreamSignal();
        expect(signal.aborted).toBe(false);

        unmount();

        expect(signal.aborted).toBe(true);
    });
});
