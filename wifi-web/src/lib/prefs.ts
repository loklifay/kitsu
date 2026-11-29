// Per-browser conveniences; a private window or blocked storage simply starts from the defaults.

/** Shared by the sidebar and the phone's chip row, so the two agree on what is open. */
export const PLAYLISTS_EXPANDED_KEY = "kitsu-wifi-playlists-expanded";
export const ARTISTS_EXPANDED_KEY = "kitsu-wifi-artists-expanded";

export function readPref<T>(key: string, fallback: T): T {
    try {
        const raw = localStorage.getItem(key);
        return raw === null ? fallback : (JSON.parse(raw) as T);
    } catch {
        return fallback;
    }
}

export function writePref(key: string, value: unknown): void {
    try {
        localStorage.setItem(key, JSON.stringify(value));
    } catch {
        /* private mode */
    }
}
