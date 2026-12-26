import { useMemo } from 'react';
import { useQuery } from '@tanstack/react-query';

import cls from '@/dialogs/AddTrack/screens/SearchScreen.module.css';
import type { AddTrackContext } from '@/dialogs/AddTrack/AddTrackDialog';
import TorrentSearchError from '@/dialogs/AddTrack/screens/components/TorrentSearchError/TorrentSearchError';
import TorrentSearchForm from '@/dialogs/AddTrack/screens/components/TorrentSearchForm/TorrentSearchForm';
import TorrentSearchResultRow from '@/dialogs/AddTrack/screens/components/TorrentSearchResultRow/TorrentSearchResultRow';
import TorrentSearchSkeleton from '@/dialogs/AddTrack/screens/components/TorrentSearchSkeleton/TorrentSearchSkeleton';
import { ServiceError } from '@/shared/api/Errors.ts';
import { torrentService } from '@/shared/api/TorrentService.ts';

const STATUS_PRECONDITION_FAILED = 412;
const REFRESH_POLL_INTERVAL_MS = 1500;

function errorMessage(error: unknown): string {
    if (error instanceof ServiceError && error.statusCode === STATUS_PRECONDITION_FAILED) {
        return 'Torrent search is unavailable right now';
    }
    return 'Search failed';
}

export default function SearchScreen({
    uploading,
    handleTorrentSearchResult,
    searchQuery,
    handleSearch,
}: AddTrackContext) {
    const query = useQuery({
        queryKey: ['torrentSearch', searchQuery],
        queryFn: () => torrentService.SearchTorrents({ query: searchQuery }),
        enabled: searchQuery !== '',
        retry: false,
        refetchInterval: (state) => (state.state.data?.refreshing ? REFRESH_POLL_INTERVAL_MS : false),
    });

    const results = useMemo(() => query.data?.results ?? [], [query.data]);
    const refreshing = query.data?.refreshing ?? false;

    const rows = useMemo(
        () =>
            results.map((result) => (
                <TorrentSearchResultRow
                    key={result.id}
                    result={result}
                    isDisabled={uploading}
                    onPick={handleTorrentSearchResult}
                />
            )),
        [results, uploading, handleTorrentSearchResult],
    );

    function handleRetry() {
        query.refetch();
    }

    function renderBody() {
        if (searchQuery === '') {
            return <span className={cls.Hint}>Search by artist, album or track name</span>;
        }
        if (query.isLoading) return <TorrentSearchSkeleton />;
        if (query.isError) return <TorrentSearchError message={errorMessage(query.error)} onRetry={handleRetry} />;
        if (refreshing && results.length === 0) {
            return <span className={cls.Hint}>Searching trackers — nothing in cache yet…</span>;
        }
        if (results.length === 0) return <span className={cls.Hint}>Nothing found</span>;
        if (refreshing) {
            return (
                <>
                    <span className={cls.RefreshHint}>Showing cached results — searching trackers for more…</span>
                    <div className={cls.ResultList}>{rows}</div>
                </>
            );
        }

        return <div className={cls.ResultList}>{rows}</div>;
    }

    return (
        <div className={cls.SearchScreenContainer}>
            <TorrentSearchForm isDisabled={uploading} initialValue={searchQuery} onSearch={handleSearch} />
            {renderBody()}
        </div>
    );
}
