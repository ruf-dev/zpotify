package domain

import "encoding/json"

type FeatureFlag struct {
	Id        string
	IsEnabled bool
	Value     json.RawMessage
}
