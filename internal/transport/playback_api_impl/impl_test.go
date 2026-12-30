package playback_api_impl

import (
	"testing"

	"github.com/stretchr/testify/require"

	"go.zpotify.ru/zpotify/internal/domain"
)

func Test_PlaybackMapper_OptionalQueueRoundTrip(t *testing.T) {
	songId := int64(33)
	queue := &domain.PlaybackQueue{Tracks: []domain.PlaybackQueueItem{{FileId: 12, SongId: &songId}, {FileId: 13}}, CurrentIndex: 1, ContextType: "playlist", ContextId: "abc"}
	result := queueFromProto(queueToProto(queue))
	require.Equal(t, queue, result)
	require.Nil(t, queueFromProto(nil))
	require.Nil(t, queueToProto(nil))
}
