package middleware

import (
	"net/http"

	"go.redsock.ru/rerrors"
	"google.golang.org/grpc/codes"
)

var (
	errErrorGettingAuthHeader                        = rerrors.New("error getting auth header", codes.Unauthenticated, rerrors.WithHttpStatus(http.StatusUnauthorized))
	errServiceInEarlyAccessAskAdministratorToAddYouT = rerrors.New("Service in early access. Ask administrator to add you to white list", codes.Unavailable, rerrors.WithHttpStatus(http.StatusUnauthorized))
	errNoDebugHeaderOrAuthTokenPassed                = rerrors.New("no debug header or auth token passed", codes.Unauthenticated)
)
