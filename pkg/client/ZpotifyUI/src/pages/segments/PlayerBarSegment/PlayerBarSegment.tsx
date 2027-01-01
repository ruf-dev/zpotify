import { useRef } from 'react';
import { useNavigate } from 'react-router-dom';
import { AnimatePresence, motion } from 'framer-motion';
import cn from 'classnames';

import useAudioPlayer from '@/widgets/MusicPlayer/usePlayer';
import { formatDuration } from '@/shared/lib/time.ts';
import cls from '@/pages/segments/PlayerBarSegment/PlayerBarSegment.module.css';
import VolumeControl from '@/pages/segments/PlayerBarSegment/components/VolumeControl/VolumeControl';
import DevicesButton from '@/pages/segments/PlayerBarSegment/components/DevicesButton/DevicesButton.tsx';
import { useIsSongCached } from '@/shared/model/audioCacheStore.ts';
import { useMobilePlayerUI } from '@/shared/model/mobilePlayerUIStore.ts';
import CachedIndicator from '@/shared/ui/CachedIndicator.tsx';
import { artistPath } from '@/app/routing/paths.ts';

const COVER_COLORS: readonly string[] = [
    'rgba(217,0,127,0.9)',
    'rgba(124,58,237,0.9)',
    'rgba(14,165,233,0.9)',
    'rgba(16,185,129,0.9)',
    'rgba(245,158,11,0.9)',
    'rgba(239,68,68,0.9)',
    'rgba(139,92,246,0.9)',
];

function computeCoverColor(title: string | null): string {
    if (!title) return COVER_COLORS[0];
    let hash = 0;
    for (let i = 0; i < title.length; i++) {
        hash += title.charCodeAt(i);
    }
    return COVER_COLORS[hash % 7];
}

function formatTime(secs: number): string {
    if (!Number.isFinite(secs) || secs < 0) return '0:00';
    return formatDuration(Math.floor(secs));
}

function trackInfoKey(trackPath: string | null, songTitle: string | null): string {
    return trackPath ?? songTitle ?? 'empty-track';
}

export default function PlayerBarSegment() {
    const audioPlayer = useAudioPlayer();
    const navigate = useNavigate();
    const openMobilePlayer = useMobilePlayerUI((state) => state.open);
    const progressTrackRef = useRef<HTMLDivElement>(null);

    const {
        isPlaying,
        songTitle,
        songArtist,
        songArtists,
        songCover,
        progress,
        buffered,
        currentTime,
        duration,
        trackPath,
    } = audioPlayer;
    const coverColor = computeCoverColor(songTitle);
    const isCached = useIsSongCached(trackPath);

    function handleProgressClick(e: React.MouseEvent<HTMLDivElement>) {
        const el = progressTrackRef.current;
        if (!el) return;
        const rect = el.getBoundingClientRect();
        const percent = ((e.clientX - rect.left) / rect.width) * 100;
        audioPlayer.setProgress(Math.max(0, Math.min(100, percent)));
    }

    function handleArtistClick(artistUuid?: string) {
        if (artistUuid) navigate(artistPath(artistUuid));
    }

    function handleTogglePlay() {
        audioPlayer.togglePlay();
    }

    function handlePlayPrev() {
        audioPlayer.playPrev();
    }

    function handlePlayNext() {
        audioPlayer.playNext();
    }

    function handleBarClick() {
        if (audioPlayer.trackPath !== null) openMobilePlayer();
    }

    function handleControlClick(e: React.MouseEvent, action: () => void) {
        e.stopPropagation();
        action();
    }

    return (
        <div className={cls.PlayerBarContainer} onClick={handleBarClick}>
            <div className={cls.PlayerBufferedBackground} style={{ width: `${buffered}%` }} />
            <div className={cls.PlayerProgressBackground} style={{ width: `${progress}%` }} />
            <div className={cls.TrackInfoWrapper}>
                <div className={cls.TrackInfoSlideWrapper}>
                    <AnimatePresence initial={false}>
                        <motion.div
                            key={trackInfoKey(trackPath, songTitle)}
                            className={cls.TrackInfoSlide}
                            initial={{ x: '100%' }}
                            animate={{ x: 0 }}
                            exit={{ x: '-100%' }}
                            transition={{ duration: 0.25, ease: 'easeInOut' }}
                        >
                            {songCover ? (
                                <img src={songCover} alt={songTitle ?? ''} className={cls.CoverPlaceholder} />
                            ) : (
                                <div className={cls.CoverPlaceholder} style={{ backgroundColor: coverColor }} />
                            )}
                            <div className={cls.TrackTextWrapper}>
                                <span
                                    className={cn(
                                        cls.SongTitle,
                                        !songTitle && cls.SongTitleEmpty,
                                        isPlaying && songTitle && cls.SongTitlePlaying,
                                        isCached && cls.SongTitleCached,
                                    )}
                                >
                                    {songTitle ?? 'nothing playing'}
                                    {isCached && <CachedIndicator />}
                                </span>
                                {songArtists.length > 0 ? (
                                    <span className={cls.SongArtist}>
                                        {songArtists.map((a, idx) => (
                                            <span key={a.uuid ?? `${a.name}-${idx}`}>
                                                {idx > 0 && ', '}
                                                {a.uuid ? (
                                                    <span
                                                        className={cls.ArtistLink}
                                                        onClick={() => handleArtistClick(a.uuid)}
                                                    >
                                                        {a.name}
                                                    </span>
                                                ) : (
                                                    a.name
                                                )}
                                            </span>
                                        ))}
                                    </span>
                                ) : (
                                    songArtist && <span className={cls.SongArtist}>{songArtist}</span>
                                )}
                            </div>
                        </motion.div>
                    </AnimatePresence>
                </div>
            </div>

            <div className={cls.ControlsCenterWrapper}>
                <div className={cls.ButtonsRow}>
                    <button className={cls.ControlButton} onClick={(e) => handleControlClick(e, handlePlayPrev)}>
                        <svg
                            width="14"
                            height="14"
                            viewBox="0 0 14 14"
                            fill="currentColor"
                            xmlns="http://www.w3.org/2000/svg"
                        >
                            <rect x="1" y="1" width="2" height="12" />
                            <polygon points="11,1 3,7 11,13" />
                        </svg>
                    </button>

                    <button
                        className={cn(cls.PlayPauseButton, isPlaying && cls.PlayPauseButtonPlaying)}
                        onClick={(e) => handleControlClick(e, handleTogglePlay)}
                    >
                        {isPlaying ? (
                            <svg
                                className={cls.PlayPauseIcon}
                                viewBox="0 0 16 16"
                                fill="currentColor"
                                xmlns="http://www.w3.org/2000/svg"
                            >
                                <path d="M3,2 h3 v10 H3 z" />
                                <path d="M9,2 h3 v10 H9 z" />
                            </svg>
                        ) : (
                            <svg
                                className={cls.PlayPauseIcon}
                                viewBox="0 0 16 16"
                                fill="currentColor"
                                xmlns="http://www.w3.org/2000/svg"
                            >
                                <path d="M4,2 L14,7.5 L4,13 Z" />
                            </svg>
                        )}
                    </button>

                    <button className={cls.ControlButton} onClick={(e) => handleControlClick(e, handlePlayNext)}>
                        <svg
                            width="14"
                            height="14"
                            viewBox="0 0 14 14"
                            fill="currentColor"
                            xmlns="http://www.w3.org/2000/svg"
                        >
                            <rect x="11" y="1" width="2" height="12" />
                            <polygon points="3,1 11,7 3,13" />
                        </svg>
                    </button>
                </div>

                <div className={cls.ProgressRow}>
                    <span className={cls.TimeLabel}>{formatTime(currentTime)}</span>
                    <div className={cls.ProgressTrackWrapper} ref={progressTrackRef} onClick={handleProgressClick}>
                        <div className={cls.BufferedFill} style={{ width: `${buffered}%` }} />
                        <div className={cls.ProgressFill} style={{ width: `${progress}%` }} />
                    </div>
                    <span className={cls.TimeLabel}>{formatTime(duration)}</span>
                </div>
            </div>

            <div className={cls.NowPlayingWrapper}>
                {isPlaying && (
                    <div className={cls.BarsContainer}>
                        <span className={cn(cls.Bar, cls.Bar1)} />
                        <span className={cn(cls.Bar, cls.Bar2)} />
                        <span className={cn(cls.Bar, cls.Bar3)} />
                    </div>
                )}
                <VolumeControl audioPlayer={audioPlayer} />
            </div>

            <div className={cls.DevicesSlotWrapper}>
                <DevicesButton />
            </div>
        </div>
    );
}
