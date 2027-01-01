import { useEffect, useState } from 'react';
import { Button } from '@vervstack/chures';

import { PlaybackHistoryItem } from '@/processes/playbackHistory.ts';
import { playbackService } from '@/shared/api/PlaybackService.ts';
import { deviceOptions, historyRows } from '@/pages/history/historyHelpers.ts';
import HistoryRow from '@/pages/history/components/HistoryRow/HistoryRow.tsx';
import HistorySkeleton from '@/pages/history/components/HistorySkeleton/HistorySkeleton.tsx';
import HistoryFilter from '@/pages/history/components/HistoryFilter/HistoryFilter.tsx';
import cls from '@/pages/history/HistoryPage.module.css';

const HISTORY_PAGE_SIZE = 50;

export default function HistoryPage() {
    const [items, setItems] = useState<PlaybackHistoryItem[]>([]);
    const [token, setToken] = useState('');
    const [filter, setFilter] = useState('');
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState(false);
    const [started, setStarted] = useState(false);

    useEffect(() => {
        load();
    }, []);

    function load(pageToken = '') {
        setLoading(true);
        setError(false);
        playbackService
            .getPlaybackHistory({ limit: HISTORY_PAGE_SIZE, pageToken })
            .then((response) => {
                setItems((previous) => (pageToken ? [...previous, ...(response.items ?? [])] : (response.items ?? [])));
                setToken(response.nextPageToken ?? '');
                setStarted(true);
            })
            .catch(() => setError(true))
            .finally(() => setLoading(false));
    }

    function handleFilterChange(value: string) {
        setFilter(value);
    }

    function handleRetry() {
        load(started ? token : '');
    }

    function handleLoadMore() {
        if (!loading && token) load(token);
    }

    const options = deviceOptions(items);
    const rows = historyRows(items, filter);

    return (
        <div className={cls.HistoryPageContainer}>
            <div className={cls.HeaderRow}>
                <h1 className={cls.Title}>History</h1>
                <HistoryFilter options={options} value={filter} onChange={handleFilterChange} />
            </div>

            {loading && !started && <HistorySkeleton />}

            {error && (
                <div className={cls.ErrorState} role="alert">
                    <span className={cls.ErrorText}>Could not load history.</span>
                    <Button variant="unstyled" className={cls.ActionButton} onClick={handleRetry}>
                        Retry
                    </Button>
                </div>
            )}

            {started && !error && items.length === 0 && <p className={cls.EmptyText}>No listening history yet.</p>}

            {rows.length > 0 && (
                <ul className={cls.List}>
                    {rows.map(({ item, divider }, index) => (
                        <HistoryRow key={item.sessionId ?? index} item={item} showDivider={divider} />
                    ))}
                </ul>
            )}

            {started && token && !error && (
                <div className={cls.LoadMoreRow}>
                    <Button variant="unstyled" className={cls.ActionButton} disabled={loading} onClick={handleLoadMore}>
                        {loading ? 'Loading…' : 'Load more'}
                    </Button>
                </div>
            )}
        </div>
    );
}
