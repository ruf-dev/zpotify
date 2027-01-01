import {
    ClosePlaybackStreamRequest,
    ClosePlaybackStreamResponse,
    GetPlaybackCapabilitiesResponse,
    GetPlaybackHistoryRequest,
    GetPlaybackHistoryResponse,
    NotifyStreamEntityArrival,
    PlaybackAPI,
    PlaybackStream,
    ReportEventsRequest,
    ReportEventsResponse,
    ReportPlaybackStateRequest,
    ReportPlaybackStateResponse,
    SendPlaybackCommandRequest,
    SendPlaybackCommandResponse,
    WatchPlaybackRequest,
    WatchPlaybackResponse,
} from '@/app/api/zpotify';
import { BaseService } from '@/shared/api/BaseService.ts';

export class PlaybackService extends BaseService {
    getPlaybackHistory(req: GetPlaybackHistoryRequest): Promise<GetPlaybackHistoryResponse> {
        return this.executeAuthApiCall((initReq) => PlaybackAPI.GetPlaybackHistory(req, initReq));
    }

    ReportEvents(req: ReportEventsRequest): Promise<ReportEventsResponse> {
        return this.executeAuthApiCall((initReq) => PlaybackAPI.ReportEvents(req, initReq));
    }

    getPlaybackCapabilities(): Promise<GetPlaybackCapabilitiesResponse> {
        return this.executeAuthApiCall((initReq) => PlaybackAPI.GetPlaybackCapabilities({}, initReq));
    }

    reportPlaybackState(req: ReportPlaybackStateRequest): Promise<ReportPlaybackStateResponse> {
        return this.executeAuthApiCall((initReq) => PlaybackAPI.ReportPlaybackState(req, initReq));
    }

    listPlaybackStreams(): Promise<PlaybackStream[]> {
        return this.executeAuthApiCall((initReq) =>
            PlaybackAPI.ListPlaybackStreams({}, initReq).then((response) => response.streams ?? []),
        );
    }

    watchPlayback(
        req: WatchPlaybackRequest,
        notifier: NotifyStreamEntityArrival<WatchPlaybackResponse>,
        signal?: AbortSignal,
    ): Promise<void> {
        return this.executeAuthApiCall((initReq) => PlaybackAPI.WatchPlayback(req, notifier, { ...initReq, signal }));
    }

    sendPlaybackCommand(req: SendPlaybackCommandRequest): Promise<SendPlaybackCommandResponse> {
        return this.executeAuthApiCall((initReq) => PlaybackAPI.SendPlaybackCommand(req, initReq));
    }

    closePlaybackStream(req: ClosePlaybackStreamRequest): Promise<ClosePlaybackStreamResponse> {
        return this.executeAuthApiCall((initReq) => PlaybackAPI.ClosePlaybackStream(req, initReq));
    }
}

export const playbackService = new PlaybackService();
