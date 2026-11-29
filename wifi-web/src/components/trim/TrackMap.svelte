<script lang="ts">
    import type { TrimState, Viewport } from "../../lib/trim";
    import { drawLevels, prepare, waveColors } from "./draw";

    let {
        peaks,
        trim,
        view,
        onCentre,
    }: { peaks: number[] | null; trim: TrimState; view: Viewport; onCentre: (ms: number) => void } = $props();

    let canvas = $state<HTMLCanvasElement | null>(null);
    let width = $state(600);
    let dragging = false;

    $effect(() => {
        if (!canvas) return;
        const drawn = prepare(canvas, width);
        if (!drawn) return;
        const { ctx, h } = drawn;
        const colors = waveColors(canvas);
        drawLevels(ctx, width, h, peaks, trim, { startMs: 0, spanMs: trim.durationMs }, colors, 2);
        const left = (view.startMs / trim.durationMs) * width;
        const right = ((view.startMs + view.spanMs) / trim.durationMs) * width;
        ctx.strokeStyle = colors.fg;
        ctx.lineWidth = 1.5;
        ctx.beginPath();
        ctx.roundRect(Math.max(0.75, left), 0.75, Math.max(3, Math.min(width - 0.75, right) - Math.max(0.75, left)), h - 1.5, 5);
        ctx.stroke();
    });

    function at(e: PointerEvent): void {
        const box = canvas?.getBoundingClientRect();
        if (!box) return;
        onCentre(((e.clientX - box.left) / box.width) * trim.durationMs);
    }
</script>

<div class="map" bind:clientWidth={width}>
    <canvas
        bind:this={canvas}
        aria-label="Весь трек"
        onpointerdown={(e) => {
            dragging = true;
            canvas?.setPointerCapture(e.pointerId);
            at(e);
        }}
        onpointermove={(e) => dragging && at(e)}
        onpointerup={() => (dragging = false)}
        onpointercancel={() => (dragging = false)}
    ></canvas>
</div>

<style>
    .map {
        height: 34px;
        border-radius: var(--radius-sm);
        background: var(--bg-elev-1);
        overflow: hidden;
    }
    canvas {
        width: 100%;
        height: 100%;
        display: block;
        touch-action: none;
        cursor: pointer;
    }
</style>
