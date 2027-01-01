import type {
    GetPlaybackCapabilitiesResponse,
    NotifyStreamEntityArrival,
    PlaybackCommand,
    PlaybackQueue,
    ReportPlaybackStateRequest,
    ReportPlaybackStateResponse,
    WatchPlaybackRequest,
    WatchPlaybackResponse,
} from '@/processes/crossPlayPlayback.ts';
import { PlaybackClientType } from '@/processes/crossPlayPlayback.ts';
import { playbackService } from '@/shared/api/PlaybackService.ts';
import { useCrossPlayStore } from '@/shared/model/crossPlayStore.ts';
import { CommandDeduplicator, isPositiveId } from '@/shared/lib/crossPlay/crossPlayCommand.ts';
import {
    CrossPlayIdentity,
    getCrossPlayDeviceName,
    getCrossPlayIdentity,
    nextClientSeq,
} from '@/shared/lib/crossPlay/crossPlayIdentity.ts';
import { CrossPlayPlayerAdapter, executePlaybackCommand } from '@/processes/crossPlayCommands.ts';
import { ResolvedPlaybackQueue, resolvePlaybackQueue } from '@/processes/crossPlayTracks.ts';
import {
    buildPlaybackQueue,
    LocalPlaybackSnapshot,
    localSignature,
    sleep,
} from '@/shared/lib/crossPlay/crossPlayReport.ts';

const REPORT_INTERVAL_MS = 5000;
const PAUSED_REFRESH_MS = 30000;
const DEBOUNCE_MS = 300;
const SEEK_TOLERANCE_MS = 2000;
const RECONNECT_MIN_MS = 1000;
const RECONNECT_MAX_MS = 15000;
const RECONNECT_STABLE_RESET_MS = 20000;
const RECONNECT_JITTER_MS = 250;

export interface CrossPlayBridgeApi {
    getPlaybackCapabilities: () => Promise<GetPlaybackCapabilitiesResponse>;
    reportPlaybackState: (req: ReportPlaybackStateRequest) => Promise<ReportPlaybackStateResponse>;
    watchPlayback: (
        req: WatchPlaybackRequest,
        notifier: NotifyStreamEntityArrival<WatchPlaybackResponse>,
        signal?: AbortSignal,
    ) => Promise<void>;
    closePlaybackStream: (req: { streamId?: string; deviceId?: string }) => Promise<unknown>;
}

export interface CrossPlayBridgeOptions {
    player: CrossPlayPlayerAdapter;
    getSnapshot: () => LocalPlaybackSnapshot;
    subscribe: (listener: () => void) => () => void;
    api?: CrossPlayBridgeApi;
    storage?: Storage;
    resolveQueue?: (queue?: PlaybackQueue) => Promise<ResolvedPlaybackQueue>;
    now?: () => number;
    deviceName?: string;
    onSessionReset?: () => void;
}

export { buildPlaybackQueue } from '@/shared/lib/crossPlay/crossPlayReport.ts';
export type { LocalPlaybackSnapshot } from '@/shared/lib/crossPlay/crossPlayReport.ts';

export class CrossPlayBridge {
    private readonly api: CrossPlayBridgeApi;
    private readonly player: CrossPlayPlayerAdapter;
    private readonly getSnapshot: () => LocalPlaybackSnapshot;
    private readonly subscribe: (listener: () => void) => () => void;
    private readonly storage: Storage;
    private readonly resolveQueue: (queue?: PlaybackQueue) => Promise<ResolvedPlaybackQueue>;
    private readonly now: () => number;
    private readonly deviceName: string;
    private readonly onSessionReset?: () => void;

    private accountResolver: () => string | null = () => null;
    private accountId: string | null = null;
    private generation = 0;
    private abortController: AbortController | null = null;
    private unsubscribePlayer: (() => void) | null = null;
    private debounceTimer: ReturnType<typeof setTimeout> | null = null;
    private periodicTimer: ReturnType<typeof setInterval> | null = null;
    private readonly dedup = new CommandDeduplicator();
    private lastAppliedCommandId = '';
    private reportInFlight = false;
    private reportAgain = false;
    private hasReported = false;
    private lastSentPositionMs = 0;
    private lastSentAtMs = 0;
    private lastSignature = '';
    private identity: CrossPlayIdentity | null = null;

    constructor(options: CrossPlayBridgeOptions) {
        this.api = options.api ?? playbackService;
        this.player = options.player;
        this.getSnapshot = options.getSnapshot;
        this.subscribe = options.subscribe;
        this.storage = options.storage ?? localStorage;
        this.resolveQueue = options.resolveQueue ?? resolvePlaybackQueue;
        this.now = options.now ?? (() => Date.now());
        this.deviceName = options.deviceName ?? getCrossPlayDeviceName();
        this.onSessionReset = options.onSessionReset;
    }

    configure(accountResolver: () => string | null): void {
        this.accountResolver = accountResolver;
    }

    resume(): void {
        this.setAccount(this.accountResolver());
    }

    setAccount(accountId: string | null): void {
        if (accountId === this.accountId) return;
        this.stopSession();
        this.accountId = accountId;
        if (accountId !== null) this.startSession();
    }

    reset(): void {
        this.stopSession();
        this.accountId = null;
    }

    private isActive(gen: number): boolean {
        return (
            gen === this.generation &&
            this.accountId !== null &&
            this.abortController !== null &&
            !this.abortController.signal.aborted
        );
    }

    private startSession(): void {
        const gen = this.generation;
        this.abortController = new AbortController();
        this.identity = getCrossPlayIdentity(this.storage);
        this.dedup.clear();
        this.lastAppliedCommandId = '';

        const store = useCrossPlayStore.getState();
        store.resetSession();
        store.setDeviceId(this.identity.deviceId);

        this.api
            .getPlaybackCapabilities()
            .then((response) => {
                if (!this.isActive(gen) || response.enabled !== true) return;
                useCrossPlayStore.getState().setCapabilitiesEnabled(true);
                this.startWorkers(gen);
            })
            .catch(() => {});
    }

    private startWorkers(gen: number): void {
        const signal = this.abortController?.signal;
        if (!signal || !this.identity) return;

        this.unsubscribePlayer = this.subscribe(() => this.handleLocalChange(gen));
        this.periodicTimer = setInterval(() => this.handlePeriodic(gen), REPORT_INTERVAL_MS);
        this.sendReport(gen);
        void this.runWatchLoop(gen, signal);
    }

    private handleLocalChange(gen: number): void {
        if (!this.isActive(gen)) return;
        const snapshot = this.getSnapshot();
        const signature = localSignature(snapshot);
        const meaningful = signature !== this.lastSignature || this.detectSeekJump(snapshot);
        this.lastSignature = signature;
        if (meaningful) this.scheduleReport(gen, DEBOUNCE_MS);
    }

    private detectSeekJump(snapshot: LocalPlaybackSnapshot): boolean {
        if (this.lastSentAtMs === 0) return false;
        const elapsed = snapshot.isPlaying ? Math.max(0, this.now() - this.lastSentAtMs) : 0;
        return Math.abs(snapshot.positionMs - (this.lastSentPositionMs + elapsed)) > SEEK_TOLERANCE_MS;
    }

    private scheduleReport(gen: number, delayMs: number): void {
        if (!this.isActive(gen)) return;
        if (this.debounceTimer !== null) clearTimeout(this.debounceTimer);
        this.debounceTimer = setTimeout(() => {
            this.debounceTimer = null;
            this.sendReport(gen);
        }, delayMs);
    }

    private handlePeriodic(gen: number): void {
        if (!this.isActive(gen)) return;
        const snapshot = this.getSnapshot();
        if (snapshot.isPlaying || this.now() - this.lastSentAtMs >= PAUSED_REFRESH_MS) {
            this.sendReport(gen);
        }
    }

    private sendReport(gen: number): void {
        if (!this.isActive(gen)) return;
        if (this.reportInFlight) {
            this.reportAgain = true;
            return;
        }

        const snapshot = this.getSnapshot();
        if (!isPositiveId(snapshot.fileId) || !this.identity) return;

        const request: ReportPlaybackStateRequest = {
            streamId: this.identity.streamId,
            deviceId: this.identity.deviceId,
            deviceName: this.deviceName,
            clientType: PlaybackClientType.PLAYBACK_CLIENT_TYPE_WEB,
            fileId: snapshot.fileId,
            songId: isPositiveId(snapshot.songId) ? snapshot.songId : undefined,
            positionMs: String(Math.max(0, Math.round(snapshot.positionMs))),
            isPlaying: snapshot.isPlaying,
            queue: buildPlaybackQueue(snapshot),
            clientSeq: nextClientSeq(this.storage),
            lastAppliedCommandId: this.lastAppliedCommandId,
        };

        this.reportInFlight = true;
        this.hasReported = true;
        this.lastSentPositionMs = snapshot.positionMs;
        this.lastSentAtMs = this.now();

        this.api
            .reportPlaybackState(request)
            .catch(() => undefined)
            .finally(() => {
                if (!this.isActive(gen)) return;
                this.reportInFlight = false;
                if (this.reportAgain) {
                    this.reportAgain = false;
                    this.scheduleReport(gen, 0);
                }
            });
    }

    private async runWatchLoop(gen: number, signal: AbortSignal): Promise<void> {
        let backoffMs = RECONNECT_MIN_MS;
        const deviceId = this.identity?.deviceId ?? '';

        while (this.isActive(gen) && !signal.aborted) {
            const startedAt = this.now();
            let receivedAny = false;
            await this.api
                .watchPlayback(
                    { deviceId },
                    (resp) => {
                        if (!this.isActive(gen) || signal.aborted) return;
                        receivedAny = true;
                        this.handleWatchEvent(resp, gen);
                    },
                    signal,
                )
                .catch(() => undefined);

            if (!this.isActive(gen) || signal.aborted) break;
            useCrossPlayStore.getState().setConnected(false);

            if (receivedAny && this.now() - startedAt >= RECONNECT_STABLE_RESET_MS) {
                backoffMs = RECONNECT_MIN_MS;
            }
            const jitterMs = Math.floor(Math.random() * RECONNECT_JITTER_MS);
            const delayMs = Math.min(RECONNECT_MAX_MS, backoffMs) + jitterMs;
            backoffMs = Math.min(RECONNECT_MAX_MS, backoffMs * 2);
            await sleep(delayMs, signal);
        }
    }

    private handleWatchEvent(resp: WatchPlaybackResponse, gen: number): void {
        const store = useCrossPlayStore.getState();
        store.setConnected(true);

        if (resp.snapshot) {
            store.applySnapshot(resp.snapshot.streams ?? []);
        } else if (resp.streamUpsert) {
            if (resp.streamUpsert.stream) store.upsertStream(resp.streamUpsert.stream);
        } else if (resp.streamRemoved) {
            store.removeStream(resp.streamRemoved.streamId);
        } else if (resp.command) {
            this.handleIncomingCommand(resp.command, gen);
        }
    }

    private handleIncomingCommand(command: PlaybackCommand, gen: number): void {
        if (!this.identity) return;
        const target = { deviceId: this.identity.deviceId, streamId: this.identity.streamId };
        executePlaybackCommand(command, target, {
            player: this.player,
            resolveQueue: this.resolveQueue,
            dedup: this.dedup,
            now: this.now,
        })
            .then((appliedId) => {
                if (!appliedId || !this.isActive(gen)) return;
                this.lastAppliedCommandId = appliedId;
                this.sendReport(gen);
            })
            .catch(() => {});
    }

    private stopSession(): void {
        this.generation += 1;
        this.abortController?.abort();
        this.abortController = null;

        if (this.debounceTimer !== null) {
            clearTimeout(this.debounceTimer);
            this.debounceTimer = null;
        }
        if (this.periodicTimer !== null) {
            clearInterval(this.periodicTimer);
            this.periodicTimer = null;
        }
        this.unsubscribePlayer?.();
        this.unsubscribePlayer = null;

        const shouldClose = this.hasReported;
        const identity = this.identity;
        this.identity = null;
        this.reportInFlight = false;
        this.reportAgain = false;
        this.hasReported = false;
        this.lastAppliedCommandId = '';
        this.lastSentPositionMs = 0;
        this.lastSentAtMs = 0;
        this.lastSignature = '';

        useCrossPlayStore.getState().resetSession();
        this.onSessionReset?.();

        if (shouldClose && identity) {
            this.api.closePlaybackStream({ streamId: identity.streamId, deviceId: identity.deviceId }).catch(() => {});
        }
    }
}
