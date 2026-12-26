package v1

import (
	"bytes"
	"context"

	"github.com/anacrolix/torrent"

	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/log"
)

func (s *TorrentService) cacheTorrentBytes(ctx context.Context, torrentFileBytes []byte) {
	source := domain.TorrentCache{}
	_, err := s.torrentCache.UpsertFromTorrentBytes(ctx, torrentFileBytes, source)
	if err != nil {
		log.Warn(ctx).Err(err).Msg("failed to cache submitted torrent file")
	}
}

func (s *TorrentService) cacheTorrentMetainfo(ctx context.Context, tor *torrent.Torrent) {
	metaInfo := tor.Metainfo()
	var torrentFile bytes.Buffer
	err := metaInfo.Write(&torrentFile)
	if err != nil {
		log.Warn(ctx).Err(err).Msg("failed to encode resolved magnet metadata")
		return
	}
	s.cacheTorrentBytes(ctx, torrentFile.Bytes())
}
