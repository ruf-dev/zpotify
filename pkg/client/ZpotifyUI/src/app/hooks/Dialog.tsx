import { create } from 'zustand';
import React from 'react';

export interface DialogManager {
    // Bottom to top: every layer stays mounted, only the last one is interactive.
    layers: React.JSX.Element[][];

    IsClickOffClosesDialog: boolean;

    LockClosing(): void;

    UnlockClosing(): void;

    // Replaces the whole stack with a single layer.
    OpenDialog(...children: React.JSX.Element[]): void;

    // Opens a layer above the current ones, keeping them mounted.
    PushDialog(...children: React.JSX.Element[]): void;

    // Removes the top layer regardless of the closing lock.
    PopDialog(): void;

    // User-initiated close: removes the top layer unless closing is locked.
    CloseDialog(): void;
}

export const useDialog = create<DialogManager>((set, get) => ({
    layers: [],
    IsClickOffClosesDialog: true,

    LockClosing() {
        set({ IsClickOffClosesDialog: false });
    },
    UnlockClosing() {
        set({ IsClickOffClosesDialog: true });
    },

    OpenDialog(...children: React.JSX.Element[]) {
        set({ layers: [children] });
    },

    PushDialog(...children: React.JSX.Element[]) {
        set({ layers: [...get().layers, children] });
    },

    PopDialog() {
        set({ layers: get().layers.slice(0, -1) });
    },

    CloseDialog() {
        const { IsClickOffClosesDialog, PopDialog } = get();
        if (IsClickOffClosesDialog) {
            PopDialog();
        }
    },
}));
