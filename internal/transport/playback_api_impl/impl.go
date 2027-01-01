package playback_api_impl

import (
	"context"
	"net/http"

	"github.com/grpc-ecosystem/grpc-gateway/v2/runtime"
	"github.com/rs/zerolog/log"
	"google.golang.org/grpc"

	"go.zpotify.ru/zpotify/internal/api/server/zpotify_api"
	"go.zpotify.ru/zpotify/internal/service"
)

type Impl struct {
	zpotify_api.UnimplementedPlaybackAPIServer
	stats       service.PlaybackService
	syncService service.PlaybackSyncService
}

func New(stats service.PlaybackService, syncService service.PlaybackSyncService) *Impl {
	impl := &Impl{
		UnimplementedPlaybackAPIServer: zpotify_api.UnimplementedPlaybackAPIServer{},
		stats:                          stats,
		syncService:                    syncService,
	}
	return impl
}

func (impl *Impl) Register(server grpc.ServiceRegistrar) {
	zpotify_api.RegisterPlaybackAPIServer(server, impl)
}

func (impl *Impl) Gateway(ctx context.Context, endpoint string, opts ...grpc.DialOption) (route string, handler http.Handler) {
	gwHttpMux := runtime.NewServeMux()
	err := zpotify_api.RegisterPlaybackAPIHandlerFromEndpoint(ctx, gwHttpMux, endpoint, opts)
	if err != nil {
		log.Error().Err(err).Msg("error registering grpc2http handler")
	}
	handler = http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("X-Accel-Buffering", "no")
		gwHttpMux.ServeHTTP(w, r)
	})
	return "/api/playback/", handler
}
