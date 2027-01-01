package playback_api_impl_test

import (
	"bufio"
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"

	"github.com/stretchr/testify/require"
	"go.redsock.ru/rerrors"
	"google.golang.org/grpc"
	"google.golang.org/grpc/codes"
	"google.golang.org/grpc/credentials/insecure"
	"google.golang.org/grpc/metadata"
	"google.golang.org/grpc/status"
	"google.golang.org/protobuf/encoding/protojson"

	"go.zpotify.ru/zpotify/internal/api/server/zpotify_api"
	"go.zpotify.ru/zpotify/internal/middleware/user_context"
	"go.zpotify.ru/zpotify/internal/service"
	v1 "go.zpotify.ru/zpotify/internal/service/v1"
	"go.zpotify.ru/zpotify/internal/transport/playback_api_impl"
	"go.zpotify.ru/zpotify/internal/utils"
)

const testUserHeader = "x-test-user-id"
const httpTestUserHeader = "Grpc-Metadata-X-Test-User-Id"

const (
	jsonKeyType           = "type"
	jsonKeyDeviceId       = "device_id"
	jsonKeyPositionMs     = "position_ms"
	jsonKeyTargetStreamId = "target_stream_id"
	testStreamAId         = "stream-a"
)

func testStreamUserID(ctx context.Context) (int64, error) {
	md, ok := metadata.FromIncomingContext(ctx)
	if !ok {
		return 0, rerrors.Wrap(status.Error(codes.Unauthenticated, "missing metadata"))
	}
	values := md.Get(testUserHeader)
	if len(values) == 0 {
		return 0, rerrors.Wrap(status.Error(codes.Unauthenticated, "missing user header"))
	}
	var userId int64
	_, err := fmt.Sscanf(values[0], "%d", &userId)
	if err != nil {
		return 0, rerrors.Wrap(status.Error(codes.Unauthenticated, "invalid user header"))
	}
	return userId, nil
}

func testUnaryAuth(ctx context.Context, req any, _ *grpc.UnaryServerInfo, handler grpc.UnaryHandler) (any, error) {
	userId, err := testStreamUserID(ctx)
	if err != nil {
		return nil, rerrors.Wrap(err)
	}
	uc := user_context.UserContext{UserId: userId}
	out, err := handler(user_context.WithUserContext(ctx, uc), req)
	if err != nil {
		return nil, rerrors.Wrap(err)
	}
	return out, nil
}

func testStreamAuth(srv any, stream grpc.ServerStream, _ *grpc.StreamServerInfo, handler grpc.StreamHandler) error {
	userId, err := testStreamUserID(stream.Context())
	if err != nil {
		return rerrors.Wrap(err)
	}
	uc := user_context.UserContext{UserId: userId}
	wrapped := &testUserStream{ServerStream: stream, ctx: user_context.WithUserContext(stream.Context(), uc)}
	err = handler(srv, wrapped)
	if err != nil {
		return rerrors.Wrap(err)
	}
	return nil
}

//nolint:containedctx
type testUserStream struct {
	grpc.ServerStream
	ctx context.Context
}

func (s *testUserStream) Context() context.Context { return s.ctx }

type playbackTestServer struct {
	baseUrl string
	httpSrv *httptest.Server
	grpcSrv *grpc.Server
	grpcLis net.Listener
}

func newPlaybackTestServer(t *testing.T, svc service.PlaybackSyncService) *playbackTestServer {
	t.Helper()
	grpcLis, err := net.Listen("tcp", "127.0.0.1:0")
	require.NoError(t, err)

	grpcSrv := grpc.NewServer(
		grpc.ChainUnaryInterceptor(testUnaryAuth),
		grpc.ChainStreamInterceptor(testStreamAuth),
	)
	impl := playback_api_impl.New(nil, svc)
	impl.Register(grpcSrv)

	go func() {
		_ = grpcSrv.Serve(grpcLis)
	}()

	ctx, cancel := context.WithCancel(context.Background())
	t.Cleanup(cancel)

	route, gwHandler := impl.Gateway(ctx, grpcLis.Addr().String(), grpc.WithTransportCredentials(insecure.NewCredentials()))
	mux := http.NewServeMux()
	mux.Handle(route, gwHandler)
	httpSrv := httptest.NewServer(mux)

	srv := &playbackTestServer{baseUrl: httpSrv.URL, httpSrv: httpSrv, grpcSrv: grpcSrv, grpcLis: grpcLis}
	t.Cleanup(func() {
		httpSrv.Close()
		grpcSrv.Stop()
		utils.CloseWithLog(grpcLis, "playback test grpc listener")
	})
	return srv
}

func playbackHTTPDo(t *testing.T, client *http.Client, method, url string, userId int64, body any) (int, []byte) {
	t.Helper()
	var reader io.Reader
	if body != nil {
		raw, err := json.Marshal(body)
		require.NoError(t, err)
		reader = bytes.NewReader(raw)
	}
	req, err := http.NewRequest(method, url, reader)
	require.NoError(t, err)
	req.Header.Set(httpTestUserHeader, fmt.Sprint(userId))
	if body != nil {
		req.Header.Set("Content-Type", "application/json")
	}
	resp, err := client.Do(req)
	require.NoError(t, err)
	defer func() { _ = resp.Body.Close() }()
	raw, err := io.ReadAll(resp.Body)
	require.NoError(t, err)
	return resp.StatusCode, raw
}

func openPlaybackWatch(t *testing.T, url string, userId int64, deviceId string) *bufio.Reader {
	t.Helper()
	body, err := json.Marshal(map[string]string{jsonKeyDeviceId: deviceId})
	require.NoError(t, err)
	req, err := http.NewRequest(http.MethodPost, url+"/api/playback/watch", bytes.NewReader(body))
	require.NoError(t, err)
	req.Header.Set(httpTestUserHeader, fmt.Sprint(userId))
	req.Header.Set("Content-Type", "application/json")
	client := &http.Client{}
	resp, err := client.Do(req)
	require.NoError(t, err)
	t.Cleanup(func() { utils.CloseWithLog(resp.Body, "playback watch body") })
	require.Equal(t, http.StatusOK, resp.StatusCode)
	require.Equal(t, "no", resp.Header.Get("x-accel-buffering"))
	return bufio.NewReader(resp.Body)
}

func readPlaybackEvent(t *testing.T, reader *bufio.Reader) *zpotify_api.WatchPlayback_Response {
	t.Helper()
	type result struct {
		line []byte
		err  error
	}
	ch := make(chan result, 1)
	go func() {
		line, err := reader.ReadBytes('\n')
		ch <- result{line: line, err: err}
	}()
	select {
	case res := <-ch:
		require.NoError(t, res.err)
		envelope := struct {
			Result json.RawMessage `json:"result"`
		}{}
		err := json.Unmarshal(res.line, &envelope)
		require.NoError(t, err)
		msg := &zpotify_api.WatchPlayback_Response{}
		err = protojson.Unmarshal(envelope.Result, msg)
		require.NoError(t, err)
		return msg
	case <-time.After(3 * time.Second):
		t.Fatal("timed out waiting for watch event")
		return nil
	}
}

func Test_PlaybackTransport_RESTStreamAndCommands(t *testing.T) {
	svc := v1.NewPlaybackSyncService(v1.NewPlaybackStreamStore())
	srv := newPlaybackTestServer(t, svc)
	client := srv.httpSrv.Client()

	code, body := playbackHTTPDo(t, client, http.MethodGet, srv.baseUrl+"/api/playback/capabilities", 1, nil)
	require.Equal(t, http.StatusOK, code, "body=%s", string(body))
	require.Contains(t, string(body), "true")

	ownerReader := openPlaybackWatch(t, srv.baseUrl, 1, "device-owner")
	initialOwner := readPlaybackEvent(t, ownerReader)
	require.NotNil(t, initialOwner.GetSnapshot())

	report := map[string]any{
		"stream_id": testStreamAId, jsonKeyDeviceId: "device-owner", "device_name": "Speaker", "client_type": "PLAYBACK_CLIENT_TYPE_DESKTOP",
		"file_id": 42, jsonKeyPositionMs: 1500, "is_playing": true, "client_seq": 1,
	}
	code, _ = playbackHTTPDo(t, client, http.MethodPost, srv.baseUrl+"/api/playback/state/report", 1, report)
	require.Equal(t, http.StatusOK, code, "body=%s", string(body))
	ownerUpdate := readPlaybackEvent(t, ownerReader)
	require.NotNil(t, ownerUpdate.GetStreamUpsert())
	require.Equal(t, int64(42), ownerUpdate.GetStreamUpsert().Stream.FileId)

	otherReader := openPlaybackWatch(t, srv.baseUrl, 1, "device-controller")
	otherSnapshot := readPlaybackEvent(t, otherReader)
	require.Len(t, otherSnapshot.GetSnapshot().Streams, 1)

	cmd := map[string]any{jsonKeyTargetStreamId: testStreamAId, jsonKeyType: "PLAYBACK_COMMAND_TYPE_PAUSE"}
	code, cmdBody := playbackHTTPDo(t, client, http.MethodPost, srv.baseUrl+"/api/playback/command", 1, cmd)
	require.Equal(t, http.StatusOK, code, "body=%s", string(cmdBody))
	ownerCmd := readPlaybackEvent(t, ownerReader)
	require.NotNil(t, ownerCmd.GetCommand())
	require.Equal(t, zpotify_api.PlaybackCommandType_PLAYBACK_COMMAND_TYPE_PAUSE, ownerCmd.GetCommand().Type)
	require.NotEmpty(t, ownerCmd.GetCommand().CommandId)

	foreignCmd := map[string]any{jsonKeyTargetStreamId: testStreamAId, jsonKeyType: "PLAYBACK_COMMAND_TYPE_PAUSE"}
	code, _ = playbackHTTPDo(t, client, http.MethodPost, srv.baseUrl+"/api/playback/command", 2, foreignCmd)
	require.Equal(t, http.StatusNotFound, code)

	code, _ = playbackHTTPDo(t, client, http.MethodPost, srv.baseUrl+"/api/playback/command", 1, map[string]any{
		jsonKeyTargetStreamId: testStreamAId, jsonKeyType: "PLAYBACK_COMMAND_TYPE_SEEK", jsonKeyPositionMs: 5000,
	})
	require.Equal(t, http.StatusOK, code, "body=%s", string(body))
	ownerSeek := readPlaybackEvent(t, ownerReader)
	require.NotNil(t, ownerSeek.GetCommand())
	require.Equal(t, int64(5000), ownerSeek.GetCommand().GetPositionMs())

	code, _ = playbackHTTPDo(t, client, http.MethodPost, srv.baseUrl+"/api/playback/state/report", 1, map[string]any{
		"stream_id": "stream-offline", jsonKeyDeviceId: "device-offline", "device_name": "TV", "client_type": "PLAYBACK_CLIENT_TYPE_ANDROID",
		"file_id": 99, jsonKeyPositionMs: 0, "is_playing": true, "client_seq": 1,
	})
	require.Equal(t, http.StatusOK, code, "body=%s", string(body))
	offlineEvent := readPlaybackEvent(t, otherReader)
	require.Equal(t, "stream-offline", offlineEvent.GetStreamUpsert().Stream.StreamId)
	offlineOwner := readPlaybackEvent(t, ownerReader)
	require.Equal(t, "stream-offline", offlineOwner.GetStreamUpsert().Stream.StreamId)

	offlineCmd := map[string]any{jsonKeyTargetStreamId: "stream-offline", jsonKeyType: "PLAYBACK_COMMAND_TYPE_PLAY"}
	code, offlineBody := playbackHTTPDo(t, client, http.MethodPost, srv.baseUrl+"/api/playback/command", 1, offlineCmd)
	require.Equal(t, http.StatusBadRequest, code)
	require.Contains(t, string(offlineBody), "playback target offline")
}
