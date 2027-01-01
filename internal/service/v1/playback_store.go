package v1

import (
	"container/list"
	"sync"

	"go.zpotify.ru/zpotify/internal/domain"
)

const playbackMaxEntries = 10000
const playbackMaxUserEntries = 16

func clonePlaybackQueue(queue *domain.PlaybackQueue) *domain.PlaybackQueue {
	if queue == nil {
		return nil
	}
	copied := *queue
	copied.Tracks = append([]domain.PlaybackQueueItem(nil), queue.Tracks...)
	for idx := range copied.Tracks {
		if copied.Tracks[idx].SongId != nil {
			songId := *copied.Tracks[idx].SongId
			copied.Tracks[idx].SongId = &songId
		}
	}
	return &copied
}
func clonePlaybackStream(stream domain.PlaybackStream) domain.PlaybackStream {
	stream.Queue = clonePlaybackQueue(stream.Queue)
	if stream.SongId != nil {
		songId := *stream.SongId
		stream.SongId = &songId
	}
	return stream
}

type PlaybackStoreKey struct {
	UserId   int64
	StreamId string
}
type playbackStoreEntry struct {
	key    PlaybackStoreKey
	stream domain.PlaybackStream
}
type PlaybackStreamStore interface {
	Get(key PlaybackStoreKey) (domain.PlaybackStream, bool)
	Upsert(key PlaybackStoreKey, stream domain.PlaybackStream) []PlaybackStoreKey
	Delete(key PlaybackStoreKey) bool
	List(userId int64) []domain.PlaybackStream
}
type PlaybackStreamStoreImpl struct {
	mu                         sync.Mutex
	entries                    map[PlaybackStoreKey]*list.Element
	lru                        *list.List
	maxEntries, maxUserEntries int
}

func NewPlaybackStreamStore() *PlaybackStreamStoreImpl {
	return newPlaybackStreamStore(playbackMaxEntries, playbackMaxUserEntries)
}
func newPlaybackStreamStore(maxEntries, maxUserEntries int) *PlaybackStreamStoreImpl {
	return &PlaybackStreamStoreImpl{entries: make(map[PlaybackStoreKey]*list.Element), lru: list.New(), maxEntries: maxEntries, maxUserEntries: maxUserEntries}
}
func (s *PlaybackStreamStoreImpl) Get(key PlaybackStoreKey) (domain.PlaybackStream, bool) {
	s.mu.Lock()
	defer s.mu.Unlock()
	elem, ok := s.entries[key]
	if !ok {
		return domain.PlaybackStream{}, false
	}
	s.lru.MoveToFront(elem)
	entry, ok := elem.Value.(playbackStoreEntry)
	if !ok {
		return domain.PlaybackStream{}, false
	}
	return clonePlaybackStream(entry.stream), true
}
func (s *PlaybackStreamStoreImpl) Upsert(key PlaybackStoreKey, stream domain.PlaybackStream) []PlaybackStoreKey {
	s.mu.Lock()
	defer s.mu.Unlock()
	stream = clonePlaybackStream(stream)
	if elem, ok := s.entries[key]; ok {
		elem.Value = playbackStoreEntry{key: key, stream: stream}
		s.lru.MoveToFront(elem)
		return nil
	}
	entry := playbackStoreEntry{key: key, stream: stream}
	elem := s.lru.PushFront(entry)
	s.entries[key] = elem
	var removed []PlaybackStoreKey
	count := 0
	for item := s.lru.Front(); item != nil; item = item.Next() {
		entry, ok := item.Value.(playbackStoreEntry)
		if ok && entry.key.UserId == key.UserId {
			count++
		}
	}
	if count > s.maxUserEntries {
		for item := s.lru.Back(); item != nil; item = item.Prev() {
			entry, ok := item.Value.(playbackStoreEntry)
			if ok && entry.key.UserId == key.UserId {
				removed = append(removed, entry.key)
				delete(s.entries, entry.key)
				s.lru.Remove(item)
				break
			}
		}
	}
	if s.lru.Len() > s.maxEntries {
		item := s.lru.Back()
		entry, ok := item.Value.(playbackStoreEntry)
		if ok {
			removed = append(removed, entry.key)
			delete(s.entries, entry.key)
			s.lru.Remove(item)
		}
	}
	return removed
}
func (s *PlaybackStreamStoreImpl) Delete(key PlaybackStoreKey) bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	elem, ok := s.entries[key]
	if ok {
		delete(s.entries, key)
		s.lru.Remove(elem)
	}
	return ok
}
func (s *PlaybackStreamStoreImpl) List(userId int64) []domain.PlaybackStream {
	s.mu.Lock()
	defer s.mu.Unlock()
	var streams []domain.PlaybackStream
	for _, elem := range s.entries {
		entry, ok := elem.Value.(playbackStoreEntry)
		if ok && entry.key.UserId == userId {
			streams = append(streams, clonePlaybackStream(entry.stream))
		}
	}
	return streams
}
