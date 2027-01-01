import {
    PlaybackClientType,
    PlaybackEndReason,
    PlaybackEvent,
    PlaybackEventType,
    PlaybackResultStatus,
    PlaybackSourceType,
    ReportEventsRequest,
    ReportEventsResponse,
} from '@/processes/playbackEvents.ts';
import { playbackService } from '@/shared/api/PlaybackService.ts';
import { ServiceError } from '@/shared/api/Errors.ts';

const OUTBOX_PREFIX = 'zpotify-playback-outbox-v1:';
const REPORTER_PREFIX = 'zpotify-playback-reporter-v1:';
const MAX_OUTBOX_EVENTS = 1000;
const MAX_BATCH_EVENTS = 100;
const PROGRESS_INTERVAL_MS = 30000;
const MAX_POSITION_DELTA_MS = 5000;
const INITIAL_RETRY_DELAY_MS = 1000;
const MAX_RETRY_DELAY_MS = 60000;
const CLIENT_VERSION = import.meta.env.VITE_APP_VERSION || 'dev';

export interface PlaybackTrackMetadata {
    filePath: string;
    songId?: string;
    fileId?: string;
    title?: string | null;
    artistNames?: string | null;
    artistUuids?: string[];
    sourceType: PlaybackSourceType;
    sourceId: string;
}

export interface PlaybackEventsApi {
    ReportEvents(req: ReportEventsRequest): Promise<ReportEventsResponse>;
}

interface PlaybackSession {
    id: string;
    track: PlaybackTrackMetadata;
    revision: number;
    listenedMs: number;
    emittedListenedMs: number;
    lastPositionMs: number;
    positionMs: number;
    durationMs: number;
}

interface PlaybackReporterOptions {
    api?: PlaybackEventsApi;
    storage?: Storage;
    now?: () => number;
}

export class PlaybackReporter {
    private readonly api: PlaybackEventsApi;
    private readonly storage: Storage;
    private readonly now: () => number;
    private accountResolver: () => string | null = () => null;
    private accountId: string | null = null;
    private reporterId: string | null = null;
    private session: PlaybackSession | null = null;
    private outbox: PlaybackEvent[] = [];
    private drainPromise: Promise<void> | null = null;
    private retryTimer: ReturnType<typeof setTimeout> | null = null;
    private retryDelayMs = INITIAL_RETRY_DELAY_MS;

    constructor(options: PlaybackReporterOptions = {}) {
        this.api = options.api ?? playbackService;
        this.storage = options.storage ?? localStorage;
        this.now = options.now ?? (() => Date.now());
    }

    configure(accountResolver: () => string | null): void {
        this.accountResolver = accountResolver;
    }

    resume(): void {
        if (this.ensureAccount() && this.outbox.length > 0) {
            this.scheduleFlush(0);
        }
    }

    start(track: PlaybackTrackMetadata, positionMs: number, durationMs: number): void {
        if (!this.hasValidTrackIds(track) || !this.ensureAccount()) return;

        if (this.session && this.session.track.filePath !== track.filePath) {
            this.finish(PlaybackEndReason.PLAYBACK_END_REASON_TRACK_CHANGED);
        }

        if (this.session) {
            this.session.track = track;
            this.session.lastPositionMs = positionMs;
            this.session.positionMs = positionMs;
            this.session.durationMs = durationMs;
            return;
        }

        this.session = {
            id: newOpaqueId(),
            track,
            revision: 0,
            listenedMs: 0,
            emittedListenedMs: 0,
            lastPositionMs: positionMs,
            positionMs,
            durationMs,
        };
        this.emit(PlaybackEventType.PLAYBACK_EVENT_TYPE_STARTED);
    }

    progress(positionMs: number, durationMs: number, isPlaying: boolean, isBuffering: boolean): void {
        if (!this.session || !this.ensureAccount()) return;

        if (isPlaying && !isBuffering) {
            const delta = positionMs - this.session.lastPositionMs;
            if (delta > 0 && delta <= MAX_POSITION_DELTA_MS) {
                this.session.listenedMs += delta;
            }
        }
        this.session.lastPositionMs = positionMs;
        this.session.positionMs = positionMs;
        this.session.durationMs = durationMs;

        if (this.session.listenedMs - this.session.emittedListenedMs >= PROGRESS_INTERVAL_MS) {
            this.emit(PlaybackEventType.PLAYBACK_EVENT_TYPE_PROGRESS);
        }
    }

    pause(positionMs: number, durationMs: number): void {
        if (!this.session || !this.ensureAccount()) return;
        this.progress(positionMs, durationMs, true, false);
    }

    finish(reason: PlaybackEndReason): void {
        if (!this.session || !this.ensureAccount()) return;
        this.emit(PlaybackEventType.PLAYBACK_EVENT_TYPE_FINISHED, reason);
        this.session = null;
    }

    flush(): Promise<void> {
        if (!this.ensureAccount()) return Promise.resolve();
        if (this.drainPromise) return this.drainPromise;

        const promise = this.drain()
            .catch(() => {})
            .finally(() => {
                this.drainPromise = null;
                if (this.outbox.length > 0 && this.retryTimer === null) {
                    this.scheduleFlush(0);
                }
            });
        this.drainPromise = promise;
        return promise;
    }

    reset(): void {
        if (this.accountId !== null) {
            this.storage.removeItem(OUTBOX_PREFIX + this.accountId);
        }
        this.clearTimer();
        this.accountId = null;
        this.reporterId = null;
        this.session = null;
        this.outbox = [];
        this.retryDelayMs = INITIAL_RETRY_DELAY_MS;
    }

    private async drain(): Promise<void> {
        const account = this.accountId;
        while (this.outbox.length > 0 && this.accountId === account) {
            const batch = this.outbox.slice(0, MAX_BATCH_EVENTS);
            const sentIds = new Set(batch.map((event) => event.eventId));

            try {
                const response = await this.api.ReportEvents({ events: batch });
                if (this.accountId !== account) return;

                const accepted = resultIds(response, PlaybackResultStatus.PLAYBACK_RESULT_STATUS_ACCEPTED);
                const rejected = resultIds(response, PlaybackResultStatus.PLAYBACK_RESULT_STATUS_REJECTED);
                this.outbox = this.outbox.filter(
                    (event) => !accepted.has(event.eventId) && !rejected.has(event.eventId),
                );
                this.persistOutbox();

                if (this.outbox.some((event) => sentIds.has(event.eventId))) {
                    this.scheduleRetry();
                    return;
                }
                if (accepted.size > 0 || rejected.size > 0) {
                    this.retryDelayMs = INITIAL_RETRY_DELAY_MS;
                }
            } catch (err) {
                if (this.accountId !== account) return;
                if (err instanceof ServiceError && err.isNonRetryable) {
                    this.outbox = this.outbox.filter((event) => !sentIds.has(event.eventId));
                    this.persistOutbox();
                    continue;
                }
                this.scheduleRetry();
                return;
            }
        }
    }

    private clearTimer(): void {
        if (this.retryTimer !== null) {
            clearTimeout(this.retryTimer);
            this.retryTimer = null;
        }
    }

    private ensureAccount(): boolean {
        const nextAccount = this.accountResolver();
        if (nextAccount === null) return false;
        if (nextAccount !== this.accountId) {
            this.clearTimer();
            this.session = null;
            this.outbox = [];
            this.retryDelayMs = INITIAL_RETRY_DELAY_MS;
            this.accountId = nextAccount;
            this.loadAccountState();
            if (this.outbox.length > 0) {
                this.scheduleFlush(0);
            }
        }
        return true;
    }

    private loadAccountState(): void {
        if (this.accountId === null) return;
        const storedReporter = this.storage.getItem(REPORTER_PREFIX + this.accountId);
        this.reporterId = storedReporter || newOpaqueId();
        if (!storedReporter) {
            this.storage.setItem(REPORTER_PREFIX + this.accountId, this.reporterId);
        }

        const storedOutbox = this.storage.getItem(OUTBOX_PREFIX + this.accountId);
        if (!storedOutbox) return;
        try {
            const parsed: unknown = JSON.parse(storedOutbox);
            if (Array.isArray(parsed)) {
                this.outbox = parsed.filter(isPlaybackEvent).slice(-MAX_OUTBOX_EVENTS);
            }
        } catch {
            this.outbox = [];
        }
    }

    private emit(type: PlaybackEventType, reason = PlaybackEndReason.PLAYBACK_END_REASON_UNSPECIFIED): void {
        if (!this.session || !this.reporterId) return;

        this.session.revision += 1;
        const occurredAt = new Date(this.now()).toISOString() as PlaybackEvent['occurredAt'];
        const event: PlaybackEvent = {
            eventId: `${this.reporterId}:${this.session.id}:${this.session.revision}`,
            reporterId: this.reporterId,
            sessionId: this.session.id,
            revision: this.session.revision,
            type,
            songId: this.session.track.songId,
            fileId: this.session.track.fileId,
            songTitle: this.session.track.title || '',
            artistNames: this.session.track.artistNames || '',
            artistUuids: this.session.track.artistUuids ?? [],
            sourceType: this.session.track.sourceType,
            sourceId: this.session.track.sourceId,
            listenedMs: Math.max(0, Math.round(this.session.listenedMs)).toString(),
            positionMs: Math.max(0, Math.round(this.session.positionMs)).toString(),
            durationMs: Math.max(0, Math.round(this.session.durationMs)).toString(),
            endReason: reason,
            clientType: PlaybackClientType.PLAYBACK_CLIENT_TYPE_WEB,
            clientVersion: CLIENT_VERSION,
            timezoneOffsetMinutes: -new Date(this.now()).getTimezoneOffset(),
            occurredAt,
            schemaVersion: 1,
        };
        if (type !== PlaybackEventType.PLAYBACK_EVENT_TYPE_STARTED) {
            this.session.emittedListenedMs = this.session.listenedMs;
        }

        this.outbox = [...this.outbox, event].slice(-MAX_OUTBOX_EVENTS);
        this.persistOutbox();
        this.scheduleFlush(0);
    }

    private hasValidTrackIds(track: PlaybackTrackMetadata): boolean {
        return isPositiveInteger(track.songId) && isPositiveInteger(track.fileId);
    }

    private persistOutbox(): void {
        if (this.accountId === null) return;
        try {
            this.storage.setItem(OUTBOX_PREFIX + this.accountId, JSON.stringify(this.outbox));
        } catch {
            return;
        }
    }

    private scheduleFlush(delayMs: number): void {
        if (this.retryTimer !== null) return;
        this.retryTimer = setTimeout(() => {
            this.retryTimer = null;
            void this.flush();
        }, delayMs);
    }

    private scheduleRetry(): void {
        const delay = this.retryDelayMs;
        this.retryDelayMs = Math.min(this.retryDelayMs * 2, MAX_RETRY_DELAY_MS);
        this.scheduleFlush(delay);
    }
}

function resultIds(response: ReportEventsResponse, status: PlaybackResultStatus): Set<string | undefined> {
    const ids = new Set<string | undefined>();
    for (const result of response.results ?? []) {
        if (result.status === status) ids.add(result.eventId);
    }
    return ids;
}

function isPositiveInteger(value: string | undefined): boolean {
    if (!value || !/^\d+$/.test(value)) return false;
    const parsed = Number(value);
    return Number.isSafeInteger(parsed) && parsed > 0;
}

function isPlaybackEvent(value: unknown): value is PlaybackEvent {
    if (!value || typeof value !== 'object') return false;
    const event = value as Partial<PlaybackEvent>;
    return (
        typeof event.eventId === 'string' &&
        typeof event.reporterId === 'string' &&
        typeof event.sessionId === 'string' &&
        typeof event.revision === 'number' &&
        Object.values(PlaybackEventType).includes(event.type as PlaybackEventType)
    );
}

function newOpaqueId(): string {
    if (typeof globalThis.crypto?.randomUUID === 'function') {
        return globalThis.crypto.randomUUID();
    }
    return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (character) => {
        const random = Math.floor(Math.random() * 16);
        const value = character === 'x' ? random : (random & 0x3) | 0x8;
        return value.toString(16);
    });
}

export const playbackReporter = new PlaybackReporter();
