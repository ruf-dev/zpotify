package playback_api_impl

import (
	"context"

	"go.redsock.ru/rerrors"
	"google.golang.org/protobuf/types/known/timestamppb"

	"go.zpotify.ru/zpotify/internal/api/server/zpotify_api"
	"go.zpotify.ru/zpotify/internal/domain"
)

func (s *Impl) GetPlaybackHistory(
	ctx context.Context,
	req *zpotify_api.GetPlaybackHistory_Request,
) (*zpotify_api.GetPlaybackHistory_Response, error) {
	items, nextToken, err := s.stats.GetHistory(ctx, req.GetLimit(), req.GetPageToken())
	if err != nil {
		return nil, rerrors.Wrap(err, "error getting playback history")
	}

	protoItems := make([]*zpotify_api.PlaybackHistoryItem, 0, len(items))
	for _, item := range items {
		mapped := toProtoPlaybackHistoryItem(item)
		protoItems = append(protoItems, mapped)
	}

	response := &zpotify_api.GetPlaybackHistory_Response{
		Items:         protoItems,
		NextPageToken: nextToken,
	}
	return response, nil
}

func toProtoPlaybackHistoryItem(item domain.PlaybackHistoryItem) *zpotify_api.PlaybackHistoryItem {
	mapped := &zpotify_api.PlaybackHistoryItem{
		SessionId:   item.SessionId,
		ReporterId:  item.ReporterId,
		SongId:      item.SongId,
		FileId:      item.FileId,
		SongTitle:   item.SongTitle,
		ArtistNames: item.ArtistNames,
		ClientType:  zpotify_api.PlaybackClientType(item.ClientType),
		ListenedMs:  item.ListenedMs,
		PositionMs:  item.PositionMs,
		EndReason:   zpotify_api.PlaybackEndReason(item.EndReason),
		OccurredAt:  timestamppb.New(item.OccurredAt),
	}
	return mapped
}
