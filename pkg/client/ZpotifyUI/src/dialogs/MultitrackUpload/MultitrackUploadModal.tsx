import { lazy, Suspense, useMemo, useState } from 'react';
import cn from 'classnames';
import { Button, ModalClose } from '@vervstack/chures';

import { useDialog } from '@/app/hooks/Dialog.tsx';
import { useSongListRefresh } from '@/entities/song/useSongListRefresh.ts';
import { usePlaylistListRefresh } from '@/entities/playlist/usePlaylistListRefresh.ts';
import type { ArtistItem } from '@/widgets/ArtistField/ArtistChipsField';
import type { ChipEntry } from '@/widgets/ChipsField/ChipsField';
import ChevronRightIcon from '@/assets/icons/ChevronRightIcon.tsx';
import { RetryAllIcon } from '@/assets/icons/RetryAllIcon';
import TrackList from '@/dialogs/MultitrackUpload/TrackList';
import PlaylistDetailsPanel from '@/dialogs/MultitrackUpload/PlaylistDetailsPanel';
import PlaylistToggleRow from '@/dialogs/MultitrackUpload/PlaylistToggleRow';
import { useTrackDrafts } from '@/dialogs/MultitrackUpload/useTrackDrafts';
import { useMultitrackSubmit } from '@/dialogs/MultitrackUpload/useMultitrackSubmit';
import { useMultitrackSummary } from '@/dialogs/MultitrackUpload/useMultitrackSummary';
import { useArtistLookup } from '@/dialogs/MultitrackUpload/useArtistLookup';
import { formatBytes, isSingleFolderInput } from '@/dialogs/MultitrackUpload/utils';
import { useEagerFileUpload } from '@/shared/lib/useEagerFileUpload.ts';
import { useObjectUrl } from '@/shared/lib/useObjectUrl.ts';
import { useBackGuard } from '@/shared/lib/useBackGuard';
import { useToaster } from '@/shared/lib/toaster/ToasterZ.ts';
import { buildCoverUrl } from '@/shared/lib/coverUrl.ts';
import type { DroppedFolder } from '@/features/upload/resolveDroppedEntries.ts';
import type { SongFile } from '@/app/api/zpotify';
import BackButton from '@/shared/ui/BackButton';
import cls from '@/dialogs/MultitrackUpload/MultitrackUploadModal.module.css';
import modalCloseCls from '@/shared/ui/ModalCloseButton.module.css';

const AddTrackDialog = lazy(() => import('@/dialogs/AddTrack/AddTrackDialog'));

interface TargetPlaylist {
    uuid: string;
    artists: ArtistItem[];
    existingSongIds: string[];
}

interface MultitrackUploadModalProps {
    files: File[];
    folders?: DroppedFolder[];
    existingFiles?: SongFile[];
    targetPlaylist?: TargetPlaylist;
    initialPlaylistName?: string;
    isSingle?: boolean;
}

export default function MultitrackUploadModal({
    files,
    folders,
    existingFiles,
    targetPlaylist,
    initialPlaylistName,
    isSingle = false,
}: MultitrackUploadModalProps) {
    const { CloseDialog, OpenDialog, LockClosing, UnlockClosing } = useDialog();
    const refreshActive = useSongListRefresh((s) => s.refreshActive);
    const refreshPlaylists = usePlaylistListRefresh((s) => s.refresh);
    const toaster = useToaster();

    const [playlistMode, setPlaylistMode] = useState(true);
    const [playlistName, setPlaylistName] = useState(initialPlaylistName ?? '');
    const [albumArtists, setAlbumArtists] = useState<ArtistItem[]>(targetPlaylist?.artists ?? []);
    const [year, setYear] = useState<number | undefined>();
    const [tags, setTags] = useState<ChipEntry[]>([]);
    const [cover, setCover] = useState<File | undefined>();
    const [existingCoverFile, setExistingCoverFile] = useState<SongFile | undefined>();
    const coverUpload = useEagerFileUpload();

    const coverPreviewUrl = useObjectUrl(cover);
    const coverUrl = cover === undefined ? buildCoverUrl(existingCoverFile?.path) : coverPreviewUrl;

    function handleCoverChange(file: File) {
        setCover(file);
        coverUpload.startUpload(file);
    }

    function handleCoverPick(file: SongFile) {
        coverUpload.cancel();
        setCover(undefined);
        setExistingCoverFile(file);
    }

    function handleImageFile(file: File) {
        if (playlistMode && !targetPlaylist) {
            handleCoverChange(file);
            return;
        }
        toaster.bake({
            title: 'image skipped',
            description: `${file.name} looks like cover art, not a track — enable playlist mode to use it as the cover`,
            level: 'Warn',
            isDismissable: true,
        });
    }

    function handleExistingImageFile(file: SongFile) {
        if (playlistMode && !targetPlaylist && file.id) {
            setExistingCoverFile(file);
            return;
        }
        toaster.bake({
            title: 'image skipped',
            description: `${file.path ?? 'a file'} looks like cover art, not a track — enable playlist mode to use it as the cover`,
            level: 'Warn',
            isDismissable: true,
        });
    }

    function resolveCoverFileId(): Promise<string | undefined> {
        if (cover !== undefined) return coverUpload.resolveFileId();
        return Promise.resolve(existingCoverFile?.id);
    }

    const trackDrafts = useTrackDrafts(
        files,
        folders ?? [],
        existingFiles ?? [],
        handleImageFile,
        handleExistingImageFile,
    );

    useBackGuard(!targetPlaylist, handleBack);

    function handleBack() {
        CloseDialog();
        OpenDialog(
            <Suspense fallback={null}>
                <AddTrackDialog />
            </Suspense>,
        );
    }

    const soleTrack = isSingle ? trackDrafts.tracks[0] : undefined;
    const effectiveName = isSingle ? (soleTrack?.title ?? '') : playlistName;
    const effectiveArtists = isSingle ? (soleTrack?.artists ?? []) : albumArtists;

    const submitState = useMultitrackSubmit({
        tracks: trackDrafts.tracks,
        playlistMode,
        playlistName: effectiveName,
        isSingle,
        albumArtists: effectiveArtists,
        year,
        tags,
        hasCover: cover !== undefined || existingCoverFile !== undefined,
        resolveCoverFileId,
        targetPlaylistUuid: targetPlaylist?.uuid,
        CloseDialog,
        LockClosing,
        UnlockClosing,
        refreshActive,
        refreshPlaylists,
    });

    const summary = useMultitrackSummary({
        tracks: trackDrafts.tracks,
        playlistMode,
        playlistName: effectiveName,
        isSingle,
        albumArtists: effectiveArtists,
        targetPlaylistUuid: targetPlaylist?.uuid,
    });

    const excludedSongIds = new Set([...summary.linkedSongIds, ...(targetPlaylist?.existingSongIds ?? [])]);
    const failedCount = trackDrafts.tracks.filter((t) => t.uploadStatus === 'error').length;
    const isSingleFolder = useMemo(
        () => isSingleFolderInput(folders ?? [], existingFiles ?? []),
        [folders, existingFiles],
    );

    const { loadArtistOptions, onCreateArtist } = useArtistLookup();

    return (
        <div className={cls.PanelContainer} role="dialog" aria-modal="true" aria-labelledby="multitrack-title">
            <div className={cls.PanelHeader}>
                <div className={cls.HeaderLeft}>
                    {!targetPlaylist && <BackButton onClick={handleBack} />}
                    <span id="multitrack-title" className={cls.PanelTitle}>
                        {summary.titleText}
                    </span>
                    <span className={cls.PanelMeta}>
                        {trackDrafts.tracks.length} {trackDrafts.tracks.length === 1 ? 'file' : 'files'} ·{' '}
                        {formatBytes(summary.totalBytes)}
                    </span>
                </div>
                <ModalClose
                    className={modalCloseCls.ModalCloseButton}
                    onClick={CloseDialog}
                    disabled={submitState.submitting}
                />
            </div>

            <div className={cls.PanelBody}>
                {!targetPlaylist && !isSingle && (
                    <PlaylistToggleRow checked={playlistMode} onChange={setPlaylistMode} />
                )}

                {playlistMode && !targetPlaylist && (
                    <PlaylistDetailsPanel
                        onCoverUpload={handleCoverChange}
                        onCoverPick={handleCoverPick}
                        coverUrl={coverUrl}
                        coverUploadProgress={coverUpload.progress}
                        disabled={submitState.submitting}
                        playlistName={playlistName}
                        onNameChange={setPlaylistName}
                        albumArtists={albumArtists}
                        onAlbumArtistsChange={setAlbumArtists}
                        totalDurationSec={summary.totalDuration}
                        trackCount={trackDrafts.tracks.length}
                        year={year}
                        onYearChange={setYear}
                        loadArtistOptions={loadArtistOptions}
                        onCreateArtist={onCreateArtist}
                        isSingle={isSingle}
                        tags={tags}
                        onTagsChange={setTags}
                    />
                )}

                <TrackList
                    tracks={trackDrafts.tracks}
                    albumArtists={playlistMode ? albumArtists : []}
                    onTitleChange={trackDrafts.handleTitleChange}
                    onArtistsChange={trackDrafts.handleArtistsChange}
                    onRemove={trackDrafts.handleRemove}
                    onRetry={trackDrafts.handleRetry}
                    onReorder={trackDrafts.handleReorder}
                    onAddFiles={trackDrafts.handleAddFiles}
                    onCleanNames={trackDrafts.handleCleanNumbers}
                    loadArtistOptions={loadArtistOptions}
                    onCreateArtist={onCreateArtist}
                    showSearchBox={playlistMode && !isSingle}
                    excludedSongIds={excludedSongIds}
                    onAddSong={trackDrafts.handleAddSong}
                    flatList={isSingleFolder}
                />
            </div>

            <div className={cls.PanelFooter}>
                <span className={cls.ValidationHint}>{summary.validationHint}</span>
                {failedCount > 0 && (
                    <Button
                        type="button"
                        variant="danger"
                        className={cls.RetryAllButton}
                        onClick={trackDrafts.handleRetryAll}
                        aria-label={`retry ${failedCount} failed ${failedCount === 1 ? 'track' : 'tracks'}`}
                    >
                        <RetryAllIcon />
                        {failedCount}
                    </Button>
                )}
                <Button
                    type="button"
                    variant="primary"
                    className={cn(
                        cls.SubmitButton,
                        summary.isValid && !submitState.submitting ? cls.SubmitReady : cls.SubmitDisabled,
                    )}
                    onClick={submitState.handleSubmit}
                    disabled={!summary.isValid || submitState.submitting}
                >
                    {submitState.submitting ? 'uploading…' : summary.submitLabel}
                    {!submitState.submitting && <ChevronRightIcon />}
                </Button>
            </div>
        </div>
    );
}
