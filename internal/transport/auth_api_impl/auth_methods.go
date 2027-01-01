package auth_api_impl

import (
	"context"

	pb "go.zpotify.ru/zpotify/internal/api/server/zpotify_api"
)

func (impl *Impl) GetAuthMethods(ctx context.Context, req *pb.GetAuthMethods_Request) (*pb.GetAuthMethods_Response, error) {
	authMethods := []pb.AuthMethods{pb.AuthMethods_AuthMethod_Offline}
	if impl.telegramBotId != "" {
		authMethods = append(authMethods, pb.AuthMethods_AuthMethod_Telegram)
	}
	resp := &pb.GetAuthMethods_Response{
		AuthMethods:   authMethods,
		TelegramBotId: impl.telegramBotId,
	}
	return resp, nil
}
