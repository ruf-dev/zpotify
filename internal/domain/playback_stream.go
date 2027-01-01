package domain

import "time"

type PlaybackCommandType int32

const (
	PlaybackClientWeb     PlaybackClientType = PlaybackClientTypeWeb
	PlaybackClientAndroid PlaybackClientType = PlaybackClientTypeAndroid
	PlaybackClientDesktop PlaybackClientType = PlaybackClientTypeDesktop
)
const (
	PlaybackCommandPlay      PlaybackCommandType = 1
	PlaybackCommandPause     PlaybackCommandType = 2
	PlaybackCommandNext      PlaybackCommandType = 3
	PlaybackCommandPrevious  PlaybackCommandType = 4
	PlaybackCommandSeek      PlaybackCommandType = 5
	PlaybackCommandPlayQueue PlaybackCommandType = 6
)

type PlaybackQueueItem struct {
	FileId int64
	SongId *int64
}
type PlaybackQueue struct {
	Tracks                 []PlaybackQueueItem
	CurrentIndex           uint32
	ContextType, ContextId string
}
type PlaybackStream struct {
	StreamId, DeviceId, DeviceName string
	ClientType                     PlaybackClientType
	FileId                         int64
	SongId                         *int64
	PositionMs                     int64
	IsPlaying                      bool
	Queue                          *PlaybackQueue
	Revision                       uint64
	UpdatedAt                      time.Time
	IsOnline                       bool
	ClientSeq                      uint64
}
type PlaybackReport struct {
	Stream               PlaybackStream
	LastAppliedCommandId string
}
type PlaybackCommand struct {
	CommandId, TargetStreamId, TargetDeviceId string
	Type                                      PlaybackCommandType
	PositionMs                                *int64
	Queue                                     *PlaybackQueue
	IssuedAt, ExpiresAt                       time.Time
}
type PlaybackWatchEvent struct {
	Snapshot        []PlaybackStream
	ServerTime      time.Time
	IsSnapshot      bool
	Stream          *PlaybackStream
	RemovedStreamId string
	Command         *PlaybackCommand
	Heartbeat       bool
}
