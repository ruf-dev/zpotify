-- name: ListFeedDays :many
SELECT day FROM (
    SELECT date_trunc('day', created_at)::date AS day FROM playlists WHERE is_public
    UNION
    SELECT date_trunc('day', created_at)::date AS day FROM song_feed_view_v1
    UNION
    SELECT date_trunc('day', created_at)::date AS day FROM artists
) all_days
ORDER BY day DESC
LIMIT @limit_ OFFSET @offset_;

-- name: CountFeedDays :one
SELECT COUNT(*) AS total FROM (
    SELECT date_trunc('day', created_at)::date AS day FROM playlists WHERE is_public
    UNION
    SELECT date_trunc('day', created_at)::date AS day FROM song_feed_view_v1
    UNION
    SELECT date_trunc('day', created_at)::date AS day FROM artists
) all_days;
