package config

import (
	"os"
	"strconv"

	"go.redsock.ru/rerrors"
)

const crossPlayEnabledEnv = "CROSS_PLAY_ENABLED"

var ErrInvalidCrossPlayEnabled = rerrors.New("invalid CROSS_PLAY_ENABLED value")

type CrossPlayConfig struct {
	Enabled bool
}

func LoadCrossPlayConfig() (CrossPlayConfig, error) {
	raw, ok := os.LookupEnv(crossPlayEnabledEnv)
	if !ok || raw == "" {
		return CrossPlayConfig{}, nil
	}

	enabled, err := strconv.ParseBool(raw)
	if err != nil {
		return CrossPlayConfig{}, rerrors.Wrap(ErrInvalidCrossPlayEnabled)
	}

	return CrossPlayConfig{Enabled: enabled}, nil
}
