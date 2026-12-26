package domain

import "time"

const (
	TorrentCachedFileKindAudio    = "audio"
	TorrentCachedFileKindVideo    = "video"
	TorrentCachedFileKindImage    = "image"
	TorrentCachedFileKindBook     = "book"
	TorrentCachedFileKindSoftware = "software"
	TorrentCachedFileKindOther    = "other"
)

const (
	TorrentFetchJobStatusPending = "pending"
	TorrentFetchJobStatusRunning = "running"
	TorrentFetchJobStatusDone    = "done"
	TorrentFetchJobStatusFailed  = "failed"
)

type TorrentCache struct {
	Id             int64
	DedupKey       string
	InfoHash       string
	Name           string
	TotalSize      int64
	IsPrivate      bool
	Trackers       []string
	TorrentFile    []byte
	HasTorrentFile bool
	MagnetUri      string
	SourceIndexer  string
	SourceGuid     string
	DownloadUrl    string
	Seeders        int64
	PublishedAt    time.Time
	FileKinds      []string
	CreatedAt      time.Time
}

type TorrentCachedFile struct {
	Id        int64
	TorrentId int64
	Path      string
	SizeBytes int64
	Kind      string
	Extension string
}

type TorrentFetchJob struct {
	Id        int64
	DedupKey  string
	TorrentId int64
	Status    string
	Attempts  int32
	Error     string
	CreatedAt time.Time
	UpdatedAt time.Time
}
