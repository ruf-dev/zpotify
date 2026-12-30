package config_test

import (
	"testing"

	"github.com/stretchr/testify/require"

	"go.zpotify.ru/zpotify/internal/config"
)

func Test_LoadCrossPlayConfig_Default(t *testing.T) {
	t.Setenv("CROSS_PLAY_ENABLED", "")
	cfg, err := config.LoadCrossPlayConfig()
	require.NoError(t, err)
	require.False(t, cfg.Enabled)
}

func Test_LoadCrossPlayConfig_EnvOverrides(t *testing.T) {
	t.Setenv("CROSS_PLAY_ENABLED", "true")

	cfg, err := config.LoadCrossPlayConfig()
	require.NoError(t, err)
	require.True(t, cfg.Enabled)
}

func Test_LoadCrossPlayConfig_InvalidValue(t *testing.T) {
	t.Setenv("CROSS_PLAY_ENABLED", "not-a-bool")

	_, err := config.LoadCrossPlayConfig()
	require.ErrorIs(t, err, config.ErrInvalidCrossPlayEnabled)
}
