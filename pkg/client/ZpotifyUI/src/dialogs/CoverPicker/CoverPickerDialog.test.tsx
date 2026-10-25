import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';

import CoverPickerDialog from '@/dialogs/CoverPicker/CoverPickerDialog.tsx';
import { fileService } from '@/shared/api/FileService.ts';
import type { ImageFilePage } from '@/shared/api/FileService.ts';

const popDialogMock = vi.fn();
vi.mock('@/app/hooks/Dialog.tsx', () => ({
    useDialog: () => ({ PopDialog: popDialogMock }),
}));

vi.mock('@/shared/api/FileService.ts', () => ({
    fileService: { searchImageFiles: vi.fn() },
}));

const FRONT: ImageFilePage = {
    files: [
        { id: '11', path: 'tmp/1/Album/1.jpg', isPending: true },
        { id: '12', path: 'tmp/1/Album/Back/1.jpg', isPending: true },
    ],
    total: 2,
};

function renderDialog() {
    const onPick = vi.fn();
    const onUpload = vi.fn();
    const client = new QueryClient();
    render(
        <QueryClientProvider client={client}>
            <CoverPickerDialog onPick={onPick} onUpload={onUpload} />
        </QueryClientProvider>,
    );
    return { onPick, onUpload };
}

describe('CoverPickerDialog', () => {
    beforeEach(() => {
        vi.mocked(fileService.searchImageFiles).mockReset();
        popDialogMock.mockReset();
    });

    afterEach(cleanup);

    it('shows the full path of every image so equal file names can be told apart', async () => {
        vi.mocked(fileService.searchImageFiles).mockResolvedValue(FRONT);
        renderDialog();

        expect(await screen.findByTitle('tmp/1/Album/1.jpg')).toBeTruthy();
        expect(screen.getByTitle('tmp/1/Album/Back/1.jpg')).toBeTruthy();
    });

    it('calls onPick with the id and path and closes itself when a row is clicked', async () => {
        vi.mocked(fileService.searchImageFiles).mockResolvedValue(FRONT);
        const { onPick } = renderDialog();

        fireEvent.click(await screen.findByTitle('tmp/1/Album/Back/1.jpg'));

        expect(onPick).toHaveBeenCalledWith({ id: '12', path: 'tmp/1/Album/Back/1.jpg' });
        expect(popDialogMock).toHaveBeenCalledTimes(1);
    });

    it('shows an empty message when nothing matches', async () => {
        vi.mocked(fileService.searchImageFiles).mockResolvedValue({ files: [], total: 0 });
        renderDialog();

        expect(await screen.findByText('No images found')).toBeTruthy();
    });

    it('shows a loading skeleton until the first page arrives', async () => {
        vi.mocked(fileService.searchImageFiles).mockResolvedValue(FRONT);
        renderDialog();

        expect(screen.getByLabelText('Loading images')).toBeTruthy();
        await screen.findByTitle('tmp/1/Album/1.jpg');
    });

    it('shows the error and reloads the list on Retry', async () => {
        vi.mocked(fileService.searchImageFiles).mockRejectedValueOnce(new Error('search failed'));
        vi.mocked(fileService.searchImageFiles).mockResolvedValue(FRONT);
        renderDialog();

        expect(await screen.findByText('search failed')).toBeTruthy();
        fireEvent.click(screen.getByText('Retry'));

        expect(await screen.findByTitle('tmp/1/Album/1.jpg')).toBeTruthy();
    });

    it('searches the downloaded scope when the downloaded tab is selected', async () => {
        vi.mocked(fileService.searchImageFiles).mockResolvedValue(FRONT);
        renderDialog();
        await screen.findByTitle('tmp/1/Album/1.jpg');

        fireEvent.click(screen.getByText('downloaded'));

        await waitFor(() =>
            expect(fileService.searchImageFiles).toHaveBeenLastCalledWith(
                expect.objectContaining({ scope: 'pending', offset: 0 }),
            ),
        );
    });

    it('searches by the typed path after a pause', async () => {
        vi.mocked(fileService.searchImageFiles).mockResolvedValue(FRONT);
        renderDialog();
        await screen.findByTitle('tmp/1/Album/1.jpg');

        fireEvent.change(screen.getByRole('textbox'), { target: { value: 'Album' } });

        await waitFor(() =>
            expect(fileService.searchImageFiles).toHaveBeenLastCalledWith(expect.objectContaining({ query: 'Album' })),
        );
    });

    it('passes a chosen file to onUpload and closes itself', async () => {
        vi.mocked(fileService.searchImageFiles).mockResolvedValue(FRONT);
        const { onUpload } = renderDialog();
        await screen.findByTitle('tmp/1/Album/1.jpg');

        const file = new File(['x'], 'cover.png', { type: 'image/png' });
        const input = document.querySelector('input[type="file"]') as HTMLInputElement;
        fireEvent.change(input, { target: { files: [file] } });

        expect(onUpload).toHaveBeenCalledWith(file);
        expect(popDialogMock).toHaveBeenCalledTimes(1);
    });
});
