import { PlaybackHistoryItem } from '@/processes/playbackHistory.ts';
import { deviceLabel, formatListened, formatTimestamp } from '@/pages/history/historyHelpers.ts';
import cls from '@/pages/history/components/HistoryRow/HistoryRow.module.css';

interface Props {
    item: PlaybackHistoryItem;
    showDivider: boolean;
}

export default function HistoryRow({ item, showDivider }: Props) {
    return (
        <li className={cls.RowContainer}>
            {showDivider && <div className={cls.DeviceDivider}>{deviceLabel(item)}</div>}
            <div className={cls.TrackLine}>
                <strong className={cls.TrackTitle}>{item.songTitle || 'Unknown track'}</strong>
                <span className={cls.ArtistName}>{item.artistNames || 'Unknown artist'}</span>
            </div>
            <div className={cls.MetaLine}>
                <span>{deviceLabel(item)}</span>
                <span>{formatTimestamp(item.occurredAt)}</span>
                <span>{formatListened(item.listenedMs)}</span>
            </div>
        </li>
    );
}
