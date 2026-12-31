package auth

import (
	"context"
	"database/sql"
	"testing"
	"time"

	"github.com/stretchr/testify/assert"
	"github.com/stretchr/testify/require"

	"go.zpotify.ru/zpotify/internal/domain"
	"go.zpotify.ru/zpotify/internal/storage"
)

type fakePasswordIdentityStorage struct {
	identity domain.ZpotifyIdentity
	err      error
	gotLogin string
}

func (f *fakePasswordIdentityStorage) WithTx(_ *sql.Tx) storage.ZpotifyIdentityStorage { return f }

func (f *fakePasswordIdentityStorage) GetByLogoPass(_ context.Context, login, _ string) (domain.ZpotifyIdentity, error) {
	f.gotLogin = login
	return f.identity, f.err
}

type fakeSessionStorageForLogin struct {
	upserted []domain.UserSession
}

func (f *fakeSessionStorageForLogin) WithTx(_ *sql.Tx) storage.SessionStorage { return f }
func (f *fakeSessionStorageForLogin) Upsert(_ context.Context, s domain.UserSession) error {
	f.upserted = append(f.upserted, s)
	return nil
}
func (f *fakeSessionStorageForLogin) GetByAccessToken(context.Context, string) (domain.UserSession, error) {
	return domain.UserSession{}, storage.ErrNotFound
}
func (f *fakeSessionStorageForLogin) GetByRefreshToken(context.Context, string) (domain.UserSession, error) {
	return domain.UserSession{}, storage.ErrNotFound
}
func (f *fakeSessionStorageForLogin) Delete(context.Context, ...string) error { return nil }
func (f *fakeSessionStorageForLogin) ListByUserId(context.Context, int64) ([]domain.UserSession, error) {
	return nil, nil
}
func (f *fakeSessionStorageForLogin) DeleteExpired(context.Context) error { return nil }

func TestPasswordLoginUsesAuthenticatedIdentityUserId(t *testing.T) {
	ids := &fakePasswordIdentityStorage{identity: domain.ZpotifyIdentity{UserId: 42, Login: "mobile_test"}}
	sessions := &fakeSessionStorageForLogin{}
	svc := &Service{
		zpotifyIdentityStorage: ids,
		sessionStorage:         sessions,
		accessTokenTTL:         time.Hour,
		refreshTokenTTL:        24 * time.Hour,
	}

	session, err := svc.Login(context.Background(), "  mobile_test ", "mobilepass2026")
	require.NoError(t, err)
	assert.Equal(t, int64(42), session.UserId)
	assert.Equal(t, int64(42), sessions.upserted[0].UserId)
	assert.NotEmpty(t, session.AccessToken)
	assert.Equal(t, "mobile_test", ids.gotLogin)
}

func TestPasswordLoginRejectsInvalidCredentialsWithoutSessionWrite(t *testing.T) {
	ids := &fakePasswordIdentityStorage{err: storage.ErrInvalidCredentials}
	sessions := &fakeSessionStorageForLogin{}
	svc := &Service{zpotifyIdentityStorage: ids, sessionStorage: sessions}

	_, err := svc.Login(context.Background(), "mobile_test", "wrong")
	require.Error(t, err)
	assert.Empty(t, sessions.upserted)
}

func TestPasswordLoginRejectsZeroUserIdWithoutSessionWrite(t *testing.T) {
	ids := &fakePasswordIdentityStorage{identity: domain.ZpotifyIdentity{UserId: 0}}
	sessions := &fakeSessionStorageForLogin{}
	svc := &Service{zpotifyIdentityStorage: ids, sessionStorage: sessions}

	_, err := svc.Login(context.Background(), "root", "root")
	require.Error(t, err)
	assert.Empty(t, sessions.upserted)
}
