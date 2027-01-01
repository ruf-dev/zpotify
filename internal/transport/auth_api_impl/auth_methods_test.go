package auth_api_impl

import (
	"context"
	"reflect"
	"testing"

	pb "go.zpotify.ru/zpotify/internal/api/server/zpotify_api"
)

func TestGetAuthMethodsReturnsOnlyConfiguredMethods(t *testing.T) {
	tests := []struct {
		name   string
		botID  string
		expect []pb.AuthMethods
	}{
		{
			name:   "password only",
			expect: []pb.AuthMethods{pb.AuthMethods_AuthMethod_Offline},
		},
		{
			name:  "password and telegram",
			botID: "telegram-client-id",
			expect: []pb.AuthMethods{
				pb.AuthMethods_AuthMethod_Offline,
				pb.AuthMethods_AuthMethod_Telegram,
			},
		},
	}

	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			impl := &Impl{telegramBotId: tt.botID}
			resp, err := impl.GetAuthMethods(context.Background(), nil)
			if err != nil {
				t.Fatalf("GetAuthMethods() error = %v", err)
			}
			if !reflect.DeepEqual(resp.AuthMethods, tt.expect) {
				t.Fatalf("GetAuthMethods() methods = %v, expect %v", resp.AuthMethods, tt.expect)
			}
			if resp.TelegramBotId != tt.botID {
				t.Fatalf("GetAuthMethods() bot ID = %q, expect %q", resp.TelegramBotId, tt.botID)
			}
		})
	}
}
