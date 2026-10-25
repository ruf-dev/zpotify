import { useRef, useState } from 'react';
import { Button, Input, ModalClose } from '@vervstack/chures';

import cls from '@/dialogs/CoverPicker/CoverPickerDialog.module.css';
import modalCloseCls from '@/shared/ui/ModalCloseButton.module.css';
import CoverPickerRow from '@/dialogs/CoverPicker/components/CoverPickerRow/CoverPickerRow.tsx';
import CoverPickerSkeleton from '@/dialogs/CoverPicker/components/CoverPickerSkeleton/CoverPickerSkeleton.tsx';
import { useCoverImageSearch } from '@/dialogs/CoverPicker/useCoverImageSearch.ts';
import { useDebouncedValue } from '@/dialogs/CoverPicker/useDebouncedValue.ts';
import SegmentTabBar from '@/components/tabs/SegmentTabBar.tsx';
import type { Tab } from '@/components/tabs/SegmentTabBar.tsx';
import type { SongFile } from '@/app/api/zpotify';
import { useDialog } from '@/app/hooks/Dialog.tsx';
import type { ImageFileItem, ImageScope } from '@/shared/api/FileService.ts';

const DEBOUNCE_MS = 250;
const LOAD_MORE_THRESHOLD_PX = 120;

const SCOPE_TABS: Tab[] = [
    { id: 'all', label: 'all' },
    { id: 'pending', label: 'downloaded' },
    { id: 'installed', label: 'installed' },
];

interface Props {
    onPick: (file: SongFile) => void;
    onUpload: (file: File) => void;
}

function errorMessage(error: unknown): string {
    return error instanceof Error && error.message ? error.message : 'Failed to load images';
}

export default function CoverPickerDialog({ onPick, onUpload }: Props) {
    const { PopDialog } = useDialog();
    const fileInputRef = useRef<HTMLInputElement>(null);

    const [query, setQuery] = useState('');
    const [scope, setScope] = useState<ImageScope>('all');
    const debouncedQuery = useDebouncedValue(query.trim(), DEBOUNCE_MS);
    const search = useCoverImageSearch(debouncedQuery, scope);

    function handlePick(file: ImageFileItem) {
        PopDialog();
        onPick({ id: file.id, path: file.path });
    }

    function handleUploadClick() {
        fileInputRef.current?.click();
    }

    function handleFileChange(e: React.ChangeEvent<HTMLInputElement>) {
        const file = e.target.files?.[0];
        if (!file) return;
        PopDialog();
        onUpload(file);
    }

    function handleScopeChange(tabId: string) {
        setScope(tabId as ImageScope);
    }

    function handleScroll(e: React.UIEvent<HTMLDivElement>) {
        const { scrollHeight, scrollTop, clientHeight } = e.currentTarget;
        const isNearBottom = scrollHeight - scrollTop - clientHeight < LOAD_MORE_THRESHOLD_PX;
        if (isNearBottom && search.hasNextPage && !search.isFetchingNextPage) {
            search.loadMore();
        }
    }

    function handleRetry() {
        search.retry();
    }

    function renderList() {
        if (search.isLoading) return <CoverPickerSkeleton />;
        if (search.isError) {
            return (
                <div className={cls.StateBlock}>
                    <span className={cls.Message}>{errorMessage(search.error)}</span>
                    <Button variant="secondary" onClick={handleRetry}>
                        Retry
                    </Button>
                </div>
            );
        }
        if (search.files.length === 0) {
            return <span className={cls.Message}>No images found</span>;
        }

        return (
            <>
                {search.files.map((file) => (
                    <CoverPickerRow key={file.id} file={file} onPick={handlePick} />
                ))}
                {search.isFetchingNextPage && <CoverPickerSkeleton />}
            </>
        );
    }

    return (
        <div className={cls.CoverPickerDialogContainer} role="dialog" aria-modal="true" aria-label="Choose cover">
            <div className={cls.Header}>
                <span className={cls.Title}>Choose cover</span>
                <div className={cls.HeaderActions}>
                    <Button variant="secondary" onClick={handleUploadClick}>
                        Upload new file
                    </Button>
                    <ModalClose className={modalCloseCls.ModalCloseButton} onClick={PopDialog} />
                </div>
                <input
                    ref={fileInputRef}
                    type="file"
                    accept="image/*"
                    className={cls.HiddenInput}
                    onChange={handleFileChange}
                />
            </div>

            <div className={cls.Controls}>
                <Input value={query} setValue={setQuery} placeholder="search by path, e.g. album folder name…" />
                <SegmentTabBar tabs={SCOPE_TABS} activeId={scope} onChange={handleScopeChange} />
            </div>

            <div className={cls.List} onScroll={handleScroll}>
                {renderList()}
            </div>
        </div>
    );
}
