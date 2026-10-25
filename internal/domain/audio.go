package domain

import (
	"time"

	"github.com/google/uuid"

	"go.zpotify.ru/zpotify/internal/storage/pg/generated/songs_q"
)

type AddAudio struct {
	UniqueFileId string
	TgFileId     string
	AddedByTgId  int64
	Title        string
	Author       string
	Duration     time.Duration
}

type FileMeta struct {
	Id int64
	File
	AddedById int64
	StorageId uuid.UUID
}

type SaveFileCode int64

const (
	SaveFileCodeUnknown SaveFileCode = iota
	SaveFileCodeOk                   = iota
	SaveFileCodeAlreadyExists
	SaveFileCodeUserNotAllowed
)

type SaveFileMetaResp struct {
	Code SaveFileCode
}

type TgFile struct {
	UniqueFileId string
	FileId       string
	FilePath     string
	SizeBytes    int64
}

type File struct {
	FilePath    string
	SizeBytes   int64
	Duration    time.Duration
	Verified    bool
	ContentHash string
}

const GlobalPlaylistUuid = "00000000-0000-0000-0000-000000000000"

type ListSongs struct {
	ListSongsFilters

	Limit  uint64
	Offset uint64

	OrderBy    SongsOrderBy
	Desc       bool
	RandomHash *uint64
}

type ListSongsFilters struct {
	// PlaylistUuid is empty for the global queue (see GlobalPlaylistUuid).
	PlaylistUuid string
	// UserId scopes the query to songs in playlists that are public or that
	// this user has access to.
	UserId int64
}

type ListFileMeta struct {
	NoSizeBytesFilter bool

	Offset uint64
	Limit  uint64
}

type SongsOrderBy int

const (
	SongsOrderByOrderNumber SongsOrderBy = iota
	SongsOrderByCreatedAt
)

type SongBase struct {
	Id            int64
	Title         string
	Duration      time.Duration
	FilePath      string
	FileId        int64
	CoverFilePath string
}

type Song struct {
	SongBase
	FileMeta
	Artists []ArtistsBase
	Tags    []SongTag
	// Score is the full-text search relevance rank. Only populated by
	// SongStorage.SearchByTitle / AudioService.Search - zero everywhere else.
	Score float64
	// ContainerPlaylist is the album/playlist this track was resolved into
	// for the requesting user (album preferred over a plain playlist, and
	// only ones the user can access). Nil if the track isn't in any
	// playlist/album the user can see. Only populated by
	// SongStorage.SearchByTitle / AudioService.Search - nil everywhere else.
	ContainerPlaylist *ContainerPlaylist
}

// ContainerPlaylist identifies the playlist/album a search-result track was
// resolved into. See Song.ContainerPlaylist.
type ContainerPlaylist struct {
	Uuid    string
	Name    string
	IsAlbum bool
}

type SongTag struct {
	Kind  songs_q.SongTagKind
	Value string
}

type ArtistsBase struct {
	Uuid      string    `json:"uuid"`
	Name      string    `json:"name"`
	Liked     bool      `json:"liked"`
	CreatedAt time.Time `json:"-"`
}

type SongsList struct {
	Songs []Song
	Total uint16
}

type ListArtists struct {
	Uuid      []string
	Name      []string
	Search    *string
	Limit     uint64
	Offset    uint64
	UserId    int64
	OnlyLiked bool
}

type SeekFile struct {
	UniqueId string
	Offset   int64
	Limit    int64
}

type CreateSong struct {
	songs_q.CreateSongParams
	ArtistUuids []string
	Tags        []SongTag
}

type UpdateSong struct {
	Id          int64
	Title       string
	ArtistUuids []string
	Tags        []SongTag
}

type SearchSongsParams struct {
	Query  string
	Limit  uint64
	Offset uint64
	// UserId scopes the container-playlist resolution to playlists that are
	// public or that this user has access to.
	UserId int64
}

type ListUploadedFiles struct {
	TemporaryOnly bool
}

type ImageFileScope int

const (
	ImageFileScopeAll ImageFileScope = iota
	ImageFileScopePending
	ImageFileScopeInstalled
)

type SearchImageFiles struct {
	// UserId owns the pending (tmp/<user>) files; installed files are not owner-scoped.
	UserId int64
	// Query is a case-insensitive path substring; empty matches everything.
	Query string
	Scope ImageFileScope
	// Extensions are lowercase with the leading dot.
	Extensions []string

	Limit  uint64
	Offset uint64
}

type ImageFile struct {
	Id        int64
	Path      string
	SizeBytes int64
	IsPending bool
}

type SongFile struct {
	Id   int64
	Path string
}

type FoundFileByHash struct {
	Hash   string
	FileId int64
	SongId *int64
}

type FoundSongByFileId struct {
	FileId int64
	SongId int64
}
