package domain

import "time"

type PlaybackHistoryItem struct {
	SessionId   string
	ReporterId  string
	SongId      int64
	FileId      int64
	SongTitle   string
	ArtistNames string
	ClientType  PlaybackClientType
	ListenedMs  uint64
	PositionMs  uint64
	EndReason   PlaybackEndReason
	OccurredAt  time.Time
}
