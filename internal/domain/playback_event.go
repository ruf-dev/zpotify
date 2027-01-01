package domain

import (
	"time"

	"github.com/google/uuid"
)

const playbackUnspecified = "unspecified"

type PlaybackEventType uint8

const (
	PlaybackEventTypeUnspecified PlaybackEventType = iota
	PlaybackEventTypeStarted
	PlaybackEventTypeProgress
	PlaybackEventTypeFinished
)

func (p PlaybackEventType) String() string {
	switch p {
	case PlaybackEventTypeStarted:
		return "started"
	case PlaybackEventTypeProgress:
		return "progress"
	case PlaybackEventTypeFinished:
		return "finished"
	default:
		return playbackUnspecified
	}
}

type PlaybackEndReason uint8

const (
	PlaybackEndReasonUnspecified PlaybackEndReason = iota
	PlaybackEndReasonCompleted
	PlaybackEndReasonTrackChanged
	PlaybackEndReasonPaused
	PlaybackEndReasonAppClosed
	PlaybackEndReasonError
	PlaybackEndReasonLogout
	PlaybackEndReasonSessionExpired
)

func (p PlaybackEndReason) String() string {
	switch p {
	case PlaybackEndReasonCompleted:
		return "completed"
	case PlaybackEndReasonTrackChanged:
		return "track_changed"
	case PlaybackEndReasonPaused:
		return "paused"
	case PlaybackEndReasonAppClosed:
		return "app_closed"
	case PlaybackEndReasonError:
		return "error"
	case PlaybackEndReasonLogout:
		return "logout"
	case PlaybackEndReasonSessionExpired:
		return "session_expired"
	default:
		return playbackUnspecified
	}
}

type PlaybackClientType uint8

const (
	PlaybackClientTypeUnspecified PlaybackClientType = iota
	PlaybackClientTypeAndroid
	PlaybackClientTypeWeb
	PlaybackClientTypeDesktop
)

func (p PlaybackClientType) String() string {
	switch p {
	case PlaybackClientTypeAndroid:
		return "android"
	case PlaybackClientTypeWeb:
		return "web"
	case PlaybackClientTypeDesktop:
		return "desktop"
	default:
		return playbackUnspecified
	}
}

type PlaybackSourceType uint8

const (
	PlaybackSourceTypeUnspecified PlaybackSourceType = iota
	PlaybackSourceTypeFavorites
	PlaybackSourceTypePlaylist
	PlaybackSourceTypeAlbum
	PlaybackSourceTypeArtist
	PlaybackSourceTypeSearch
	PlaybackSourceTypeFeed
	PlaybackSourceTypeDownloads
	PlaybackSourceTypeExternal
)

func (p PlaybackSourceType) String() string {
	switch p {
	case PlaybackSourceTypeFavorites:
		return "favorites"
	case PlaybackSourceTypePlaylist:
		return "playlist"
	case PlaybackSourceTypeAlbum:
		return "album"
	case PlaybackSourceTypeArtist:
		return "artist"
	case PlaybackSourceTypeSearch:
		return "search"
	case PlaybackSourceTypeFeed:
		return "feed"
	case PlaybackSourceTypeDownloads:
		return "downloads"
	case PlaybackSourceTypeExternal:
		return "external"
	default:
		return playbackUnspecified
	}
}

type PlaybackResultStatus uint8

const (
	PlaybackResultStatusUnspecified PlaybackResultStatus = iota
	PlaybackResultStatusAccepted
	PlaybackResultStatusRetryLater
	PlaybackResultStatusRejected
)

type PlaybackEventResult struct {
	EventId string
	Status  PlaybackResultStatus
}

type PlaybackEvent struct {
	EventId               string
	ReporterUuid          uuid.UUID
	SessionUuid           uuid.UUID
	Revision              uint32
	UserId                int64
	Type                  PlaybackEventType
	SongId                int64
	FileId                int64
	SongTitle             string
	ArtistNames           string
	ArtistUuids           []uuid.UUID
	SourceType            PlaybackSourceType
	SourceId              string
	ListenedMs            uint64
	PositionMs            uint64
	DurationMs            uint64
	EndReason             PlaybackEndReason
	ClientType            PlaybackClientType
	ClientVersion         string
	TimezoneOffsetMinutes int32
	OccurredAt            time.Time
	ReceivedAt            time.Time
	SchemaVersion         uint32
}
