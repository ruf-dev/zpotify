package audio_parsers

import "go.redsock.ru/rerrors"

var (
	errNotAnM4AFileMissingFtypBox        = rerrors.New("not an M4A file: missing ftyp box")
	errMvhdBoxNotFoundInsideMoovBox      = rerrors.New("mvhd box not found inside moov box")
	errMoovBoxNotFound                   = rerrors.New("moov box not found")
	errInvalidMvhdBoxSizeExtendsToEOF    = rerrors.New("invalid mvhd box: size extends to EOF")
	errMvhdPayloadTooShort               = rerrors.New("mvhd payload too short")
	errMvhdV0PayloadTooShort             = rerrors.New("mvhd v0 payload too short")
	errInvalidMvhdTimescaleZero          = rerrors.New("invalid mvhd timescale: zero")
	errMvhdDurationUnknown               = rerrors.New("mvhd duration unknown")
	errMvhdV1PayloadTooShort             = rerrors.New("mvhd v1 payload too short")
	errUnsupportedMvhdVersion            = rerrors.New("unsupported mvhd version")
	errInvalidBoxLargesize               = rerrors.New("invalid box largesize")
	errInvalidBoxSize                    = rerrors.New("invalid box size")
	errNoValidMP3FramesFound             = rerrors.New("no valid MP3 frames found")
	errNotAFLACFile                      = rerrors.New("not a FLAC file")
	errInvalidFLACSampleRate             = rerrors.New("invalid FLAC sample rate")
	errSTREAMINFOBlockNotFoundInFLACFile = rerrors.New("STREAMINFO block not found in FLAC file")
	errInvalidADTSSyncword               = rerrors.New("invalid ADTS syncword")
	errInvalidADTSSamplingFrequencyIndex = rerrors.New("invalid ADTS sampling frequency index")
	errInvalidADTSFrameLength            = rerrors.New("invalid ADTS frame length")
	errNoValidADTSFramesFound            = rerrors.New("no valid ADTS frames found")
)
