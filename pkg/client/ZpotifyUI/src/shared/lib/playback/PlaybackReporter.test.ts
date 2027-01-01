import { beforeEach, afterEach, describe, expect, it, vi } from 'vitest';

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
import { Errors, ServiceError, WithCode, WithIsNonRetryable } from '@/shared/api/Errors.ts';
import { PlaybackReporter, PlaybackEventsApi, PlaybackTrackMetadata } from '@/shared/lib/playback/PlaybackReporter.ts';

const accountId = '11111111-1111-1111-1111-111111111111';
const outboxKey = `zpotify-playback-outbox-v1:${accountId}`;
const reporterKey = `zpotify-playback-reporter-v1:${accountId}`;

function makeTrack(): PlaybackTrackMetadata {
    return {
        filePath: '/files/midnight.mp3',
        songId: '101',
        fileId: '202',
        title: 'Midnight Signal',
        artistNames: 'Neon Echo',
        artistUuids: ['33333333-3333-3333-3333-333333333333'],
        sourceType: PlaybackSourceType.PLAYBACK_SOURCE_TYPE_FAVORITES,
        sourceId: 'liked',
    };
}

function acceptedResponse(req: ReportEventsRequest): ReportEventsResponse {
    const results = (req.events ?? []).map((event) => ({
        eventId: event.eventId,
        status: PlaybackResultStatus.PLAYBACK_RESULT_STATUS_ACCEPTED,
    }));
    return { results };
}

function makeApi() {
    const report = vi.fn<(req: ReportEventsRequest) => Promise<ReportEventsResponse>>();
    report.mockImplementation((req) => Promise.resolve(acceptedResponse(req)));
    const api: PlaybackEventsApi = { ReportEvents: report };
    return { api, report };
}

function makeReporter(api: PlaybackEventsApi, getAccount: () => string | null = () => accountId) {
    const reporter = new PlaybackReporter({ api, storage: window.localStorage, now: () => 1800000 });
    reporter.configure(getAccount);
    return reporter;
}

function storedEvents(key = outboxKey): PlaybackEvent[] {
    const raw = window.localStorage.getItem(key);
    return raw ? JSON.parse(raw) : [];
}

describe('PlaybackReporter', () => {
    beforeEach(() => {
        window.localStorage.clear();
        vi.useFakeTimers();
    });

    afterEach(() => {
        vi.useRealTimers();
    });

    it('emits started and 30-second progress with increasing revisions', async () => {
        const { api, report } = makeApi();
        const reporter = makeReporter(api);
        reporter.start(makeTrack(), 0, 120000);
        await reporter.flush();
        for (const position of [1000, 6000, 11000, 16000, 21000, 26000, 31000]) {
            reporter.progress(position, 120000, true, false);
        }
        await reporter.flush();

        expect(report).toHaveBeenCalledTimes(2);
        const first = report.mock.calls[0][0].events?.[0];
        const second = report.mock.calls[1][0].events?.[0];
        expect(first?.type).toBe(PlaybackEventType.PLAYBACK_EVENT_TYPE_STARTED);
        expect(first?.revision).toBe(1);
        expect(second?.type).toBe(PlaybackEventType.PLAYBACK_EVENT_TYPE_PROGRESS);
        expect(second?.revision).toBe(2);
        expect(second?.listenedMs).toBe('31000');
        expect(second?.sessionId).toBe(first?.sessionId);
        expect(second?.eventId).toBe(`${first?.reporterId}:${first?.sessionId}:2`);
    });

    it('excludes buffering and seek jumps and does not emit finished on pause', async () => {
        const { api, report } = makeApi();
        const reporter = makeReporter(api);
        reporter.start(makeTrack(), 0, 120000);
        reporter.progress(1000, 120000, true, true);
        reporter.progress(5000, 120000, true, false);
        reporter.progress(10000, 120000, true, false);
        reporter.progress(90000, 120000, true, false);
        reporter.pause(90000, 120000);
        reporter.start(makeTrack(), 90000, 120000);
        reporter.progress(92000, 120000, true, false);
        reporter.pause(92000, 120000);
        reporter.finish(PlaybackEndReason.PLAYBACK_END_REASON_TRACK_CHANGED);
        await reporter.flush();

        const events = report.mock.calls[0][0].events ?? [];
        expect(events).toHaveLength(2);
        const finished = events[1];
        expect(finished?.type).toBe(PlaybackEventType.PLAYBACK_EVENT_TYPE_FINISHED);
        expect(finished?.revision).toBe(2);
        expect(finished?.listenedMs).toBe('11000');
        expect(finished?.endReason).toBe(PlaybackEndReason.PLAYBACK_END_REASON_TRACK_CHANGED);
        expect(new Set(events.map((event) => event.sessionId)).size).toBe(1);
    });

    it('retains failed events locally and retries with real exponential backoff', async () => {
        const { api, report } = makeApi();
        report.mockRejectedValue(new Error('offline'));
        const reporter = makeReporter(api);
        reporter.start(makeTrack(), 0, 120000);

        await vi.advanceTimersByTimeAsync(0);
        expect(report).toHaveBeenCalledTimes(1);
        expect(storedEvents()).toHaveLength(1);

        await vi.advanceTimersByTimeAsync(999);
        expect(report).toHaveBeenCalledTimes(1);
        await vi.advanceTimersByTimeAsync(1);
        expect(report).toHaveBeenCalledTimes(2);

        await vi.advanceTimersByTimeAsync(1999);
        expect(report).toHaveBeenCalledTimes(2);
        await vi.advanceTimersByTimeAsync(1);
        expect(report).toHaveBeenCalledTimes(3);

        report.mockImplementation((req) => Promise.resolve(acceptedResponse(req)));
        await vi.advanceTimersByTimeAsync(3999);
        expect(report).toHaveBeenCalledTimes(3);
        await vi.advanceTimersByTimeAsync(1);
        expect(report).toHaveBeenCalledTimes(4);
        expect(storedEvents()).toHaveLength(0);
    });

    it('drops non-retryable HTTP failures without retrying forever', async () => {
        const { api, report } = makeApi();
        report.mockRejectedValue(new ServiceError(WithIsNonRetryable(true), WithCode(Errors.INVALID_ARGUMENT)));
        const reporter = makeReporter(api);
        reporter.start(makeTrack(), 0, 120000);

        await vi.advanceTimersByTimeAsync(0);
        expect(storedEvents()).toHaveLength(0);
        await vi.advanceTimersByTimeAsync(120000);
        expect(report).toHaveBeenCalledTimes(1);
    });

    it('drops permanently rejected events without retrying', async () => {
        const { api, report } = makeApi();
        report.mockImplementation((req) => {
            const results = (req.events ?? []).map((event) => ({
                eventId: event.eventId,
                status: PlaybackResultStatus.PLAYBACK_RESULT_STATUS_REJECTED,
            }));
            return Promise.resolve({ results });
        });
        const reporter = makeReporter(api);
        reporter.start(makeTrack(), 0, 120000);
        await reporter.flush();
        await vi.runAllTimersAsync();

        expect(storedEvents()).toHaveLength(0);
        expect(report).toHaveBeenCalledTimes(1);
    });

    it('restores reporter identity and pending events after reload', async () => {
        const { api, report } = makeApi();
        const first = makeReporter(api);
        first.start(makeTrack(), 0, 120000);
        const reporterId = storedEvents()[0]?.reporterId;

        const second = makeReporter(api);
        second.start({ ...makeTrack(), filePath: '/files/other.mp3' }, 0, 120000);
        await second.flush();

        expect(report.mock.calls[0][0].events?.[0]?.reporterId).toBe(reporterId);
        expect(report).toHaveBeenCalledTimes(1);
        const events = report.mock.calls[0][0].events ?? [];
        expect(events.map((event) => event.revision)).toEqual([1, 1]);
        expect(new Set(events.map((event) => event.sessionId)).size).toBe(2);
    });

    it('clears outbox on reset while keeping stable reporter identity', async () => {
        const { api } = makeApi();
        const reporter = makeReporter(api);
        reporter.start(makeTrack(), 0, 120000);
        const reporterId = storedEvents()[0]?.reporterId;
        reporter.reset();

        expect(storedEvents()).toHaveLength(0);
        expect(window.localStorage.getItem(reporterKey)).toBe(reporterId);
        const next = makeReporter(api);
        next.start(makeTrack(), 0, 120000);
        expect(storedEvents()[0]?.reporterId).toBe(reporterId);
        expect(storedEvents()[0]?.sessionId).toBeDefined();
    });

    it('emits only integer millisecond strings in API payloads', async () => {
        const { api, report } = makeApi();
        const reporter = makeReporter(api);
        reporter.start(makeTrack(), 12.34, 123456.789);
        reporter.progress(1234.56, 123456.789, true, false);
        reporter.finish(PlaybackEndReason.PLAYBACK_END_REASON_TRACK_CHANGED);
        await reporter.flush();

        const events = report.mock.calls[0][0].events ?? [];
        expect(events).toHaveLength(2);
        for (const event of events) {
            expect(event.listenedMs).toMatch(/^\d+$/);
            expect(event.positionMs).toMatch(/^\d+$/);
            expect(event.durationMs).toBe('123457');
        }
        expect(events[0]?.positionMs).toBe('12');
        expect(events[1]?.positionMs).toBe('1235');
        expect(events[1]?.listenedMs).toBe('1222');
    });

    it('drains more than one batch and shares concurrent flush promises', async () => {
        const pending: PlaybackEvent[] = Array.from({ length: 205 }, (_, index) => ({
            eventId: `event-${index}`,
            reporterId: accountId,
            sessionId: '33333333-3333-3333-3333-333333333333',
            revision: index + 1,
            type: PlaybackEventType.PLAYBACK_EVENT_TYPE_STARTED,
            songId: '101',
            fileId: '202',
            songTitle: 'Track',
            artistNames: 'Artist',
            artistUuids: [],
            sourceType: PlaybackSourceType.PLAYBACK_SOURCE_TYPE_FAVORITES,
            sourceId: 'liked',
            listenedMs: '0',
            positionMs: '0',
            durationMs: '1000',
            endReason: PlaybackEndReason.PLAYBACK_END_REASON_UNSPECIFIED,
            clientType: PlaybackClientType.PLAYBACK_CLIENT_TYPE_WEB,
            clientVersion: 'test',
            timezoneOffsetMinutes: 0,
            occurredAt: new Date(1800000).toISOString() as PlaybackEvent['occurredAt'],
            schemaVersion: 1,
        }));
        window.localStorage.setItem(outboxKey, JSON.stringify(pending));

        const { api, report } = makeApi();
        const reporter = makeReporter(api);
        const first = reporter.flush();
        const second = reporter.flush();
        expect(first).toBe(second);

        await first;
        expect(report).toHaveBeenCalledTimes(3);
        expect((report.mock.calls[0][0].events ?? []).length).toBe(100);
        expect((report.mock.calls[1][0].events ?? []).length).toBe(100);
        expect((report.mock.calls[2][0].events ?? []).length).toBe(5);
        expect(storedEvents()).toHaveLength(0);
    });

    it('does not wipe another account persisted outbox when account changes', async () => {
        const otherAccount = '22222222-2222-2222-2222-222222222222';
        let currentAccount = accountId;
        const { api } = makeApi();
        const reporter = makeReporter(api, () => currentAccount);
        reporter.start(makeTrack(), 0, 120000);
        expect(storedEvents(outboxKey)).toHaveLength(1);

        currentAccount = otherAccount;
        reporter.resume();
        expect(storedEvents(outboxKey)).toHaveLength(1);
        expect(storedEvents(`zpotify-playback-outbox-v1:${otherAccount}`)).toHaveLength(0);
    });
});
