import { useMemo } from 'react';
import { create } from 'zustand';
import { persist } from 'zustand/middleware';

import { cacheAudio, getCachedAudio, getTrackUrl } from '@/shared/lib/audioCache.ts';
import { useAudioSettings } from '@/entities/audio-settings/useAudioSettings.ts';
import { useAudioCacheStore } from '@/shared/model/audioCacheStore.ts';
import { PlaybackEndReason, PlaybackSourceType } from '@/processes/playbackEvents.ts';
import { playbackReporter, PlaybackTrackMetadata } from '@/shared/lib/playback/PlaybackReporter.ts';
import useUser from '@/entities/user/useUser.ts';

const EARLY_ADVANCE_SECONDS = 0.3;

export interface ArtistNamePart {
    uuid?: string;
    name: string;
}

export interface TrackInfo {
    title: string | null;
    artist: string | null;
    artists: ArtistNamePart[];
    cover: string | null;
}

export interface QueueTrack {
    filePath: string;
    songId?: string;
    fileId?: string;
    info: TrackInfo;
}

export interface AudioPlayer {
    isPlaying: boolean;
    isLoading: boolean;

    togglePlay: () => boolean;
    preload: (id: string) => Promise<void>;
    unload: () => void;
    play: (id: string) => Promise<void>;
    resume: () => void;
    pause: () => void;
    seekMs: (positionMs: number) => void;

    setVolume: (volume: number) => void;
    volume: number;
    toggleMute: () => void;
    isMuted: boolean;

    trackPath: string | null;
    songTitle: string | null;
    songArtist: string | null;
    songArtists: ArtistNamePart[];
    songCover: string | null;
    setSongInfo: (
        title: string | null,
        artist: string | null,
        cover?: string | null,
        artists?: ArtistNamePart[],
    ) => void;

    progress: number;
    setProgress: (percent: number) => void;

    currentTime: number;
    duration: number;
    buffered: number;

    playNext: (endReason?: PlaybackEndReason) => void;
    playPrev: () => void;

    queue: QueueTrack[];
    queueIndex: number;
    queueSourceId: string | null;
    queueSourceType: PlaybackSourceType;
    setQueue: (tracks: QueueTrack[], startIndex: number, sourceId: string, sourceType?: PlaybackSourceType) => void;
    playQueueAt: (
        tracks: QueueTrack[],
        startIndex: number,
        offsetMs?: number,
        sourceId?: string,
        sourceType?: PlaybackSourceType,
    ) => void;

    shuffleHash: number | null;
    setShuffleHash: (hash: number | null) => void;
}

interface AudioStoreState {
    isPlaying: boolean;
    isLoading: boolean;
    volume: number;
    isMuted: boolean;

    trackPath: string | null;

    songTitle: string | null;
    songArtist: string | null;
    songArtists: ArtistNamePart[];
    songCover: string | null;

    progress: number;
    currentTime: number;
    duration: number;
    buffered: number;

    queue: QueueTrack[];
    queueIndex: number;
    queueSourceId: string | null;
    queueSourceType: PlaybackSourceType;
    shuffleHash: number | null;
}

export const useAudioStore = create<AudioStoreState>()(
    persist(
        (): AudioStoreState => ({
            isPlaying: false,
            isLoading: false,
            volume: 36,
            trackPath: null,
            isMuted: false,
            songTitle: null,
            songArtist: null,
            songArtists: [],
            songCover: null,
            progress: 0,
            currentTime: 0,
            duration: 0,
            buffered: 0,
            queue: [],
            queueIndex: -1,
            queueSourceId: null,
            queueSourceType: PlaybackSourceType.PLAYBACK_SOURCE_TYPE_PLAYLIST,
            shuffleHash: null,
        }),
        {
            name: 'zpotify-last-played',
            partialize: (state) => ({
                trackPath: state.trackPath,
                songTitle: state.songTitle,
                songArtist: state.songArtist,
                songArtists: state.songArtists,
                songCover: state.songCover,
                progress: state.progress,
                volume: state.volume,
                queue: state.queue,
                queueIndex: state.queueIndex,
                queueSourceId: state.queueSourceId,
                queueSourceType: state.queueSourceType,
            }),
        },
    ),
);

class AudioPlayerImpl implements AudioPlayer {
    private audio: HTMLAudioElement;
    private pendingRestoreProgress: number | null = null;
    private pendingSeekMs: number | null = null;
    private currentObjectUrl: string | null = null;
    private loadedTrackPath: string | null = null;
    private preloadedNextForTrack: string | null = null;
    private preloadedNextTrackPath: string | null = null;
    private preloadedNextBlobUrl: string | null = null;
    private advancedForTrack: string | null = null;

    constructor() {
        this.audio = new Audio();
        this.setupEventListeners();
        this.setupMediaSession();
        this.restoreLastPlayed();
        document.addEventListener('visibilitychange', () => this.handleVisibilityChange());
        document.addEventListener('pagehide', () => {
            playbackReporter.finish(PlaybackEndReason.PLAYBACK_END_REASON_APP_CLOSED);
            void playbackReporter.flush();
        });
    }

    private handleVisibilityChange(): void {
        if (document.visibilityState !== 'visible') return;
        if (useAudioStore.getState().isPlaying && this.audio.paused) {
            this.startPlay();
        }
    }

    private restoreLastPlayed(): void {
        // eslint-disable-next-line @typescript-eslint/no-explicit-any
        const store = useAudioStore as any;
        if (store.persist.hasHydrated()) {
            this.doRestore();
        } else {
            store.persist.onFinishHydration(() => this.doRestore());
        }
    }

    private doRestore(): void {
        const { trackPath, progress } = useAudioStore.getState();
        if (trackPath) {
            this.pendingRestoreProgress = progress;
            this.preload(trackPath);
        }
    }

    private setupEventListeners() {
        this.audio.addEventListener('timeupdate', () => {
            playbackReporter.progress(
                this.positionMs(),
                this.durationMs(),
                !this.audio.paused && !useAudioStore.getState().isLoading,
                useAudioStore.getState().isLoading,
            );
            if (!this.audio.duration) return;
            const progress = (this.audio.currentTime / this.audio.duration) * 100;
            useAudioStore.setState({
                progress,
                currentTime: this.audio.currentTime,
                duration: this.audio.duration,
            });
            this.maybePreloadNextTrack(progress);
            this.updateBuffered();
            this.updatePositionState();
            this.maybeAdvanceBeforeEnd();
        });

        this.audio.addEventListener('progress', () => {
            this.updateBuffered();
        });

        this.audio.addEventListener('loadedmetadata', () => {
            if (this.pendingSeekMs !== null) {
                const targetSec = this.pendingSeekMs / 1000;
                this.audio.currentTime =
                    this.audio.duration && isFinite(this.audio.duration)
                        ? Math.min(targetSec, this.audio.duration)
                        : targetSec;
                this.pendingSeekMs = null;
            } else if (this.pendingRestoreProgress !== null && this.audio.duration) {
                this.audio.currentTime = this.audio.duration * (this.pendingRestoreProgress / 100);
                this.pendingRestoreProgress = null;
            }
            useAudioStore.setState({
                duration: this.audio.duration || 0,
                currentTime: this.audio.currentTime || 0,
            });
        });

        this.audio.addEventListener('play', () => {
            const track = this.playbackTrack();
            if (track) playbackReporter.start(track, this.positionMs(), this.durationMs());
            useAudioStore.setState({ isPlaying: true });
            if ('mediaSession' in navigator) {
                navigator.mediaSession.playbackState = 'playing';
            }
        });

        this.audio.addEventListener('playing', () => {
            playbackReporter.progress(this.positionMs(), this.durationMs(), true, false);
            if (this.loadedTrackPath !== useAudioStore.getState().trackPath) return;
            useAudioStore.setState({ isLoading: false });
        });

        this.audio.addEventListener('waiting', () => {
            playbackReporter.progress(this.positionMs(), this.durationMs(), false, true);
            if (this.loadedTrackPath !== useAudioStore.getState().trackPath) return;
            useAudioStore.setState({ isLoading: true });
        });

        this.audio.addEventListener('pause', () => {
            playbackReporter.pause(this.positionMs(), this.durationMs());
            useAudioStore.setState({ isPlaying: false, isLoading: false });
            if ('mediaSession' in navigator) {
                navigator.mediaSession.playbackState = 'paused';
            }
        });

        this.audio.addEventListener('error', (e) => {
            if (this.loadedTrackPath !== useAudioStore.getState().trackPath) return;
            playbackReporter.finish(PlaybackEndReason.PLAYBACK_END_REASON_ERROR);
            console.error(`Error during playing!!!!!!`, e);
            useAudioStore.setState({ isPlaying: false, isLoading: false });
        });

        this.audio.addEventListener('ended', () => {
            playbackReporter.finish(PlaybackEndReason.PLAYBACK_END_REASON_COMPLETED);
            if (this.advancedForTrack === this.loadedTrackPath) return;
            this.playNext();
        });

        this.audio.addEventListener('volumechange', () => {
            // This can be used if we want to sync volume from the audio object back to store
        });
    }

    private setupMediaSession() {
        if (!('mediaSession' in navigator)) return;

        navigator.mediaSession.setActionHandler('play', () => this.startPlay());
        navigator.mediaSession.setActionHandler('pause', () => {
            this.audio.pause();
            useAudioStore.setState({ isPlaying: false });
        });
        navigator.mediaSession.setActionHandler('previoustrack', () => this.playPrev());
        navigator.mediaSession.setActionHandler('nexttrack', () => this.playNext());
    }

    get isPlaying() {
        return useAudioStore.getState().isPlaying;
    }

    get isLoading() {
        return useAudioStore.getState().isLoading;
    }

    get volume() {
        return useAudioStore.getState().volume;
    }

    get isMuted() {
        return useAudioStore.getState().isMuted;
    }

    get trackPath() {
        return useAudioStore.getState().trackPath;
    }

    get songTitle() {
        return useAudioStore.getState().songTitle;
    }

    get songArtist() {
        return useAudioStore.getState().songArtist;
    }

    get songArtists() {
        return useAudioStore.getState().songArtists;
    }

    get songCover() {
        return useAudioStore.getState().songCover;
    }

    setSongInfo(title: string | null, artist: string | null, cover?: string | null, artists?: ArtistNamePart[]): void {
        useAudioStore.setState({
            songTitle: title,
            songArtist: artist,
            songArtists: artists ?? [],
            songCover: cover ?? null,
        });
    }

    get progress() {
        return useAudioStore.getState().progress;
    }

    get currentTime() {
        return useAudioStore.getState().currentTime;
    }

    get duration() {
        return useAudioStore.getState().duration;
    }

    get buffered() {
        return useAudioStore.getState().buffered;
    }

    get shuffleHash() {
        return useAudioStore.getState().shuffleHash;
    }

    get queue() {
        return useAudioStore.getState().queue;
    }

    get queueIndex() {
        return useAudioStore.getState().queueIndex;
    }

    get queueSourceId() {
        return useAudioStore.getState().queueSourceId;
    }

    get queueSourceType() {
        return useAudioStore.getState().queueSourceType;
    }

    private startPlay() {
        this.audio
            .play()
            .then(() => {
                useAudioStore.setState({ isPlaying: true });
            })
            .catch((r) => console.error(`Error during playing!!!!!!`, r));
    }

    private playbackTrack(): PlaybackTrackMetadata | null {
        const { queue, queueIndex, queueSourceId, queueSourceType } = useAudioStore.getState();
        const track = queue[queueIndex];
        if (!track || track.filePath !== this.loadedTrackPath) return null;

        const likedPlaylistId = useUser.getState().userData?.likedPlaylistId;
        const sourceType =
            queueSourceType === PlaybackSourceType.PLAYBACK_SOURCE_TYPE_PLAYLIST && queueSourceId === likedPlaylistId
                ? PlaybackSourceType.PLAYBACK_SOURCE_TYPE_FAVORITES
                : (queueSourceType ?? PlaybackSourceType.PLAYBACK_SOURCE_TYPE_PLAYLIST);
        const artistUuids = track.info.artists.map((artist) => artist.uuid).filter((uuid): uuid is string => !!uuid);
        return {
            filePath: track.filePath,
            songId: track.songId,
            fileId: track.fileId,
            title: track.info.title,
            artistNames: track.info.artist,
            artistUuids,
            sourceType,
            sourceId: queueSourceId ?? track.filePath,
        };
    }

    private positionMs(): number {
        return Math.max(0, Math.round(this.audio.currentTime * 1000));
    }

    private durationMs(): number {
        if (!this.audio.duration || !isFinite(this.audio.duration)) return 0;
        return Math.max(0, Math.round(this.audio.duration * 1000));
    }

    togglePlay(): boolean {
        const { trackPath, isPlaying, isLoading } = useAudioStore.getState();
        if (trackPath == null) return false;
        if (isPlaying || isLoading) {
            this.audio.pause();
            useAudioStore.setState({ isPlaying: false, isLoading: false });
        } else {
            this.startPlay();
        }

        return useAudioStore.getState().isPlaying;
    }

    private updateBuffered(): void {
        const buffered = this.audio.buffered;
        if (buffered.length === 0 || !this.audio.duration) {
            useAudioStore.setState({ buffered: 0 });
            return;
        }

        const bufferedEnd = buffered.end(buffered.length - 1);
        const percent = (bufferedEnd / this.audio.duration) * 100;
        useAudioStore.setState({ buffered: Math.max(0, Math.min(100, percent)) });
    }

    private updatePositionState(): void {
        if (!('mediaSession' in navigator) || !('setPositionState' in navigator.mediaSession)) return;
        if (!this.audio.duration || !isFinite(this.audio.duration)) return;

        navigator.mediaSession.setPositionState({
            duration: this.audio.duration,
            playbackRate: this.audio.playbackRate || 1,
            position: this.audio.currentTime,
        });
    }

    private revokeCurrentObjectUrl(): void {
        if (this.currentObjectUrl) {
            URL.revokeObjectURL(this.currentObjectUrl);
            this.currentObjectUrl = null;
        }
    }

    // iOS WebKit tears down the backgrounded page's audio session the instant a track's `ended`
    // event fires with nothing else playing, and a backgrounded page cannot reactivate it - so a
    // play() issued from the `ended` handler itself silently does nothing until the app is
    // foregrounded again. Swapping to the next track a fraction of a second BEFORE natural end,
    // while the session is still alive, avoids that dead zone entirely. `ended` stays as a
    // fallback for streams whose duration isn't known ahead of time.
    private maybeAdvanceBeforeEnd(): void {
        const duration = this.audio.duration;
        if (!duration || !isFinite(duration)) return;
        if (this.loadedTrackPath === null || this.advancedForTrack === this.loadedTrackPath) return;
        if (duration - this.audio.currentTime > EARLY_ADVANCE_SECONDS) return;

        const { queue, queueIndex } = useAudioStore.getState();
        if (!queue[queueIndex + 1]) return;

        this.advancedForTrack = this.loadedTrackPath;
        this.playNext(PlaybackEndReason.PLAYBACK_END_REASON_COMPLETED);
    }

    private maybePreloadNextTrack(progress: number): void {
        const { preloadNextTrack, preloadNextTrackPercent } = useAudioSettings.getState();
        if (!preloadNextTrack) return;
        if (this.loadedTrackPath === null) return;
        if (this.loadedTrackPath === this.preloadedNextForTrack) return;
        if (progress < preloadNextTrackPercent) return;

        this.preloadedNextForTrack = this.loadedTrackPath;

        const { queue, queueIndex } = useAudioStore.getState();
        const next = queue[queueIndex + 1];
        if (!next) return;

        this.prefetchNextTrackBlob(next.filePath);
    }

    // Resolves a cache blob for the upcoming track ahead of time, into memory, so that
    // loadTrackImmediate() never has to await a Cache Storage lookup once the current track ends.
    private prefetchNextTrackBlob(nextTrackPath: string): void {
        const nextUrl = getTrackUrl(nextTrackPath);

        cacheAudio(nextUrl)
            .then((cached) => (cached ? getCachedAudio(nextUrl) : null))
            .then((blob) => {
                if (!blob) return;
                if (this.preloadedNextBlobUrl) {
                    URL.revokeObjectURL(this.preloadedNextBlobUrl);
                }
                this.preloadedNextTrackPath = nextTrackPath;
                this.preloadedNextBlobUrl = URL.createObjectURL(blob);
            })
            .catch(() => {});
    }

    // Synchronously assigns audio.src and starts loading - no awaited step in between. WebKit only
    // honors an unattended play() call (locked screen / backgrounded tab) when it stays tightly
    // chained to the triggering trusted event (the `ended` listener below), and a frozen background
    // page can leave an awaited Cache Storage lookup pending indefinitely until it's foregrounded
    // again. Any cache blob usable for this track must already be resolved via
    // prefetchNextTrackBlob() beforehand - this method never awaits one.
    private loadTrackImmediate(
        trackPath: string,
        endReason = PlaybackEndReason.PLAYBACK_END_REASON_TRACK_CHANGED,
    ): void {
        if (this.loadedTrackPath !== null && this.loadedTrackPath !== trackPath) {
            playbackReporter.finish(endReason);
        }
        const trackUrl = getTrackUrl(trackPath);

        this.revokeCurrentObjectUrl();
        this.preloadedNextForTrack = null;
        this.advancedForTrack = null;

        let src = trackUrl;
        if (this.preloadedNextTrackPath === trackPath && this.preloadedNextBlobUrl) {
            src = this.preloadedNextBlobUrl;
            this.currentObjectUrl = src;
        } else if (this.preloadedNextBlobUrl) {
            URL.revokeObjectURL(this.preloadedNextBlobUrl);
        }
        this.preloadedNextTrackPath = null;
        this.preloadedNextBlobUrl = null;

        useAudioStore.setState({ trackPath, isLoading: true, progress: 0, currentTime: 0, duration: 0, buffered: 0 });

        this.audio.src = src;
        this.audio.load();
        this.loadedTrackPath = trackPath;

        this.updateMediaSessionMetadata(trackUrl);

        if (src === trackUrl) {
            this.persistTrackToCacheIfEnabled(trackPath, trackUrl);
        }
    }

    private updateMediaSessionMetadata(trackUrl: string): void {
        if (!('mediaSession' in navigator)) return;

        const { songTitle, songArtist, songCover } = useAudioStore.getState();
        navigator.mediaSession.metadata = new MediaMetadata({
            title: songTitle || trackUrl.split('/').pop() || 'Unknown Track',
            artist: songArtist || '',
            artwork: songCover ? [{ src: songCover }] : [],
        });
    }

    private persistTrackToCacheIfEnabled(trackPath: string, trackUrl: string): void {
        const cacheSongs = useAudioSettings.getState().cacheSongs;
        if (!cacheSongs) return;

        const { songTitle, songArtist, queue, queueIndex } = useAudioStore.getState();
        const currentTrack = queue[queueIndex];
        cacheAudio(trackUrl).then((cached) => {
            if (!cached) return;
            useAudioCacheStore.getState().addCachedUrl(trackUrl, {
                title: songTitle || 'Track',
                artist: songArtist || 'Unknown',
                filePath: trackPath,
                songId: currentTrack?.songId,
                fileId: currentTrack?.fileId,
            });
        });
    }

    preload(trackPath: string): Promise<void> {
        this.loadTrackImmediate(trackPath);
        return Promise.resolve();
    }

    unload(): void {
        playbackReporter.finish(PlaybackEndReason.PLAYBACK_END_REASON_APP_CLOSED);
        this.pendingSeekMs = null;
        this.revokeCurrentObjectUrl();
        if (this.preloadedNextBlobUrl) {
            URL.revokeObjectURL(this.preloadedNextBlobUrl);
            this.preloadedNextBlobUrl = null;
            this.preloadedNextTrackPath = null;
        }
        this.audio.src = '';
        useAudioStore.setState({
            trackPath: null,
            isPlaying: false,
            isLoading: false,
            currentTime: 0,
            duration: 0,
            buffered: 0,
        });
    }

    play(trackPath: string): Promise<void> {
        this.pendingRestoreProgress = null;
        this.pendingSeekMs = null;
        this.loadTrackImmediate(trackPath);
        this.startPlay();
        return Promise.resolve();
    }

    resume(): void {
        const { trackPath, isPlaying } = useAudioStore.getState();
        if (!trackPath || isPlaying) return;
        this.startPlay();
    }

    pause(): void {
        this.audio.pause();
        useAudioStore.setState({ isPlaying: false, isLoading: false });
    }

    seekMs(positionMs: number): void {
        const targetSec = Math.max(0, positionMs) / 1000;
        const duration = this.audio.duration;
        const hasDuration = !!duration && isFinite(duration);
        this.audio.currentTime = hasDuration ? Math.min(targetSec, duration) : targetSec;
        if (hasDuration) {
            useAudioStore.setState({
                currentTime: this.audio.currentTime,
                progress: (this.audio.currentTime / duration) * 100,
            });
        }
    }

    setVolume(volume: number): void {
        this.audio.volume = volume / 100;
        useAudioStore.setState({ volume });
    }

    toggleMute(): void {
        const isMuted = !this.audio.muted;
        this.audio.muted = isMuted;
        useAudioStore.setState({ isMuted });
    }

    setProgress(percent: number): void {
        this.pendingSeekMs = null;
        if (this.audio.duration) {
            this.audio.currentTime = this.audio.duration * (percent / 100);
        }
    }

    private playQueueIndex(index: number, endReason = PlaybackEndReason.PLAYBACK_END_REASON_TRACK_CHANGED): void {
        const { queue } = useAudioStore.getState();
        const target = queue[index];
        if (!target) return;

        useAudioStore.setState({ queueIndex: index });
        this.setSongInfo(target.info.title, target.info.artist, target.info.cover, target.info.artists);
        this.pendingRestoreProgress = null;
        this.loadTrackImmediate(target.filePath, endReason);
        this.startPlay();
    }

    playNext(endReason = PlaybackEndReason.PLAYBACK_END_REASON_TRACK_CHANGED): void {
        const { queueIndex } = useAudioStore.getState();
        this.playQueueIndex(queueIndex + 1, endReason);
    }

    playPrev(): void {
        const { queueIndex } = useAudioStore.getState();
        this.playQueueIndex(queueIndex - 1);
    }

    setQueue(
        tracks: QueueTrack[],
        startIndex: number,
        sourceId: string,
        sourceType = PlaybackSourceType.PLAYBACK_SOURCE_TYPE_PLAYLIST,
    ): void {
        useAudioStore.setState({
            queue: tracks,
            queueIndex: startIndex,
            queueSourceId: sourceId,
            queueSourceType: sourceType,
        });
    }

    playQueueAt(
        tracks: QueueTrack[],
        startIndex: number,
        offsetMs = 0,
        sourceId = 'cross-play',
        sourceType = PlaybackSourceType.PLAYBACK_SOURCE_TYPE_PLAYLIST,
    ): void {
        if (tracks.length === 0) return;
        const safeIndex = Math.max(0, Math.min(Math.trunc(startIndex), tracks.length - 1));
        this.setQueue(tracks, safeIndex, sourceId, sourceType);
        this.pendingSeekMs = Math.max(0, Math.round(offsetMs));
        this.playQueueIndex(safeIndex);
    }

    setShuffleHash(hash: number | null): void {
        useAudioStore.setState({ shuffleHash: hash });
    }
}

const playerInstance = new AudioPlayerImpl();

export function getAudioPlayer(): AudioPlayer {
    return playerInstance;
}

export default function useAudioPlayer(): AudioPlayer {
    useAudioStore(); // subscribe to store updates
    return useMemo(() => playerInstance, []);
}
