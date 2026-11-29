// The trim editor's arithmetic, kept apart from the canvas so the rules read like the app's.

export const MIN_KEPT_MS = 100;
export const DEFAULT_CUT_MS = 5_000;
export const SEEK_STEP_MS = 5_000;
export const STEPS_MS = [-1_000, -100, 100, 1_000];
/** A seek to the end lands this far before it, so the new ending is heard. */
const END_LEAD_MS = 2_000;
const JOIN_LEAD_MS = 2_000;
const MIN_TAIL_MS = 100;
const SNAP_WINDOW_MS = 300;
/** A level this low, on a waveform normalised to its loudest moment, is heard as silence. */
const SILENCE_LEVEL = 0.04;

export type Handle = { kind: "start" } | { kind: "end" } | { kind: "cutStart"; i: number } | { kind: "cutEnd"; i: number };

export interface TrimState {
    durationMs: number;
    startMs: number;
    endMs: number;
    /** Sorted pieces cut out of the middle, each [from, to]. */
    cuts: [number, number][];
}

export function positionOf(s: TrimState, h: Handle): number {
    switch (h.kind) {
        case "start":
            return s.startMs;
        case "end":
            return s.endMs;
        case "cutStart":
            return s.cuts[h.i]?.[0] ?? s.startMs;
        case "cutEnd":
            return s.cuts[h.i]?.[1] ?? s.endMs;
    }
}

/** Moves [h] to [ms], held inside its neighbours so the range never turns inside out. */
export function moved(s: TrimState, h: Handle, ms: number): TrimState {
    const at = Math.round(Math.min(Math.max(ms, 0), s.durationMs));
    const cuts = s.cuts.map((c) => [...c] as [number, number]);
    switch (h.kind) {
        case "start":
            return { ...s, startMs: Math.min(at, s.endMs - MIN_KEPT_MS) };
        case "end":
            return { ...s, endMs: Math.max(at, s.startMs + MIN_KEPT_MS) };
        case "cutStart": {
            const c = cuts[h.i];
            if (c) c[0] = Math.min(Math.max(at, s.startMs), c[1] - MIN_KEPT_MS);
            return { ...s, cuts };
        }
        case "cutEnd": {
            const c = cuts[h.i];
            if (c) c[1] = Math.max(Math.min(at, s.endMs), c[0] + MIN_KEPT_MS);
            return { ...s, cuts };
        }
    }
}

export function withoutCut(s: TrimState, i: number): TrimState {
    return { ...s, cuts: s.cuts.filter((_, j) => j !== i) };
}

export function withCut(s: TrimState, centreMs: number): TrimState | null {
    const half = DEFAULT_CUT_MS / 2;
    const from = Math.min(Math.max(centreMs - half, s.startMs), s.endMs);
    const to = Math.min(Math.max(centreMs + half, from), s.endMs);
    if (to - from < MIN_KEPT_MS) return null;
    return { ...s, cuts: [...s.cuts, [from, to]] };
}

/** The kept length: the range minus every cut inside it. */
export function keptMs(s: TrimState): number {
    const cut = s.cuts.reduce((sum, [a, b]) => sum + Math.max(0, Math.min(b, s.endMs) - Math.max(a, s.startMs)), 0);
    return Math.max(0, s.endMs - s.startMs - cut);
}

/** Where [ms] of the old file lands in the trimmed one: a place inside a cut goes to the join after it. */
export function positionAfterTrim(s: TrimState, ms: number): number {
    const at = Math.min(Math.max(ms, s.startMs), s.endMs);
    const cutBefore = s.cuts.reduce((sum, [a, b]) => sum + Math.max(0, Math.min(b, at) - Math.max(a, s.startMs)), 0);
    return Math.max(0, at - s.startMs - cutBefore);
}

/** The quiet moment nearest to [ms] within 300 ms either side, or null when the music does not pause there. */
export function quietNear(peaks: number[] | null, durationMs: number, ms: number): number | null {
    if (!peaks || peaks.length === 0 || durationMs <= 0) return null;
    const indexOf = (t: number) => Math.min(Math.max(Math.floor((t * peaks.length) / durationMs), 0), peaks.length - 1);
    const msOf = (i: number) => (i * durationMs) / peaks.length;
    const centre = indexOf(ms);
    const reach = Math.max(1, Math.floor((SNAP_WINDOW_MS * peaks.length) / durationMs));
    for (let offset = 0; offset <= reach; offset++) {
        for (const i of [centre - offset, centre + offset]) {
            if (i >= 0 && i < peaks.length && peaks[i] <= SILENCE_LEVEL) return Math.round(msOf(i) + (msOf(i + 1) - msOf(i)) / 2);
        }
    }
    return null;
}

/** Where a preview playing at [ms] should be: past a cut, or null once it has run off the end. */
export function previewPosition(s: TrimState, ms: number): number | null {
    if (ms < s.startMs) return s.startMs;
    if (ms >= s.endMs) return null;
    const inside = s.cuts.find(([a, b]) => ms >= a && ms < b);
    return inside ? inside[1] : ms;
}

/** Where a place asked for lands: inside what is kept, short of its very end. */
export function placed(s: TrimState, ms: number): number {
    return Math.round(Math.min(Math.max(ms, s.startMs), Math.max(s.endMs - MIN_TAIL_MS, s.startMs)));
}

/** Where a seek held to an edge goes: the kept start, or just before the kept end. */
export function edgeOf(s: TrimState, forward: boolean): number {
    return placed(s, forward ? s.endMs - END_LEAD_MS : s.startMs);
}

/** The place kept inside the range as edges move under it; null when it may stay where it is. */
export function followedEdges(s: TrimState, ms: number): number | null {
    if (ms < 0) return null;
    if (ms < s.startMs) return placed(s, s.startMs);
    if (ms >= s.endMs) return placed(s, s.endMs - END_LEAD_MS);
    return null;
}

/** A couple of seconds either side of every cut, in order, to hear whether a join clicks. */
export function joinWindows(s: TrimState): [number, number][] {
    return [...s.cuts]
        .sort((a, b) => a[0] - b[0])
        .map(([a, b]) => [Math.max(a - JOIN_LEAD_MS, s.startMs), Math.min(b + JOIN_LEAD_MS, s.endMs)]);
}

export interface Viewport {
    startMs: number;
    spanMs: number;
}

export function clampViewport(v: Viewport, durationMs: number): Viewport {
    const spanMs = Math.min(Math.max(v.spanMs, Math.min(2_000, durationMs)), durationMs);
    return { spanMs, startMs: Math.min(Math.max(v.startMs, 0), durationMs - spanMs) };
}

export function zoomed(v: Viewport, factor: number, focusMs: number, durationMs: number): Viewport {
    const spanMs = v.spanMs / factor;
    const ratio = (focusMs - v.startMs) / v.spanMs;
    return clampViewport({ spanMs, startMs: focusMs - ratio * spanMs }, durationMs);
}

/** "m:ss.t", or "h:mm:ss.t" past an hour; the editor moves in tenths, so it shows them. */
export function formatMs(ms: number): string {
    const total = Math.max(0, Math.round(ms));
    const h = Math.floor(total / 3_600_000);
    const m = Math.floor((total % 3_600_000) / 60_000);
    const s = Math.floor((total % 60_000) / 1000);
    const tenth = Math.floor((total % 1000) / 100);
    const mm = h > 0 ? `${h}:${String(m).padStart(2, "0")}` : String(m);
    return `${mm}:${String(s).padStart(2, "0")}.${tenth}`;
}

/** What was typed into a time field: "1:02.5", "62.5", "62", "1:02,5" and "1:02:03" read; anything else is null. */
export function parseTrimTime(text: string): number | null {
    const parts = text.trim().replace(",", ".").split(":");
    if (parts.length > 3 || parts.some((p) => p.trim() === "")) return null;
    const seconds = Number(parts[parts.length - 1]);
    if (!Number.isFinite(seconds) || seconds < 0) return null;
    let minutes = 0;
    for (const part of parts.slice(0, -1)) {
        if (!/^\d+$/.test(part.trim())) return null;
        minutes = minutes * 60 + Number(part);
    }
    return minutes * 60_000 + Math.round(seconds * 1000);
}
