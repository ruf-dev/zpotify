package playback_api_impl

import (
	"context"
	"net/http"

	"github.com/grpc-ecosystem/grpc-gateway/v2/runtime"
	"go.redsock.ru/rerrors"
	"google.golang.org/grpc"
	"google.golang.org/protobuf/types/known/timestamppb"

	"go.zpotify.ru/zpotify/internal/api/server/zpotify_api"
	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/log"
	"go.zpotify.ru/zpotify/internal/service"
)

type Impl struct {
	zpotify_api.UnimplementedPlaybackAPIServer
	playback service.PlaybackService
}

func New(playback service.PlaybackService) *Impl { return &Impl{playback: playback} }
func (s *Impl) Register(server grpc.ServiceRegistrar) {
	zpotify_api.RegisterPlaybackAPIServer(server, s)
}
func (s *Impl) Gateway(ctx context.Context, endpoint string, opts ...grpc.DialOption) (string, http.Handler) {
	mux := runtime.NewServeMux()
	err := zpotify_api.RegisterPlaybackAPIHandlerFromEndpoint(ctx, mux, endpoint, opts)
	if err != nil {
		log.Error(ctx).Err(err).Msg("error registering playback gateway")
	}
	handler := http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("X-Accel-Buffering", "no")
		mux.ServeHTTP(w, r)
	})
	return "/api/playback/", handler
}
func queueFromProto(queue *zpotify_api.PlaybackQueue) *domain.PlaybackQueue {
	if queue == nil {
		return nil
	}
	result := &domain.PlaybackQueue{CurrentIndex: queue.CurrentIndex, ContextType: queue.ContextType, ContextId: queue.ContextId}
	for _, item := range queue.Tracks {
		if item != nil {
			track := domain.PlaybackQueueItem{FileId: item.FileId, SongId: item.SongId}
			result.Tracks = append(result.Tracks, track)
		} else {
			track := domain.PlaybackQueueItem{}
			result.Tracks = append(result.Tracks, track)
		}
	}
	return result
}
func queueToProto(queue *domain.PlaybackQueue) *zpotify_api.PlaybackQueue {
	if queue == nil {
		return nil
	}
	result := &zpotify_api.PlaybackQueue{CurrentIndex: queue.CurrentIndex, ContextType: queue.ContextType, ContextId: queue.ContextId}
	for _, item := range queue.Tracks {
		track := &zpotify_api.PlaybackQueueItem{FileId: item.FileId, SongId: item.SongId}
		result.Tracks = append(result.Tracks, track)
	}
	return result
}
func streamToProto(stream domain.PlaybackStream) *zpotify_api.PlaybackStream {
	return &zpotify_api.PlaybackStream{StreamId: stream.StreamId, DeviceId: stream.DeviceId, DeviceName: stream.DeviceName, ClientType: zpotify_api.PlaybackClientType(stream.ClientType), FileId: stream.FileId, SongId: stream.SongId, PositionMs: stream.PositionMs, IsPlaying: stream.IsPlaying, Queue: queueToProto(stream.Queue), Revision: stream.Revision, UpdatedAt: timestamppb.New(stream.UpdatedAt), IsOnline: stream.IsOnline}
}
func streamsToProto(streams []domain.PlaybackStream) []*zpotify_api.PlaybackStream {
	result := make([]*zpotify_api.PlaybackStream, 0, len(streams))
	for _, stream := range streams {
		result = append(result, streamToProto(stream))
	}
	return result
}
func commandToProto(command domain.PlaybackCommand) *zpotify_api.PlaybackCommand {
	return &zpotify_api.PlaybackCommand{CommandId: command.CommandId, TargetStreamId: command.TargetStreamId, TargetDeviceId: command.TargetDeviceId, Type: zpotify_api.PlaybackCommandType(command.Type), PositionMs: command.PositionMs, Queue: queueToProto(command.Queue), IssuedAt: timestamppb.New(command.IssuedAt), ExpiresAt: timestamppb.New(command.ExpiresAt)}
}
func (s *Impl) GetPlaybackCapabilities(ctx context.Context, _ *zpotify_api.GetPlaybackCapabilities_Request) (*zpotify_api.GetPlaybackCapabilities_Response, error) {
	enabled, err := s.playback.GetCapabilities(ctx)
	if err != nil {
		return nil, rerrors.Wrap(err)
	}
	return &zpotify_api.GetPlaybackCapabilities_Response{Enabled: enabled}, nil
}
func (s *Impl) ReportPlaybackState(ctx context.Context, req *zpotify_api.ReportPlaybackState_Request) (*zpotify_api.ReportPlaybackState_Response, error) {
	stream := domain.PlaybackStream{StreamId: req.StreamId, DeviceId: req.DeviceId, DeviceName: req.DeviceName, ClientType: domain.PlaybackClientType(req.ClientType), FileId: req.FileId, SongId: req.SongId, PositionMs: req.PositionMs, IsPlaying: req.IsPlaying, Queue: queueFromProto(req.Queue), ClientSeq: req.ClientSeq}
	report := domain.PlaybackReport{Stream: stream, LastAppliedCommandId: req.LastAppliedCommandId}
	result, accepted, err := s.playback.Report(ctx, report)
	if err != nil {
		return nil, rerrors.Wrap(err)
	}
	return &zpotify_api.ReportPlaybackState_Response{Stream: streamToProto(result), Accepted: accepted}, nil
}
func (s *Impl) ListPlaybackStreams(ctx context.Context, _ *zpotify_api.ListPlaybackStreams_Request) (*zpotify_api.ListPlaybackStreams_Response, error) {
	streams, now, err := s.playback.List(ctx)
	if err != nil {
		return nil, rerrors.Wrap(err)
	}
	return &zpotify_api.ListPlaybackStreams_Response{Streams: streamsToProto(streams), ServerTime: timestamppb.New(now)}, nil
}
func (s *Impl) WatchPlayback(req *zpotify_api.WatchPlayback_Request, stream grpc.ServerStreamingServer[zpotify_api.WatchPlayback_Response]) error {
	ctx, cancel := context.WithCancel(stream.Context())
	defer cancel()
	events, err := s.playback.Watch(ctx, req.DeviceId)
	if err != nil {
		return rerrors.Wrap(err)
	}
	for event := range events {
		response := eventToProto(event)
		err = stream.Send(response)
		if err != nil {
			return rerrors.Wrap(err)
		}
	}
	return nil
}
func eventToProto(event domain.PlaybackWatchEvent) *zpotify_api.WatchPlayback_Response {
	response := &zpotify_api.WatchPlayback_Response{}
	switch {
	case event.IsSnapshot:
		response.Event = &zpotify_api.WatchPlayback_Response_Snapshot{Snapshot: &zpotify_api.PlaybackWatchSnapshot{Streams: streamsToProto(event.Snapshot), ServerTime: timestamppb.New(event.ServerTime)}}
	case event.Stream != nil:
		response.Event = &zpotify_api.WatchPlayback_Response_StreamUpsert{StreamUpsert: &zpotify_api.PlaybackStreamUpsert{Stream: streamToProto(*event.Stream)}}
	case event.RemovedStreamId != "":
		response.Event = &zpotify_api.WatchPlayback_Response_StreamRemoved{StreamRemoved: &zpotify_api.PlaybackStreamRemoved{StreamId: event.RemovedStreamId}}
	case event.Command != nil:
		response.Event = &zpotify_api.WatchPlayback_Response_Command{Command: commandToProto(*event.Command)}
	default:
		response.Event = &zpotify_api.WatchPlayback_Response_Heartbeat{Heartbeat: &zpotify_api.PlaybackHeartbeat{}}
	}
	return response
}
func (s *Impl) SendPlaybackCommand(ctx context.Context, req *zpotify_api.SendPlaybackCommand_Request) (*zpotify_api.SendPlaybackCommand_Response, error) {
	command := domain.PlaybackCommand{CommandId: req.CommandId, TargetStreamId: req.TargetStreamId, Type: domain.PlaybackCommandType(req.Type), PositionMs: req.PositionMs, Queue: queueFromProto(req.Queue)}
	result, delivered, err := s.playback.SendCommand(ctx, command)
	if err != nil {
		return nil, rerrors.Wrap(err)
	}
	return &zpotify_api.SendPlaybackCommand_Response{Command: commandToProto(result), Delivered: delivered}, nil
}
func (s *Impl) ClosePlaybackStream(ctx context.Context, req *zpotify_api.ClosePlaybackStream_Request) (*zpotify_api.ClosePlaybackStream_Response, error) {
	err := s.playback.CloseStream(ctx, req.StreamId, req.DeviceId)
	if err != nil {
		return nil, rerrors.Wrap(err)
	}
	return &zpotify_api.ClosePlaybackStream_Response{}, nil
}
