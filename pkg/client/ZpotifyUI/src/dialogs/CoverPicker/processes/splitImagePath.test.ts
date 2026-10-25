import { describe, expect, it } from 'vitest';

import { splitImagePath } from '@/dialogs/CoverPicker/processes/splitImagePath.ts';

describe('splitImagePath', () => {
    it('keeps the whole folder chain and the file name apart', () => {
        expect(splitImagePath('tmp/7/Album/Back/1.jpg')).toEqual({ folder: 'tmp/7/Album/Back/', name: '1.jpg' });
    });

    it('returns an empty folder for a bare file name', () => {
        expect(splitImagePath('cover.png')).toEqual({ folder: '', name: 'cover.png' });
    });

    it('splits a root-level file inside a single folder', () => {
        expect(splitImagePath('library/cover.webp')).toEqual({ folder: 'library/', name: 'cover.webp' });
    });

    it('returns an empty name when the path ends with a slash', () => {
        expect(splitImagePath('Album/')).toEqual({ folder: 'Album/', name: '' });
    });
});
