package middleware

import (
	"context"

	"go.redsock.ru/rerrors"
	"google.golang.org/grpc"
	"google.golang.org/grpc/codes"
	"google.golang.org/grpc/metadata"
	"google.golang.org/grpc/status"

	"go.zpotify.ru/zpotify/internal/api/server/zpotify_api"
	"go.zpotify.ru/zpotify/internal/middleware/user_context"
	"go.zpotify.ru/zpotify/internal/service"
)

//nolint:containedctx // A gRPC stream wrapper supplies the request context.
type playbackAuthenticatedStream struct {
	grpc.ServerStream
	ctx context.Context
}

func (s *playbackAuthenticatedStream) Context() context.Context { return s.ctx }
func GrpcPlaybackStreamAuthInterceptor(srv service.Service, debugEnabled bool) grpc.ServerOption {
	auth := &authMiddleware{authService: srv.AuthService(), userService: srv.UserService(), isDebugEnabled: debugEnabled}
	interceptor := playbackStreamAuth(auth)
	return grpc.ChainStreamInterceptor(interceptor)
}

func playbackStreamAuth(auth *authMiddleware) grpc.StreamServerInterceptor {
	return func(srv any, stream grpc.ServerStream, info *grpc.StreamServerInfo, handler grpc.StreamHandler) error {
		if info.FullMethod != zpotify_api.PlaybackAPI_WatchPlayback_FullMethodName {
			err := handler(srv, stream)
			if err != nil {
				return rerrors.Wrap(err)
			}
			return nil
		}
		ctx := stream.Context()
		md, ok := metadata.FromIncomingContext(ctx)
		if !ok {
			err := status.Error(codes.FailedPrecondition, "error unmarshalling metadata from context")
			return rerrors.Wrap(err)
		}
		authenticated, err := auth.authWithSession(ctx, md)
		if err != nil {
			if !auth.isDebugEnabled {
				return rerrors.Wrap(err)
			}
			user, debugErr := auth.authWithDebugHeaders(ctx, md)
			if debugErr != nil || user == nil {
				return rerrors.Wrap(err)
			}
			authenticated = user_context.WithUserContext(ctx, *user)
		}
		wrapped := &playbackAuthenticatedStream{ServerStream: stream, ctx: authenticated}
		err = handler(srv, wrapped)
		if err != nil {
			return rerrors.Wrap(err)
		}
		return nil
	}
}
