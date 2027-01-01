import { useEffect, useMemo, useRef, useState } from 'react';

import { PlaybackCommandType } from '@/processes/crossPlayPlayback.ts';
import type { PlaybackStream } from '@/processes/crossPlayPlayback.ts';
import { playbackService } from '@/shared/api/PlaybackService.ts';
import { sortStreamsForUi, useCrossPlayStore } from '@/shared/model/crossPlayStore.ts';
import { getTrackDurationMsBySongId, getTrackTitleBySongId } from '@/processes/crossPlayTracks.ts';
import { toNonNegativeInt } from '@/shared/lib/crossPlay/crossPlayCommand.ts';
import useAudioPlayer from '@/widgets/MusicPlayer/usePlayer.ts';
import { DeviceRowActions, DeviceRowModel } from '@/dialogs/Devices/components/DeviceStreamRow/DeviceStreamRow.tsx';
import {
    buildLocalPlayContext,
    collectUnrequestedSongIds,
    commandPositionPayload,
    extractCommandErrorMessage,
    resolveStreamForLocalPlay,
    streamDurationMs,
    streamTrackTitle,
} from '@/dialogs/Devices/deviceDialogHelpers.ts';

export interface DevicesDialogViewModel {
    connected: boolean;
    errorMessage: string | null;
    rows: DeviceRowModel[];
    actions: DeviceRowActions;
    dismissError: () => void;
}

async function loadStreamSongMeta(ids: string[]): Promise<{
    titles: Record<string, string>;
    durations: Record<string, number>;
}> {
    const results = await Promise.all(
        ids.map(async (id) => ({
            id,
            title: await getTrackTitleBySongId(id),
            durationMs: await getTrackDurationMsBySongId(id),
        })),
    );
    const titles: Record<string, string> = {};
    const durations: Record<string, number> = {};
    results.forEach(({ id, title, durationMs }) => {
        if (title) titles[id] = title;
        if (durationMs) durations[id] = durationMs;
    });
    return { titles, durations };
}

export function useDevicesDialog(): DevicesDialogViewModel {
    const streams = useCrossPlayStore((state) => state.streams);
    const connected = useCrossPlayStore((state) => state.connected);
    const deviceId = useCrossPlayStore((state) => state.deviceId);
    const audioPlayer = useAudioPlayer();

    const [titles, setTitles] = useState<Record<string, string>>({});
    const [songDurations, setSongDurations] = useState<Record<string, number>>({});
    const [errorMessage, setErrorMessage] = useState<string | null>(null);
    const [busyStreamId, setBusyStreamId] = useState<string | null>(null);
    const requestedSongIdsRef = useRef<Set<string>>(new Set());

    useEffect(() => {
        const missingIds = collectUnrequestedSongIds(streams, requestedSongIdsRef.current);
        if (missingIds.length === 0) return;
        missingIds.forEach((id) => requestedSongIdsRef.current.add(id));

        let active = true;
        loadStreamSongMeta(missingIds).then(({ titles: loadedTitles, durations: loadedDurations }) => {
            if (!active) return;
            setTitles((previous) => ({ ...previous, ...loadedTitles }));
            setSongDurations((previous) => ({ ...previous, ...loadedDurations }));
        });

        return () => {
            active = false;
        };
    }, [streams]);

    const rows = useMemo<DeviceRowModel[]>(() => {
        return sortStreamsForUi(streams, deviceId).map((stream) => {
            const isLocal = !!deviceId && stream.deviceId === deviceId;
            return {
                key: stream.streamId ?? `${stream.deviceId}-${stream.fileId ?? ''}`,
                stream,
                isLocal,
                title: streamTrackTitle(stream, titles, isLocal, audioPlayer.songTitle),
                durationMs: streamDurationMs(stream, isLocal, audioPlayer.duration, songDurations),
                busy: busyStreamId !== null && busyStreamId === stream.streamId,
            };
        });
    }, [streams, deviceId, titles, songDurations, audioPlayer.songTitle, audioPlayer.duration, busyStreamId]);

    function sendCommand(streamId: string, type: PlaybackCommandType, positionMs?: number) {
        setErrorMessage(null);
        playbackService
            .sendPlaybackCommand({
                commandId: crypto.randomUUID(),
                targetStreamId: streamId,
                type,
                ...commandPositionPayload(positionMs),
            })
            .then((response) => {
                if (response.delivered === false) {
                    setErrorMessage('Device is offline or not watching right now.');
                }
            })
            .catch((err: unknown) => {
                setErrorMessage(extractCommandErrorMessage(err));
            });
    }

    function playHere(stream: PlaybackStream) {
        if (busyStreamId !== null) return;
        setBusyStreamId(stream.streamId ?? '');
        setErrorMessage(null);

        resolveStreamForLocalPlay(stream)
            .then((resolved) => {
                if (resolved.tracks.length === 0) {
                    setErrorMessage('Could not resolve any playable tracks from this device.');
                    return;
                }
                const context = buildLocalPlayContext(stream.queue);
                const offsetMs = toNonNegativeInt(stream.positionMs);
                audioPlayer.playQueueAt(
                    resolved.tracks,
                    resolved.startIndex,
                    offsetMs,
                    context.sourceId,
                    context.sourceType,
                );
            })
            .catch((err: unknown) => {
                setErrorMessage(extractCommandErrorMessage(err));
            })
            .finally(() => {
                setBusyStreamId(null);
            });
    }

    function dismissError() {
        setErrorMessage(null);
    }

    return {
        connected,
        errorMessage,
        rows,
        actions: { sendCommand, playHere },
        dismissError,
    };
}
