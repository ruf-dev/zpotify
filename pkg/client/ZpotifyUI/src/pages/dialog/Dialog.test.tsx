import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { act, cleanup, fireEvent, render, screen } from '@testing-library/react';

import { useDialog } from '@/app/hooks/Dialog.tsx';
import Dialog from '@/pages/dialog/Dialog.tsx';

function openBaseAndPushTop() {
    act(() => {
        useDialog.getState().OpenDialog(<div>base dialog</div>);
        useDialog.getState().PushDialog(<div>top dialog</div>);
    });
}

describe('Dialog stack', () => {
    beforeEach(() => {
        useDialog.setState({ layers: [], IsClickOffClosesDialog: true });
    });

    afterEach(() => {
        cleanup();
    });

    it('keeps the lower dialog mounted while a pushed one is on top', () => {
        render(<Dialog />);
        openBaseAndPushTop();

        expect(screen.getByText('base dialog')).toBeTruthy();
        expect(screen.getByText('top dialog')).toBeTruthy();
    });

    it('closes only the top dialog on Escape', () => {
        render(<Dialog />);
        openBaseAndPushTop();

        fireEvent.keyDown(window, { key: 'Escape' });

        expect(screen.queryByText('top dialog')).toBeNull();
        expect(screen.getByText('base dialog')).toBeTruthy();
    });

    it('closes only the top dialog on a backdrop click', () => {
        render(<Dialog />);
        openBaseAndPushTop();

        const topBackdrop = screen.getByText('top dialog').parentElement as HTMLElement;
        fireEvent.mouseDown(topBackdrop);

        expect(screen.queryByText('top dialog')).toBeNull();
        expect(screen.getByText('base dialog')).toBeTruthy();
    });

    it('does not close the lower dialog when its backdrop is clicked under a top layer', () => {
        render(<Dialog />);
        openBaseAndPushTop();

        const baseBackdrop = screen.getByText('base dialog').parentElement as HTMLElement;
        fireEvent.mouseDown(baseBackdrop);

        expect(screen.getByText('top dialog')).toBeTruthy();
        expect(screen.getByText('base dialog')).toBeTruthy();
    });

    it('pops the top dialog even when closing is locked', () => {
        render(<Dialog />);
        openBaseAndPushTop();
        act(() => {
            useDialog.getState().LockClosing();
        });

        act(() => {
            useDialog.getState().PopDialog();
        });

        expect(screen.queryByText('top dialog')).toBeNull();
        expect(screen.getByText('base dialog')).toBeTruthy();
    });

    it('ignores CloseDialog while closing is locked', () => {
        render(<Dialog />);
        openBaseAndPushTop();
        act(() => {
            useDialog.getState().LockClosing();
        });

        fireEvent.keyDown(window, { key: 'Escape' });

        expect(screen.getByText('top dialog')).toBeTruthy();
    });

    it('replaces the whole stack on OpenDialog', () => {
        render(<Dialog />);
        openBaseAndPushTop();

        act(() => {
            useDialog.getState().OpenDialog(<div>fresh dialog</div>);
        });

        expect(screen.queryByText('base dialog')).toBeNull();
        expect(screen.queryByText('top dialog')).toBeNull();
        expect(screen.getByText('fresh dialog')).toBeTruthy();
    });
});
