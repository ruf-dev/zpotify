package middleware

import (
	"context"
	"testing"

	"github.com/stretchr/testify/require"
	"google.golang.org/grpc"
	"google.golang.org/grpc/metadata"

	"go.zpotify.ru/zpotify/internal/api/server/zpotify_api"
	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/middleware/user_context"
	"go.zpotify.ru/zpotify/internal/service"
)

type playbackAuthMock struct{ service.AuthService }

func (s *playbackAuthMock) GetUserByToken(_ context.Context, token string) (domain.User, error) {
	user := domain.User{}
	if token == "token" {
		user.Id = 42
		user.Permissions.EarlyAccess = true
	}
	return user, nil
}

//nolint:containedctx // A gRPC stream wrapper supplies the request context.
type playbackStreamMock struct {
	grpc.ServerStream
	ctx context.Context
}

func (s *playbackStreamMock) Context() context.Context { return s.ctx }
func Test_PlaybackStreamAuth_Authenticated(t *testing.T) {
	auth := &authMiddleware{authService: &playbackAuthMock{}}
	intercept := playbackStreamAuth(auth)
	md := metadata.Pairs("authorization", "token")
	ctx := metadata.NewIncomingContext(context.Background(), md)
	stream := &playbackStreamMock{ctx: ctx}
	info := &grpc.StreamServerInfo{FullMethod: zpotify_api.PlaybackAPI_WatchPlayback_FullMethodName}
	called := false
	handler := func(_ any, stream grpc.ServerStream) error {
		user, ok := user_context.GetUserContext(stream.Context())
		require.True(t, ok)
		require.EqualValues(t, 42, user.UserId)
		called = true
		return nil
	}
	err := intercept(nil, stream, info, handler)
	require.NoError(t, err)
	require.True(t, called)
}
func Test_PlaybackStreamAuth_Unauthenticated(t *testing.T) {
	auth := &authMiddleware{authService: &playbackAuthMock{}}
	intercept := playbackStreamAuth(auth)
	md := metadata.MD{}
	ctx := metadata.NewIncomingContext(context.Background(), md)
	stream := &playbackStreamMock{ctx: ctx}
	info := &grpc.StreamServerInfo{FullMethod: zpotify_api.PlaybackAPI_WatchPlayback_FullMethodName}
	handler := func(_ any, _ grpc.ServerStream) error { t.Fatal("unauthenticated stream reached handler"); return nil }
	err := intercept(nil, stream, info, handler)
	require.Error(t, err)
}
