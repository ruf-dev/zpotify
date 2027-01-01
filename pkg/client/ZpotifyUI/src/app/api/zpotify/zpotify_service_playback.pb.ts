/* eslint-disable */
// @ts-nocheck

/**
 * This file is a generated Typescript file for GRPC Gateway, DO NOT MODIFY
 */

import * as fm from "./fetch.pb";
import * as GoogleProtobufTimestamp from "./google/protobuf/timestamp.pb";


export enum PlaybackEventType {
  PLAYBACK_EVENT_TYPE_UNSPECIFIED = "PLAYBACK_EVENT_TYPE_UNSPECIFIED",
  PLAYBACK_EVENT_TYPE_STARTED = "PLAYBACK_EVENT_TYPE_STARTED",
  PLAYBACK_EVENT_TYPE_PROGRESS = "PLAYBACK_EVENT_TYPE_PROGRESS",
  PLAYBACK_EVENT_TYPE_FINISHED = "PLAYBACK_EVENT_TYPE_FINISHED",
}

export enum PlaybackEndReason {
  PLAYBACK_END_REASON_UNSPECIFIED = "PLAYBACK_END_REASON_UNSPECIFIED",
  PLAYBACK_END_REASON_COMPLETED = "PLAYBACK_END_REASON_COMPLETED",
  PLAYBACK_END_REASON_TRACK_CHANGED = "PLAYBACK_END_REASON_TRACK_CHANGED",
  PLAYBACK_END_REASON_PAUSED = "PLAYBACK_END_REASON_PAUSED",
  PLAYBACK_END_REASON_APP_CLOSED = "PLAYBACK_END_REASON_APP_CLOSED",
  PLAYBACK_END_REASON_ERROR = "PLAYBACK_END_REASON_ERROR",
  PLAYBACK_END_REASON_LOGOUT = "PLAYBACK_END_REASON_LOGOUT",
  PLAYBACK_END_REASON_SESSION_EXPIRED = "PLAYBACK_END_REASON_SESSION_EXPIRED",
}

export enum PlaybackClientType {
  PLAYBACK_CLIENT_TYPE_UNSPECIFIED = "PLAYBACK_CLIENT_TYPE_UNSPECIFIED",
  PLAYBACK_CLIENT_TYPE_ANDROID = "PLAYBACK_CLIENT_TYPE_ANDROID",
  PLAYBACK_CLIENT_TYPE_WEB = "PLAYBACK_CLIENT_TYPE_WEB",
}

export enum PlaybackSourceType {
  PLAYBACK_SOURCE_TYPE_UNSPECIFIED = "PLAYBACK_SOURCE_TYPE_UNSPECIFIED",
  PLAYBACK_SOURCE_TYPE_FAVORITES = "PLAYBACK_SOURCE_TYPE_FAVORITES",
  PLAYBACK_SOURCE_TYPE_PLAYLIST = "PLAYBACK_SOURCE_TYPE_PLAYLIST",
  PLAYBACK_SOURCE_TYPE_ALBUM = "PLAYBACK_SOURCE_TYPE_ALBUM",
  PLAYBACK_SOURCE_TYPE_ARTIST = "PLAYBACK_SOURCE_TYPE_ARTIST",
  PLAYBACK_SOURCE_TYPE_SEARCH = "PLAYBACK_SOURCE_TYPE_SEARCH",
  PLAYBACK_SOURCE_TYPE_FEED = "PLAYBACK_SOURCE_TYPE_FEED",
  PLAYBACK_SOURCE_TYPE_DOWNLOADS = "PLAYBACK_SOURCE_TYPE_DOWNLOADS",
  PLAYBACK_SOURCE_TYPE_EXTERNAL = "PLAYBACK_SOURCE_TYPE_EXTERNAL",
}

export enum PlaybackResultStatus {
  PLAYBACK_RESULT_STATUS_UNSPECIFIED = "PLAYBACK_RESULT_STATUS_UNSPECIFIED",
  PLAYBACK_RESULT_STATUS_ACCEPTED = "PLAYBACK_RESULT_STATUS_ACCEPTED",
  PLAYBACK_RESULT_STATUS_RETRY_LATER = "PLAYBACK_RESULT_STATUS_RETRY_LATER",
  PLAYBACK_RESULT_STATUS_REJECTED = "PLAYBACK_RESULT_STATUS_REJECTED",
}

export type PlaybackEvent = {
  eventId?: string;
  reporterId?: string;
  sessionId?: string;
  revision?: number;
  type?: PlaybackEventType;
  songId?: string;
  fileId?: string;
  songTitle?: string;
  artistNames?: string;
  artistUuids?: string[];
  sourceType?: PlaybackSourceType;
  sourceId?: string;
  listenedMs?: string;
  positionMs?: string;
  durationMs?: string;
  endReason?: PlaybackEndReason;
  clientType?: PlaybackClientType;
  clientVersion?: string;
  timezoneOffsetMinutes?: number;
  occurredAt?: GoogleProtobufTimestamp.Timestamp;
  schemaVersion?: number;
};

export type PlaybackEventResult = {
  eventId?: string;
  status?: PlaybackResultStatus;
};

export type ReportEventsRequest = {
  events?: PlaybackEvent[];
};

export type ReportEventsResponse = {
  results?: PlaybackEventResult[];
};

export type ReportEvents = Record<string, never>;

export class PlaybackAPI {
  static ReportEvents(this:void, req: ReportEventsRequest, initReq?: fm.InitReq): Promise<ReportEventsResponse> {
    return fm.fetchRequest<ReportEventsResponse>(`/api/playback/events`, {...initReq, method: "POST", body: JSON.stringify(req, fm.replacer)});
  }
}