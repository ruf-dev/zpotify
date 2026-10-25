export interface SplitImagePath {
    folder: string;
    name: string;
}

export function splitImagePath(path: string): SplitImagePath {
    const lastSlash = path.lastIndexOf('/');
    if (lastSlash === -1) return { folder: '', name: path };

    return { folder: path.slice(0, lastSlash + 1), name: path.slice(lastSlash + 1) };
}
