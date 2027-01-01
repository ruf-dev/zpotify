import { create } from 'zustand';

import type { PlaybackStream } from '@/app/api/zpotify';
import { timestampToMs } from '@/shared/lib/crossPlay/crossPlayCommand.ts';

export interface CrossPlayState {
    capabilitiesEnabled: boolean;
    connected: boolean;
    streams: PlaybackStream[];
    deviceId: string;
    setCapabilitiesEnabled: (enabled: boolean) => void;
    setConnected: (connected: boolean) => void;
    setDeviceId: (deviceId: string) => void;
    applySnapshot: (streams: PlaybackStream[]) => void;
    upsertStream: (stream: PlaybackStream) => void;
    removeStream: (streamId?: string) => void;
    resetSession: () => void;
}

export function upsertStreamInList(streams: PlaybackStream[], stream: PlaybackStream): PlaybackStream[] {
    if (!stream.streamId) return streams;
    const index = streams.findIndex((item) => item.streamId === stream.streamId);
    if (index === -1) return [...streams, stream];
    const next = streams.slice();
    next[index] = stream;
    return next;
}

export function removeStreamFromList(streams: PlaybackStream[], streamId: string | undefined): PlaybackStream[] {
    if (!streamId) return streams;
    return streams.filter((stream) => stream.streamId !== streamId);
}

export function sortStreamsForUi(streams: PlaybackStream[], localDeviceId: string): PlaybackStream[] {
    return streams.slice().sort((a, b) => compareStreams(a, b, localDeviceId));
}

export const useCrossPlayStore = create<CrossPlayState>()((set) => ({
    capabilitiesEnabled: false,
    connected: false,
    streams: [],
    deviceId: '',
    setCapabilitiesEnabled: (enabled) => set({ capabilitiesEnabled: enabled }),
    setConnected: (connected) => set({ connected: connected }),
    setDeviceId: (deviceId) => set({ deviceId: deviceId }),
    applySnapshot: (streams) => set({ streams: streams.slice() }),
    upsertStream: (stream) => set((state) => ({ streams: upsertStreamInList(state.streams, stream) })),
    removeStream: (streamId) => set((state) => ({ streams: removeStreamFromList(state.streams, streamId) })),
    resetSession: () => set({ capabilitiesEnabled: false, connected: false, streams: [] }),
}));

function compareStreams(a: PlaybackStream, b: PlaybackStream, localDeviceId: string): number {
    const localDelta = Number(isLocalStream(b, localDeviceId)) - Number(isLocalStream(a, localDeviceId));
    if (localDelta !== 0) return localDelta;

    const onlineDelta = Number(b.isOnline === true) - Number(a.isOnline === true);
    if (onlineDelta !== 0) return onlineDelta;

    const updatedDelta = (timestampToMs(b.updatedAt) ?? 0) - (timestampToMs(a.updatedAt) ?? 0);
    if (updatedDelta !== 0) return updatedDelta;

    return (a.streamId ?? '').localeCompare(b.streamId ?? '');
}

function isLocalStream(stream: PlaybackStream, localDeviceId: string): boolean {
    return !!localDeviceId && stream.deviceId === localDeviceId;
}
