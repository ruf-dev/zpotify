const DEVICE_ID_KEY = 'zpotify-crossplay-device-id-v1';
const STREAM_ID_KEY = 'zpotify-crossplay-stream-id-v1';
const CLIENT_SEQ_KEY = 'zpotify-crossplay-client-seq-v1';

const MAX_DEVICE_NAME_LENGTH = 100;

export interface CrossPlayIdentity {
    deviceId: string;
    streamId: string;
}

export function newOpaqueUuid(): string {
    if (typeof globalThis.crypto?.randomUUID === 'function') {
        return globalThis.crypto.randomUUID();
    }
    return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (character) => {
        const random = Math.floor(Math.random() * 16);
        const value = character === 'x' ? random : (random & 0x3) | 0x8;
        return value.toString(16);
    });
}

export function getCrossPlayDeviceId(storage: Storage): string {
    return readOrCreate(storage, DEVICE_ID_KEY);
}

export function getCrossPlayStreamId(storage: Storage): string {
    return readOrCreate(storage, STREAM_ID_KEY);
}

export function getCrossPlayIdentity(storage: Storage): CrossPlayIdentity {
    return {
        deviceId: getCrossPlayDeviceId(storage),
        streamId: getCrossPlayStreamId(storage),
    };
}

// Persisted synchronously before each report so client_seq never regresses for this stream_id across restarts.
export function nextClientSeq(storage: Storage): string {
    const raw = storage.getItem(CLIENT_SEQ_KEY);
    const current = raw === null ? 0 : Number(raw);
    const next = Number.isSafeInteger(current) && current >= 0 ? current + 1 : 1;
    storage.setItem(CLIENT_SEQ_KEY, String(next));
    return String(next);
}

export function getCrossPlayDeviceName(nav: Navigator = navigator): string {
    const ua = nav.userAgent || '';
    const browser = detectBrowserName(ua);
    const extended = nav as Navigator & { userAgentData?: { platform?: string } };
    const platform = extended.userAgentData?.platform || nav.platform || '';
    const label = platform ? `${browser} on ${platform}` : browser;
    return label.slice(0, MAX_DEVICE_NAME_LENGTH);
}

function readOrCreate(storage: Storage, key: string): string {
    const existing = storage.getItem(key);
    if (existing) return existing;
    const created = newOpaqueUuid();
    storage.setItem(key, created);
    return created;
}

function detectBrowserName(ua: string): string {
    if (ua.includes('Edg/')) return 'Edge';
    if (ua.includes('Firefox/')) return 'Firefox';
    if (ua.includes('Chrome/') || ua.includes('CriOS/')) return 'Chrome';
    if (ua.includes('Safari/')) return 'Safari';
    return 'Browser';
}
