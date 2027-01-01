import { PlaybackSourceType } from '@/processes/playbackEvents.ts';
import { CrossPlayPlayerAdapter } from '@/processes/crossPlayCommands.ts';
import { clearCrossPlayTrackCache } from '@/processes/crossPlayTracks.ts';
import { CrossPlayBridge, LocalPlaybackSnapshot } from '@/shared/lib/crossPlay/CrossPlayBridge.ts';
import { getAudioPlayer, useAudioStore } from '@/widgets/MusicPlayer/usePlayer.ts';

const crossPlayPlayerAdapter: CrossPlayPlayerAdapter = {
    resume: () => getAudioPlayer().resume(),
    pause: () => getAudioPlayer().pause(),
    playNext: () => getAudioPlayer().playNext(),
    playPrev: () => getAudioPlayer().playPrev(),
    seekMs: (positionMs) => getAudioPlayer().seekMs(positionMs),
    playQueue: (tracks, startIndex, offsetMs) => getAudioPlayer().playQueueAt(tracks, startIndex, offsetMs),
};

export function getLocalPlaybackSnapshot(): LocalPlaybackSnapshot {
    const state = useAudioStore.getState();
    const current = state.queue[state.queueIndex];
    const activeTrack = current && current.filePath === state.trackPath ? current : undefined;
    return {
        trackPath: state.trackPath,
        fileId: activeTrack?.fileId,
        songId: activeTrack?.songId,
        positionMs: Math.max(0, Math.round(state.currentTime * 1000)),
        isPlaying: state.isPlaying,
        queue: state.queue.map((track) => ({ fileId: track.fileId, songId: track.songId })),
        queueIndex: state.queueIndex,
        queueSourceId: state.queueSourceId,
        queueSourceType: state.queueSourceType ?? PlaybackSourceType.PLAYBACK_SOURCE_TYPE_PLAYLIST,
    };
}

export const crossPlayBridge = new CrossPlayBridge({
    player: crossPlayPlayerAdapter,
    getSnapshot: getLocalPlaybackSnapshot,
    subscribe: (listener) => useAudioStore.subscribe(() => listener()),
    onSessionReset: clearCrossPlayTrackCache,
});
