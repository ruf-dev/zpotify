-- +goose Up
-- song_search_view_v2 stays untouched (search reads it); the feed gets its own view (view-versioning rule).
-- +goose StatementBegin
CREATE VIEW song_feed_view_v1 AS
SELECT v.*
FROM song_search_view_v2 v
WHERE EXISTS (SELECT 1
              FROM playlist_songs ps
                       JOIN playlists p ON p.uuid = ps.playlist_uuid
              WHERE ps.song_id = v.id
                AND p.is_public);
-- +goose StatementEnd

-- +goose Down
-- +goose StatementBegin
DROP VIEW song_feed_view_v1;
-- +goose StatementEnd
