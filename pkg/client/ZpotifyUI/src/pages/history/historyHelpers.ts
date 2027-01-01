import { PlaybackClientType, PlaybackHistoryItem } from '@/processes/playbackHistory.ts';

export interface HistoryDeviceOption {
    key: string;
    label: string;
}

export function deviceKey(item: Pick<PlaybackHistoryItem, 'reporterId' | 'clientType'>): string {
    const clientType = item.clientType ?? PlaybackClientType.PLAYBACK_CLIENT_TYPE_UNSPECIFIED;
    return `${clientType}:${item.reporterId ?? ''}`;
}

export function deviceLabel(item: PlaybackHistoryItem): string {
    const names: Partial<Record<PlaybackClientType, string>> = {
        [PlaybackClientType.PLAYBACK_CLIENT_TYPE_WEB]: 'Web',
        [PlaybackClientType.PLAYBACK_CLIENT_TYPE_ANDROID]: 'Android',
        [PlaybackClientType.PLAYBACK_CLIENT_TYPE_DESKTOP]: 'Desktop',
    };
    const clientName = names[item.clientType ?? PlaybackClientType.PLAYBACK_CLIENT_TYPE_UNSPECIFIED] ?? 'Device';
    const reporterId = item.reporterId ?? '';
    return reporterId ? `${clientName} · ${reporterId.slice(0, 8)}` : clientName;
}

export function deviceOptions(items: PlaybackHistoryItem[]): HistoryDeviceOption[] {
    const options = new Map<string, HistoryDeviceOption>();
    items.forEach((item) => {
        if (!item.reporterId) return;
        const key = deviceKey(item);
        if (!options.has(key)) {
            options.set(key, { key, label: deviceLabel(item) });
        }
    });
    return Array.from(options.values()).sort((a, b) => a.label.localeCompare(b.label));
}

export function historyRows(items: PlaybackHistoryItem[], filterDeviceKey: string) {
    const filtered = filterDeviceKey ? items.filter((item) => deviceKey(item) === filterDeviceKey) : items;
    return filtered.map((item, index) => ({
        item,
        divider: !filterDeviceKey && (index === 0 || deviceKey(filtered[index - 1]) !== deviceKey(item)),
    }));
}

export function formatTimestamp(value: unknown): string {
    if (!value) return '';
    let milliseconds: number;
    if (typeof value === 'string') milliseconds = Date.parse(value);
    else if (typeof value === 'object' && 'seconds' in value) {
        const timestamp = value as { seconds?: string | number; nanos?: number };
        const seconds = Number(timestamp.seconds);
        if (!Number.isFinite(seconds)) return '';
        milliseconds = seconds * 1000 + (timestamp.nanos ?? 0) / 1000000;
    } else return '';
    const date = new Date(milliseconds);
    return Number.isFinite(date.getTime()) ? date.toLocaleString() : '';
}

export function formatListened(value?: string): string {
    const seconds = Math.max(0, Math.floor((Number(value) || 0) / 1000));
    return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;
}
