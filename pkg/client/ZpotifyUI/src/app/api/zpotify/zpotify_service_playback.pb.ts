/* eslint-disable */
// @ts-nocheck

/**
 * This file is a generated Typescript file for GRPC Gateway, DO NOT MODIFY
 */

import * as fm from "./fetch.pb";
import * as GoogleProtobufTimestamp from "./google/protobuf/timestamp.pb";

type Absent<T, K extends keyof T> = { [k in Exclude<keyof T, K>]?: undefined };

type OneOf<T> =
  | { [k in keyof T]?: undefined }
  | (keyof T extends infer K
      ? K extends string & keyof T
        ? { [k in K]: T[K] } & Absent<T, K>
        : never
      : never);

export enum PlaybackClientType {
  PLAYBACK_CLIENT_TYPE_UNSPECIFIED = "PLAYBACK_CLIENT_TYPE_UNSPECIFIED",
  PLAYBACK_CLIENT_TYPE_ANDROID = "PLAYBACK_CLIENT_TYPE_ANDROID",
  PLAYBACK_CLIENT_TYPE_WEB = "PLAYBACK_CLIENT_TYPE_WEB",
  PLAYBACK_CLIENT_TYPE_DESKTOP = "PLAYBACK_CLIENT_TYPE_DESKTOP",
}

export enum PlaybackCommandType {
  PLAYBACK_COMMAND_TYPE_UNSPECIFIED = "PLAYBACK_COMMAND_TYPE_UNSPECIFIED",
  PLAYBACK_COMMAND_TYPE_PLAY = "PLAYBACK_COMMAND_TYPE_PLAY",
  PLAYBACK_COMMAND_TYPE_PAUSE = "PLAYBACK_COMMAND_TYPE_PAUSE",
  PLAYBACK_COMMAND_TYPE_NEXT = "PLAYBACK_COMMAND_TYPE_NEXT",
  PLAYBACK_COMMAND_TYPE_PREVIOUS = "PLAYBACK_COMMAND_TYPE_PREVIOUS",
  PLAYBACK_COMMAND_TYPE_SEEK = "PLAYBACK_COMMAND_TYPE_SEEK",
  PLAYBACK_COMMAND_TYPE_PLAY_QUEUE = "PLAYBACK_COMMAND_TYPE_PLAY_QUEUE",
}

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

export type PlaybackQueueItem = {
  fileId?: string;
  songId?: string;
};

export type PlaybackQueue = {
  tracks?: PlaybackQueueItem[];
  currentIndex?: number;
  contextType?: string;
  contextId?: string;
};

export type PlaybackStream = {
  streamId?: string;
  deviceId?: string;
  deviceName?: string;
  clientType?: PlaybackClientType;
  fileId?: string;
  songId?: string;
  positionMs?: string;
  isPlaying?: boolean;
  queue?: PlaybackQueue;
  revision?: string;
  updatedAt?: GoogleProtobufTimestamp.Timestamp;
  isOnline?: boolean;
};

export type PlaybackCommand = {
  commandId?: string;
  targetStreamId?: string;
  targetDeviceId?: string;
  type?: PlaybackCommandType;
  positionMs?: string;
  queue?: PlaybackQueue;
  issuedAt?: GoogleProtobufTimestamp.Timestamp;
  expiresAt?: GoogleProtobufTimestamp.Timestamp;
};

export type PlaybackWatchSnapshot = {
  streams?: PlaybackStream[];
  serverTime?: GoogleProtobufTimestamp.Timestamp;
};

export type PlaybackStreamUpsert = {
  stream?: PlaybackStream;
};

export type PlaybackStreamRemoved = {
  streamId?: string;
};

export type PlaybackHeartbeat = Record<string, never>;

export type GetPlaybackCapabilitiesRequest = Record<string, never>;

export type GetPlaybackCapabilitiesResponse = {
  enabled?: boolean;
};

export type GetPlaybackCapabilities = Record<string, never>;

export type ReportPlaybackStateRequest = {
  streamId?: string;
  deviceId?: string;
  deviceName?: string;
  clientType?: PlaybackClientType;
  fileId?: string;
  songId?: string;
  positionMs?: string;
  isPlaying?: boolean;
  queue?: PlaybackQueue;
  clientSeq?: string;
  lastAppliedCommandId?: string;
};

export type ReportPlaybackStateResponse = {
  stream?: PlaybackStream;
  accepted?: boolean;
};

export type ReportPlaybackState = Record<string, never>;

export type ListPlaybackStreamsRequest = Record<string, never>;

export type ListPlaybackStreamsResponse = {
  streams?: PlaybackStream[];
  serverTime?: GoogleProtobufTimestamp.Timestamp;
};

export type ListPlaybackStreams = Record<string, never>;

export type WatchPlaybackRequest = {
  deviceId?: string;
};

type BaseWatchPlaybackResponse = {
};

export type WatchPlaybackResponse = BaseWatchPlaybackResponse &
  OneOf<{
    snapshot: PlaybackWatchSnapshot;
    streamUpsert: PlaybackStreamUpsert;
    streamRemoved: PlaybackStreamRemoved;
    command: PlaybackCommand;
    heartbeat: PlaybackHeartbeat;
  }>;

export type WatchPlayback = Record<string, never>;

export type SendPlaybackCommandRequest = {
  commandId?: string;
  targetStreamId?: string;
  type?: PlaybackCommandType;
  positionMs?: string;
  queue?: PlaybackQueue;
};

export type SendPlaybackCommandResponse = {
  command?: PlaybackCommand;
  delivered?: boolean;
};

export type SendPlaybackCommand = Record<string, never>;

export type ClosePlaybackStreamRequest = {
  streamId?: string;
  deviceId?: string;
};

export type ClosePlaybackStreamResponse = Record<string, never>;

export type ClosePlaybackStream = Record<string, never>;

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

export type PlaybackHistoryItem = {
  sessionId?: string;
  reporterId?: string;
  songId?: string;
  fileId?: string;
  songTitle?: string;
  artistNames?: string;
  clientType?: PlaybackClientType;
  listenedMs?: string;
  positionMs?: string;
  endReason?: PlaybackEndReason;
  occurredAt?: GoogleProtobufTimestamp.Timestamp;
};

export type GetPlaybackHistoryRequest = {
  limit?: number;
  pageToken?: string;
};

export type GetPlaybackHistoryResponse = {
  items?: PlaybackHistoryItem[];
  nextPageToken?: string;
};

export type GetPlaybackHistory = Record<string, never>;

export class PlaybackAPI {
  static ReportEvents(this:void, req: ReportEventsRequest, initReq?: fm.InitReq): Promise<ReportEventsResponse> {
    return fm.fetchRequest<ReportEventsResponse>(`/api/playback/events`, {...initReq, method: "POST", body: JSON.stringify(req, fm.replacer)});
  }
  static GetPlaybackCapabilities(this:void, req: GetPlaybackCapabilitiesRequest, initReq?: fm.InitReq): Promise<GetPlaybackCapabilitiesResponse> {
    return fm.fetchRequest<GetPlaybackCapabilitiesResponse>(`/api/playback/capabilities?${fm.renderURLSearchParams(req, [])}`, {...initReq, method: "GET"});
  }
  static ReportPlaybackState(this:void, req: ReportPlaybackStateRequest, initReq?: fm.InitReq): Promise<ReportPlaybackStateResponse> {
    return fm.fetchRequest<ReportPlaybackStateResponse>(`/api/playback/state/report`, {...initReq, method: "POST", body: JSON.stringify(req, fm.replacer)});
  }
  static ListPlaybackStreams(this:void, req: ListPlaybackStreamsRequest, initReq?: fm.InitReq): Promise<ListPlaybackStreamsResponse> {
    return fm.fetchRequest<ListPlaybackStreamsResponse>(`/api/playback/streams?${fm.renderURLSearchParams(req, [])}`, {...initReq, method: "GET"});
  }
  static WatchPlayback(this:void, req: WatchPlaybackRequest, entityNotifier?: fm.NotifyStreamEntityArrival<WatchPlaybackResponse>, initReq?: fm.InitReq): Promise<void> {
    return fm.fetchStreamingRequest<WatchPlaybackResponse>(`/api/playback/watch`, entityNotifier, {...initReq, method: "POST", body: JSON.stringify(req, fm.replacer)});
  }
  static SendPlaybackCommand(this:void, req: SendPlaybackCommandRequest, initReq?: fm.InitReq): Promise<SendPlaybackCommandResponse> {
    return fm.fetchRequest<SendPlaybackCommandResponse>(`/api/playback/command`, {...initReq, method: "POST", body: JSON.stringify(req, fm.replacer)});
  }
  static ClosePlaybackStream(this:void, req: ClosePlaybackStreamRequest, initReq?: fm.InitReq): Promise<ClosePlaybackStreamResponse> {
    return fm.fetchRequest<ClosePlaybackStreamResponse>(`/api/playback/stream/close`, {...initReq, method: "POST", body: JSON.stringify(req, fm.replacer)});
  }
  static GetPlaybackHistory(this:void, req: GetPlaybackHistoryRequest, initReq?: fm.InitReq): Promise<GetPlaybackHistoryResponse> {
    return fm.fetchRequest<GetPlaybackHistoryResponse>(`/api/playback/history`, {...initReq, method: "POST", body: JSON.stringify(req, fm.replacer)});
  }
}