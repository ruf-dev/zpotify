package telegram

import "go.redsock.ru/rerrors"

var (
	errChatIdIsRequiredToSendTrackAudio             = rerrors.New("chat id is required to send track audio")
	errChatIdIsRequiredToRelayUploadTrackAudio      = rerrors.New("chat id is required to relay-upload track audio")
	errTelegramResponseMissingAudioAfterRelayUpload = rerrors.New("telegram response missing audio after relay upload")
)

var (
	errInvalidToken              = rerrors.New("invalid token")
	errFailedToExtractClaims     = rerrors.New("failed to extract claims")
	errInvalidIssuer             = rerrors.New("invalid issuer")
	errInvalidAudience           = rerrors.New("invalid audience")
	errMissingTelegramIdInClaims = rerrors.New("missing telegram id in claims")
	errUnexpectedSigningMethod   = rerrors.New("unexpected signing method")
	errKidHeaderNotFound         = rerrors.New("kid header not found")
	errNoKeyForKid               = rerrors.New("no key found for kid")
)

var errUnexpectedStatus = rerrors.New("unexpected telegram status")
