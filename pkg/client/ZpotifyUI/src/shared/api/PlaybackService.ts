import { PlaybackAPI, ReportEventsRequest, ReportEventsResponse } from '@/app/api/zpotify';
import { BaseService } from '@/shared/api/BaseService.ts';

export class PlaybackService extends BaseService {
    ReportEvents(req: ReportEventsRequest): Promise<ReportEventsResponse> {
        return this.executeAuthApiCall((initReq) => PlaybackAPI.ReportEvents(req, initReq));
    }
}

export const playbackService = new PlaybackService();
