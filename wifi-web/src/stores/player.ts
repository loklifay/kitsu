import { writable, get } from "svelte/store";
import type { Track } from "../lib/types";

interface PlayerState {
    track: Track | null;
    playing: boolean;
    /** Folded down to its cover; the music goes on. */
    collapsed: boolean;
}

// The list the player navigates with next/prev, set whenever playback starts from a list.
let context: Track[] = [];

/** Where the playing track resumes after its file was rewritten, mapped through the trim; keyed by track id. */
let remap: { id: number; map: (ms: number) => number } | null = null;

function createPlayer() {
    const store = writable<PlayerState>({ track: null, playing: false, collapsed: false });
    const { subscribe, update } = store;

    function play(track: Track, list?: Track[]): void {
        if (list && list.length > 0) context = list;
        update((s) => ({ ...s, track, playing: true }));
    }

    function step(dir: 1 | -1): void {
        const cur = get(store).track;
        if (!cur || context.length === 0) return;
        const i = context.findIndex((t) => t.id === cur.id);
        if (i === -1) return;
        const next = context[(i + dir + context.length) % context.length];
        update((s) => ({ ...s, track: next, playing: true }));
    }

    // Advance when a track finishes, stopping at the end of the list (no wrap-around).
    function endedNext(): void {
        const cur = get(store).track;
        const i = cur ? context.findIndex((t) => t.id === cur.id) : -1;
        if (i === -1 || i >= context.length - 1) {
            update((s) => ({ ...s, track: null, playing: false }));
            return;
        }
        update((s) => ({ ...s, track: context[i + 1], playing: true }));
    }

    /** A reloaded library hands the player the fresh row of what it plays: a rewritten file has a new stream URL. */
    function refresh(tracks: Track[]): void {
        const byId = new Map(tracks.map((t) => [t.id, t]));
        context = context.map((t) => byId.get(t.id) ?? t);
        const cur = get(store).track;
        const fresh = cur ? byId.get(cur.id) : undefined;
        if (cur && fresh && fresh.modifiedMs !== cur.modifiedMs) update((s) => ({ ...s, track: fresh }));
    }

    return {
        subscribe,
        play,
        next: (): void => step(1),
        prev: (): void => step(-1),
        endedNext,
        refresh,
        setPlaying: (playing: boolean): void => update((s) => ({ ...s, playing })),
        /** The bar follows `playing`, so a menu anywhere on the page can pause it. */
        toggle: (): void => update((s) => ({ ...s, playing: s.track !== null && !s.playing })),
        stop: (): void => update((s) => ({ ...s, track: null, playing: false, collapsed: false })),
        setCollapsed: (collapsed: boolean): void => update((s) => ({ ...s, collapsed })),
        /** Called by a trim that replaced [id]'s file; the bar applies it when the new file loads. */
        remapAfterRewrite: (id: number, map: (ms: number) => number): void => {
            remap = { id, map };
        },
        takeRemap: (id: number): ((ms: number) => number) | null => {
            if (remap?.id !== id) return null;
            const map = remap.map;
            remap = null;
            return map;
        },
    };
}

export const player = createPlayer();
