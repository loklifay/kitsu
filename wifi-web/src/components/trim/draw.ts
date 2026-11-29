import type { TrimState, Viewport } from "../../lib/trim";

export interface WaveColors {
    fg: string;
    dim: string;
    danger: string;
}

export function waveColors(el: Element): WaveColors {
    const css = getComputedStyle(el);
    return {
        fg: css.getPropertyValue("--fg").trim(),
        dim: css.getPropertyValue("--fg-dim").trim(),
        danger: css.getPropertyValue("--danger").trim(),
    };
}

/** Sizes the canvas for the screen's pixel density and hands back a context drawing in CSS pixels. */
export function prepare(canvas: HTMLCanvasElement, width: number): { ctx: CanvasRenderingContext2D; h: number } | null {
    const ctx = canvas.getContext("2d");
    if (!ctx) return null;
    const dpr = window.devicePixelRatio || 1;
    const h = canvas.clientHeight;
    canvas.width = Math.round(width * dpr);
    canvas.height = Math.round(h * dpr);
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, width, h);
    return { ctx, h };
}

/** Bars every [step] px over [view]: kept audio solid, the rest dimmed, cuts tinted. */
export function drawLevels(
    ctx: CanvasRenderingContext2D,
    width: number,
    h: number,
    peaks: number[] | null,
    trim: TrimState,
    view: Viewport,
    colors: WaveColors,
    step = 2,
): void {
    const msOf = (x: number) => view.startMs + (x / width) * view.spanMs;
    const mid = h / 2;
    for (let x = 0; x < width; x += step) {
        const t0 = msOf(x);
        const t1 = msOf(x + step);
        let level = 0.04;
        if (peaks) {
            const i0 = Math.floor((t0 / trim.durationMs) * peaks.length);
            const i1 = Math.max(i0 + 1, Math.ceil((t1 / trim.durationMs) * peaks.length));
            for (let i = Math.max(0, i0); i < Math.min(peaks.length, i1); i++) level = Math.max(level, peaks[i]);
        }
        const inCut = trim.cuts.some(([a, b]) => t0 >= a && t0 < b);
        const kept = t0 >= trim.startMs && t0 < trim.endMs && !inCut;
        ctx.fillStyle = inCut && t0 >= trim.startMs && t0 < trim.endMs ? colors.danger : kept ? colors.fg : colors.dim;
        ctx.globalAlpha = kept ? 0.9 : 0.35;
        const bar = Math.max(1, level * (h - 16));
        ctx.fillRect(x, mid - bar / 2, Math.max(1, step * 0.7), bar);
    }
    ctx.globalAlpha = 1;
}
