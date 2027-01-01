import { Button } from '@vervstack/chures';
import cn from 'classnames';
import { useState } from 'react';

import { PlaybackCommandType } from '@/processes/crossPlayPlayback.ts';
import type { PlaybackStream } from '@/processes/crossPlayPlayback.ts';
import PlayIcon from '@/assets/icons/PlayIcon.tsx';
import PauseIcon from '@/assets/icons/PauseIcon.tsx';
import { SkipPreviousIcon } from '@/assets/icons/SkipPreviousIcon.tsx';
import { SkipNextIcon } from '@/assets/icons/SkipNextIcon.tsx';
import IconButton from '@/components/IconButton/IconButton.tsx';
import { clientTypeShortLabel, formatStreamPosition } from '@/dialogs/Devices/deviceDialogHelpers.ts';
import cls from '@/dialogs/Devices/components/DeviceStreamRow/DeviceStreamRow.module.css';

export interface DeviceRowModel {
    key: string;
    stream: PlaybackStream;
    isLocal: boolean;
    title: string;
    durationMs: number | null;
    busy: boolean;
}

export interface DeviceRowActions {
    sendCommand: (streamId: string, type: PlaybackCommandType, positionMs?: number) => void;
    playHere: (stream: PlaybackStream) => void;
}

interface Props {
    row: DeviceRowModel;
    actions: DeviceRowActions;
}

function renderToggleIcon(isPlaying: boolean) {
    return isPlaying ? <PauseIcon className={cls.ControlIcon} /> : <PlayIcon className={cls.ControlIcon} />;
}

export default function DeviceStreamRow({ row, actions }: Props) {
    const { stream, isLocal, durationMs } = row;
    const streamId = stream.streamId ?? '';
    const positionMs = Math.max(0, Number(stream.positionMs ?? 0) || 0);
    const [dragMs, setDragMs] = useState<number | null>(null);
    const sliderMaxMs = durationMs !== null ? Math.max(Math.round(durationMs), Math.round(positionMs), 1) : null;
    const sliderValueMs = Math.min(Math.round(positionMs), sliderMaxMs ?? Math.round(positionMs));
    const toggleLabel = stream.isPlaying ? 'Pause playback' : 'Play playback';

    function handlePrevious() {
        actions.sendCommand(streamId, PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PREVIOUS);
    }

    function handleTogglePlay() {
        actions.sendCommand(
            streamId,
            stream.isPlaying
                ? PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PAUSE
                : PlaybackCommandType.PLAYBACK_COMMAND_TYPE_PLAY,
        );
    }

    function handleNext() {
        actions.sendCommand(streamId, PlaybackCommandType.PLAYBACK_COMMAND_TYPE_NEXT);
    }

    function handleSeekChange(event: React.ChangeEvent<HTMLInputElement>) {
        const nextPositionMs = Number(event.target.value);
        if (Number.isFinite(nextPositionMs)) {
            setDragMs(nextPositionMs);
        }
    }

    function commitSeek() {
        if (dragMs === null) return;
        const nextPositionMs = Math.max(0, Math.round(dragMs));
        setDragMs(null);
        if (Math.round(nextPositionMs) !== Math.round(positionMs)) {
            actions.sendCommand(streamId, PlaybackCommandType.PLAYBACK_COMMAND_TYPE_SEEK, nextPositionMs);
        }
    }

    function handlePlayHere() {
        if (!isLocal) actions.playHere(stream);
    }

    return (
        <div className={cls.DeviceRowContainer}>
            <div className={cls.HeaderRow}>
                <span className={cls.ClientBadge}>{clientTypeShortLabel(stream.clientType)}</span>
                <span className={cls.DeviceName}>{stream.deviceName || 'Unnamed device'}</span>
                {isLocal && <span className={cls.LocalBadge}>This device</span>}
                <span className={cn(cls.StateLabel, stream.isOnline && cls.StateLabelOnline)}>
                    {stream.isOnline ? (stream.isPlaying ? 'Playing' : 'Paused') : 'Offline'}
                </span>
            </div>

            <div className={cn(cls.TrackTitle, !stream.isPlaying && cls.TrackTitlePaused)}>{row.title}</div>

            <div className={cls.ControlsRow}>
                <IconButton ariaLabel="Previous track" tooltip="Previous" onClick={handlePrevious}>
                    <SkipPreviousIcon className={cls.ControlIcon} />
                </IconButton>
                <IconButton
                    ariaLabel={toggleLabel}
                    tooltip={stream.isPlaying ? 'Pause' : 'Play'}
                    onClick={handleTogglePlay}
                >
                    {renderToggleIcon(stream.isPlaying === true)}
                </IconButton>
                <IconButton ariaLabel="Next track" tooltip="Next" onClick={handleNext}>
                    <SkipNextIcon className={cls.ControlIcon} />
                </IconButton>

                {sliderMaxMs !== null ? (
                    // TODO: chures Input supports only text/password/email/number; native range input is needed for seek slider
                    // eslint-disable-next-line no-restricted-syntax
                    <input
                        type="range"
                        className={cls.SeekSlider}
                        min={0}
                        max={sliderMaxMs}
                        value={dragMs !== null ? Math.min(dragMs, sliderMaxMs) : sliderValueMs}
                        onChange={handleSeekChange}
                        onPointerUp={commitSeek}
                        onBlur={commitSeek}
                        onKeyUp={commitSeek}
                        aria-label="Seek position"
                    />
                ) : null}

                <span className={cls.PositionLabel}>{formatStreamPosition(dragMs !== null ? dragMs : positionMs)}</span>

                <Button
                    variant="unstyled"
                    className={cls.PlayHereButton}
                    disabled={isLocal || row.busy || !streamId}
                    onClick={handlePlayHere}
                >
                    {row.busy ? 'Starting…' : 'Play on this device'}
                </Button>
            </div>
        </div>
    );
}
