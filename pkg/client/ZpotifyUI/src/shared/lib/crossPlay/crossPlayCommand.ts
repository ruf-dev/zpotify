import type { PlaybackCommand } from '@/app/api/zpotify';

export const DEFAULT_DEDUP_CAPACITY = 256;

export interface CommandTarget {
    deviceId: string;
    streamId: string;
}

export function timestampToMs(value: unknown): number | null {
    if (!value) return null;
    if (typeof value === 'string') {
        const parsed = Date.parse(value);
        return Number.isFinite(parsed) ? parsed : null;
    }
    if (typeof value !== 'object' || !('seconds' in value)) return null;
    const ts = value as { seconds?: string | number; nanos?: number };
    const seconds = Number(ts.seconds);
    if (!Number.isFinite(seconds)) return null;
    const nanos = typeof ts.nanos === 'number' && Number.isFinite(ts.nanos) ? ts.nanos : 0;
    return seconds * 1000 + nanos / 1_000_000;
}

export function isPositiveId(value: string | undefined): value is string {
    if (!value || !/^\d+$/.test(value)) return false;
    const parsed = Number(value);
    return Number.isSafeInteger(parsed) && parsed > 0;
}

export function toNonNegativeInt(value: string | undefined): number {
    if (!value) return 0;
    const parsed = Number(value);
    if (!Number.isFinite(parsed) || parsed <= 0) return 0;
    return Math.round(parsed);
}

export function isCommandEligible(command: PlaybackCommand, target: CommandTarget, nowMs: number): boolean {
    if (!command.commandId || command.commandId.length === 0) return false;

    const hasStreamTarget = !!command.targetStreamId;
    const hasDeviceTarget = !!command.targetDeviceId;
    if (!hasStreamTarget && !hasDeviceTarget) return false;
    if (hasStreamTarget && command.targetStreamId !== target.streamId) return false;
    if (hasDeviceTarget && command.targetDeviceId !== target.deviceId) return false;

    if (command.expiresAt != null) {
        const expiresMs = timestampToMs(command.expiresAt);
        if (expiresMs === null || expiresMs <= nowMs) return false;
    }

    return true;
}

export class CommandDeduplicator {
    private readonly capacity: number;
    private readonly ids = new Set<string>();

    constructor(capacity = DEFAULT_DEDUP_CAPACITY) {
        this.capacity = Math.max(1, capacity);
    }

    has(commandId: string): boolean {
        return this.ids.has(commandId);
    }

    // Returns true the first time a commandId is seen, recording it; false for duplicates.
    markSeen(commandId: string): boolean {
        if (this.ids.has(commandId)) return false;
        this.ids.add(commandId);
        while (this.ids.size > this.capacity) {
            const oldest = this.ids.values().next().value;
            if (oldest === undefined) break;
            this.ids.delete(oldest);
        }
        return true;
    }

    clear(): void {
        this.ids.clear();
    }
}
