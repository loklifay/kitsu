<script lang="ts">
    import { onMount } from "svelte";
    import {
        Play, Pause, LoaderCircle, ZoomIn, ZoomOut, Scissors, X, ArrowRightToLine, ArrowLeftToLine, Download,
        Replace, CopyPlus, Split, Rewind, FastForward, Ear, RulerDimensionLine, Undo2, Redo2,
    } from "@lucide/svelte";
    import { api, ApiError, getCsrf } from "../lib/api";
    import type { Track } from "../lib/types";
    import { toasts } from "../stores/toasts";
    import { player } from "../stores/player";
    import {
        type Handle, type TrimState, type Viewport, moved, positionOf, withCut, withoutCut, keptMs, quietNear,
        previewPosition, clampViewport, zoomed, formatMs, placed, edgeOf, followedEdges, joinWindows, positionAfterTrim, SEEK_STEP_MS,
    } from "../lib/trim";
    import { History } from "../lib/history";
    import Modal from "./Modal.svelte";
    import EdgeCard from "./trim/EdgeCard.svelte";
    import TrackMap from "./trim/TrackMap.svelte";
    import { drawLevels, prepare, waveColors } from "./trim/draw";
    import { tapOrHold } from "./trim/hold";

    type Mode = "REPLACE" | "COPY" | "SPLIT";

    let { track, onClose, onSaved }: { track: Track; onClose: () => void; onSaved: () => void } = $props();

    const HIT_PX = 12;
    const TOUCH_HIT_PX = 22;
    const NUDGE_MS = 10;
    const WAVEFORM_TIMEOUT_MS = 180_000;
    /** A run of steps or arrow presses this close together is one step back. */
    const SETTLE_MS = 600;

    let loading = $state(true);
    let busy = $state(false);
    let lossless = $state(false);
    let peaks = $state<number[] | null>(null);
    let trim = $state<TrimState>({ durationMs: 1, startMs: 0, endMs: 1, cuts: [] });
    let view = $state<Viewport>({ startMs: 0, spanMs: 1 });
    let selected = $state<Handle>({ kind: "start" });
    let mode = $state<Mode>("COPY");

    const sameTrim = (a: TrimState, b: TrimState): boolean =>
        a.startMs === b.startMs && a.endMs === b.endMs && JSON.stringify(a.cuts) === JSON.stringify(b.cuts);
    // Reset to the loaded track once its length is known.
    const history = new History<TrimState>({ durationMs: 1, startMs: 0, endMs: 1, cuts: [] }, sameTrim);
    let canUndo = $state(false);
    let canRedo = $state(false);
    let settleTimer: ReturnType<typeof setTimeout> | null = null;

    let canvas = $state<HTMLCanvasElement | null>(null);
    let width = $state(600);
    let audio = $state<HTMLAudioElement | null>(null);
    /** Where the preview plays or is paused; -1 while there is no such place. */
    let playhead = $state(-1);
    let playing = $state(false);
    let joins: [number, number][] = [];
    let joinIndex = 0;

    const modes = $derived<{ id: Mode; label: string; icon: typeof Replace }[]>([
        ...(lossless ? [{ id: "REPLACE" as Mode, label: "Заменить", icon: Replace }] : []),
        { id: "COPY", label: "Копия", icon: CopyPlus },
        ...(trim.cuts.length > 0 ? [{ id: "SPLIT" as Mode, label: "Разбить", icon: Split }] : []),
    ]);
    $effect(() => {
        if (!modes.some((m) => m.id === mode)) mode = modes[0].id;
    });
    const selectedCut = $derived("i" in selected ? selected.i : null);
    const hasPlayhead = $derived(playhead >= 0);

    onMount(() => {
        player.setPlaying(false);
        void (async () => {
            try {
                // The phone decodes the whole file for the waveform, which takes a while on a long mix.
                const src = await api.get<{ durationMs: number; lossless: boolean; peaks: number[] | null }>(
                    `/api/trim/${track.id}`,
                    AbortSignal.timeout(WAVEFORM_TIMEOUT_MS),
                );
                const durationMs = Math.max(src.durationMs, 1);
                lossless = src.lossless;
                mode = src.lossless ? "REPLACE" : "COPY";
                peaks = src.peaks?.map((p) => p / 1000) ?? null;
                trim = { durationMs, startMs: 0, endMs: durationMs, cuts: [] };
                history.reset($state.snapshot(trim));
                view = { startMs: 0, spanMs: durationMs };
            } catch (e) {
                toasts.error(e instanceof ApiError ? e.message : "Не удалось открыть трек");
                onClose();
            } finally {
                loading = false;
            }
        })();
        return () => cancelAnimationFrame(frame);
    });

    const xOf = (ms: number): number => ((ms - view.startMs) / view.spanMs) * width;
    const msOf = (x: number): number => view.startMs + (x / width) * view.spanMs;

    $effect(() => {
        if (!canvas) return;
        const drawn = prepare(canvas, width);
        if (!drawn) return;
        const { ctx, h } = drawn;
        const colors = waveColors(canvas);
        drawLevels(ctx, width, h, peaks, trim, view, colors);

        for (const [i, [a, b]] of trim.cuts.entries()) {
            ctx.fillStyle = colors.danger;
            ctx.globalAlpha = 0.12;
            ctx.fillRect(xOf(a), 0, xOf(b) - xOf(a), h);
            ctx.globalAlpha = 1;
            drawHandle(ctx, xOf(a), h, colors.danger, isSelected({ kind: "cutStart", i }));
            drawHandle(ctx, xOf(b), h, colors.danger, isSelected({ kind: "cutEnd", i }));
        }
        drawHandle(ctx, xOf(trim.startMs), h, colors.fg, isSelected({ kind: "start" }));
        drawHandle(ctx, xOf(trim.endMs), h, colors.fg, isSelected({ kind: "end" }));

        if (playhead >= 0) {
            const x = xOf(playhead);
            ctx.fillStyle = getComputedStyle(canvas).getPropertyValue("--info").trim();
            ctx.fillRect(x - 1, 0, 2, h);
            ctx.beginPath();
            ctx.moveTo(x - 7, 0);
            ctx.lineTo(x + 7, 0);
            ctx.lineTo(x, 9);
            ctx.fill();
        }
    });

    function drawHandle(ctx: CanvasRenderingContext2D, x: number, h: number, color: string, on: boolean): void {
        ctx.fillStyle = color;
        ctx.fillRect(x - 1, 0, 2, h);
        ctx.beginPath();
        ctx.roundRect(x - (on ? 6 : 4), h / 2 - 14, on ? 12 : 8, 28, 4);
        ctx.fill();
    }

    function isSelected(h: Handle): boolean {
        return h.kind === selected.kind && ("i" in h ? "i" in selected && selected.i === h.i : true);
    }

    type Drag =
        | { handle: Handle }
        | { playhead: true }
        | { panFrom: number; viewFrom: number; moved: boolean }
        | { pinch: { dist: number; midX: number; view: Viewport } };
    let drag: Drag | null = null;
    const pointers = new Map<number, number>();

    function handles(): Handle[] {
        const list: Handle[] = [{ kind: "start" }, { kind: "end" }];
        trim.cuts.forEach((_, i) => list.push({ kind: "cutStart", i }, { kind: "cutEnd", i }));
        return list;
    }

    function localX(e: PointerEvent): number {
        return e.clientX - (canvas?.getBoundingClientRect().left ?? 0);
    }

    function pinchOf(): { dist: number; midX: number } {
        const [a, b] = [...pointers.values()];
        return { dist: Math.max(1, Math.abs(a - b)), midX: (a + b) / 2 };
    }

    function down(e: PointerEvent): void {
        const x = localX(e);
        canvas?.setPointerCapture(e.pointerId);
        pointers.set(e.pointerId, x);
        if (pointers.size === 2) {
            drag = { pinch: { ...pinchOf(), view } };
            return;
        }
        if (pointers.size > 2) return;
        const reach = e.pointerType === "touch" ? TOUCH_HIT_PX : HIT_PX;
        const near = handles()
            .map((h) => ({ h, d: Math.abs(xOf(positionOf(trim, h)) - x) }))
            .filter((c) => c.d <= reach)
            .sort((a, b) => a.d - b.d)[0];
        const toPlayhead = playhead >= 0 ? Math.abs(xOf(playhead) - x) : Infinity;
        if (toPlayhead <= reach && (!near || toPlayhead < near.d)) {
            drag = { playhead: true };
        } else if (near) {
            selected = near.h;
            drag = { handle: near.h };
        } else {
            drag = { panFrom: x, viewFrom: view.startMs, moved: false };
        }
    }

    function move(e: PointerEvent): void {
        if (!pointers.has(e.pointerId)) return;
        const x = localX(e);
        pointers.set(e.pointerId, x);
        if (!drag) return;
        if ("pinch" in drag) {
            if (pointers.size < 2) return;
            const now = pinchOf();
            const from = drag.pinch;
            const spanMs = from.view.spanMs * (from.dist / now.dist);
            const anchor = from.view.startMs + (from.midX / width) * from.view.spanMs;
            view = clampViewport({ spanMs, startMs: anchor - (now.midX / width) * spanMs }, trim.durationMs);
        } else if ("playhead" in drag) {
            seekTo(msOf(x));
        } else if ("handle" in drag) {
            moveHandle(drag.handle, msOf(x));
        } else {
            if (Math.abs(x - drag.panFrom) > 4) drag.moved = true;
            if (drag.moved) {
                const delta = ((drag.panFrom - x) / width) * view.spanMs;
                view = clampViewport({ ...view, startMs: drag.viewFrom + delta }, trim.durationMs);
            }
        }
    }

    function up(e: PointerEvent): void {
        pointers.delete(e.pointerId);
        const current = drag;
        if (!current) return;
        if ("pinch" in current) {
            // The finger still down after a pinch must not suddenly grab an edge or seek.
            if (pointers.size === 0) drag = null;
            return;
        }
        if ("handle" in current) {
            const quiet = quietNear(peaks, trim.durationMs, positionOf(trim, current.handle));
            if (quiet !== null) moveHandle(current.handle, quiet);
            settle();
        } else if ("panFrom" in current && !current.moved) {
            seekTo(msOf(localX(e)));
        }
        drag = null;
    }

    function cancelPointer(e: PointerEvent): void {
        pointers.delete(e.pointerId);
        if (pointers.size === 0) drag = null;
    }

    function wheel(e: WheelEvent): void {
        e.preventDefault();
        const focus = msOf(e.clientX - (canvas?.getBoundingClientRect().left ?? 0));
        if (e.ctrlKey || Math.abs(e.deltaY) > Math.abs(e.deltaX)) {
            view = zoomed(view, e.deltaY < 0 ? 1.25 : 0.8, focus, trim.durationMs);
        } else {
            view = clampViewport({ ...view, startMs: view.startMs + (e.deltaX / width) * view.spanMs }, trim.durationMs);
        }
    }

    function zoom(factor: number): void {
        const visible = playhead >= view.startMs && playhead <= view.startMs + view.spanMs;
        view = zoomed(view, factor, visible ? playhead : view.startMs + view.spanMs / 2, trim.durationMs);
    }

    function centreOn(ms: number): void {
        view = clampViewport({ ...view, startMs: ms - view.spanMs / 2 }, trim.durationMs);
    }

    let frame = 0;

    /** The playhead dragged, tapped or stepped: it always lands inside what is kept. */
    function seekTo(ms: number): void {
        playhead = placed(trim, ms);
        if (audio && !audio.paused) audio.currentTime = playhead / 1000;
    }

    function seekBy(deltaMs: number): void {
        seekTo((playhead >= 0 ? playhead : trim.startMs) + deltaMs);
    }

    function start(): void {
        if (!audio) return;
        const from = playhead >= trim.startMs && playhead < trim.endMs ? playhead : trim.startMs;
        playhead = previewPosition(trim, from) ?? trim.startMs;
        audio.currentTime = playhead / 1000;
        void audio.play().catch(() => (playing = false));
    }

    function pause(): void {
        joins = [];
        audio?.pause();
    }

    function togglePlay(): void {
        if (playing) {
            pause();
        } else {
            joins = [];
            start();
        }
    }

    function playJoins(): void {
        const windows = joinWindows(trim);
        if (windows.length === 0) return;
        pause();
        joins = windows;
        joinIndex = 0;
        playhead = windows[0][0];
        start();
    }

    // `timeupdate` comes four times a second at best, too coarse to jump a cut cleanly.
    function follow(): void {
        if (!audio || audio.paused) return;
        advance(audio);
        frame = requestAnimationFrame(follow);
    }

    function advance(active: HTMLAudioElement): void {
        const ms = active.currentTime * 1000;
        const window = joins[joinIndex];
        if (window && ms >= window[1]) {
            joinIndex++;
            const next = joins[joinIndex];
            if (!next) {
                pause();
                return;
            }
            active.currentTime = next[0] / 1000;
            playhead = next[0];
            return;
        }
        const next = previewPosition(trim, ms);
        if (next === null) {
            pause();
            playhead = -1;
            return;
        }
        if (next - ms > 30) active.currentTime = next / 1000;
        playhead = next;
        if (next < view.startMs || next > view.startMs + view.spanMs) {
            view = clampViewport({ ...view, startMs: next - view.spanMs / 4 }, trim.durationMs);
        }
    }

    /** Moves an edge and keeps the preview's place inside what is kept, as the app does. */
    function moveHandle(h: Handle, ms: number): void {
        selected = h;
        trim = moved(trim, h, ms);
        const followed = followedEdges(trim, playhead);
        if (followed !== null) seekTo(followed);
    }

    function nudge(h: Handle, deltaMs: number): void {
        moveHandle(h, positionOf(trim, h) + deltaMs);
        settleSoon();
    }

    function commitEdge(h: Handle, ms: number): void {
        moveHandle(h, ms);
        settle();
    }

    function toPlayhead(h: Handle): void {
        if (playhead >= 0) commitEdge(h, playhead);
    }

    function addCut(): void {
        const centre = playhead >= 0 ? playhead : (trim.startMs + trim.endMs) / 2;
        const next = withCut(trim, centre);
        if (!next) return;
        trim = next;
        selected = { kind: "cutStart", i: next.cuts.length - 1 };
        settle();
    }

    function removeCut(i: number): void {
        trim = withoutCut(trim, i);
        selected = { kind: "start" };
        // A split with nothing left to split at is just a copy.
        if (trim.cuts.length === 0 && mode === "SPLIT") mode = "COPY";
        settle();
    }

    function settle(): void {
        if (settleTimer) clearTimeout(settleTimer);
        settleTimer = null;
        history.record($state.snapshot(trim));
        canUndo = history.canUndo;
        canRedo = history.canRedo;
    }

    function settleSoon(): void {
        if (settleTimer) clearTimeout(settleTimer);
        settleTimer = setTimeout(settle, SETTLE_MS);
    }

    $effect(() => () => {
        if (settleTimer) clearTimeout(settleTimer);
    });

    function restore(state: TrimState | null): void {
        if (!state) return;
        trim = { ...state, cuts: state.cuts.map(([a, b]) => [a, b] as [number, number]) };
        if ("i" in selected && !trim.cuts[selected.i]) selected = { kind: "start" };
        if (trim.cuts.length === 0 && mode === "SPLIT") mode = "COPY";
        const followed = followedEdges(trim, playhead);
        if (followed !== null) seekTo(followed);
        canUndo = history.canUndo;
        canRedo = history.canRedo;
    }

    function undo(): void {
        settle();
        restore(history.undo());
    }

    function redo(): void {
        settle();
        restore(history.redo());
    }

    function onKey(e: KeyboardEvent): void {
        const target = e.target as HTMLElement;
        if (target.tagName === "INPUT") return;
        const mod = e.ctrlKey || e.metaKey;
        if (mod && (e.code === "KeyZ" || e.code === "KeyY")) {
            e.preventDefault();
            e.stopPropagation();
            if (e.code === "KeyY" || e.shiftKey) redo();
            else undo();
        } else if (e.code === "Space") {
            e.preventDefault();
            e.stopPropagation();
            togglePlay();
        } else if (e.key === "ArrowLeft" || e.key === "ArrowRight") {
            e.preventDefault();
            e.stopPropagation();
            nudge(selected, (e.shiftKey ? 10 : 1) * NUDGE_MS * (e.key === "ArrowLeft" ? -1 : 1));
        }
    }

    function spec() {
        return { startMs: trim.startMs, endMs: trim.endMs, cuts: trim.cuts, mode };
    }

    async function save(): Promise<void> {
        busy = true;
        pause();
        try {
            const res = await api.post<{ succeeded: number; output?: string; tagsLost?: boolean }>(
                `/api/trim/${track.id}`,
                spec(),
                AbortSignal.timeout(WAVEFORM_TIMEOUT_MS),
            );
            if (mode === "REPLACE") {
                const kept = $state.snapshot(trim);
                player.remapAfterRewrite(track.id, (ms) => positionAfterTrim(kept, ms));
                toasts.success("Трек обрезан");
            }
            else if (mode === "SPLIT") toasts.success(`Сохранено частей: ${res.succeeded}`);
            else toasts.success(`Сохранена копия${res.output ? `: ${res.output}` : ""}`);
            if (res.tagsLost) toasts.info("Копия сохранена без тегов: перенести их не удалось");
            onSaved();
            onClose();
        } catch (e) {
            toasts.error(e instanceof ApiError ? e.message : "Не удалось обрезать");
        } finally {
            busy = false;
        }
    }

    async function download(): Promise<void> {
        busy = true;
        pause();
        try {
            const res = await fetch(`/api/trim/${track.id}/render`, {
                method: "POST",
                headers: { "content-type": "application/json", "X-Kitsu-CSRF": getCsrf() },
                body: JSON.stringify(spec()),
            });
            if (!res.ok) throw new Error(String(res.status));
            const name = /filename="?([^";]+)"?/.exec(res.headers.get("content-disposition") ?? "")?.[1] ?? "trim";
            const url = URL.createObjectURL(await res.blob());
            const link = document.createElement("a");
            link.href = url;
            link.download = decodeURIComponent(name);
            link.click();
            setTimeout(() => URL.revokeObjectURL(url), 10_000);
        } catch {
            toasts.error("Не удалось подготовить файл");
        } finally {
            busy = false;
        }
    }
</script>

<Modal title="Обрезка: {track.title}" {onClose} width={860}>
    {#if loading}
        <div class="loading"><LoaderCircle size={20} class="spin" /> Строю волну…</div>
    {:else}
        <!-- svelte-ignore a11y_no_static_element_interactions -->
        <div class="editor" onkeydown={onKey} tabindex="-1" data-autofocus>
            <div class="wave" bind:clientWidth={width}>
                <canvas
                    bind:this={canvas}
                    onpointerdown={down}
                    onpointermove={move}
                    onpointerup={up}
                    onpointercancel={cancelPointer}
                    onwheel={wheel}
                ></canvas>
                <div class="axis">
                    <span>{formatMs(view.startMs)}</span>
                    <span class="now">{hasPlayhead ? formatMs(playhead) : ""}</span>
                    <span>{formatMs(view.startMs + view.spanMs)}</span>
                </div>
            </div>
            <TrackMap {peaks} {trim} {view} onCentre={centreOn} />

            <div class="transport">
                <button class="round" onclick={togglePlay} aria-label={playing ? "Пауза" : "Прослушать"}>
                    {#if playing}<Pause size={18} fill="currentColor" />{:else}<Play size={18} fill="currentColor" />{/if}
                </button>
                <button
                    class="icon-btn"
                    use:tapOrHold={{ tap: () => seekBy(-SEEK_STEP_MS), hold: () => seekTo(edgeOf(trim, false)) }}
                    aria-label="Назад на 5 с"
                    title="Назад на 5 с · удерживать — к началу"><Rewind size={18} /></button
                >
                <button
                    class="icon-btn"
                    use:tapOrHold={{ tap: () => seekBy(SEEK_STEP_MS), hold: () => seekTo(edgeOf(trim, true)) }}
                    aria-label="Вперёд на 5 с"
                    title="Вперёд на 5 с · удерживать — к концу"><FastForward size={18} /></button
                >
                <span class="grow"></span>
                <button class="icon-btn" onclick={undo} disabled={!canUndo} aria-label="Отменить" title="Отменить · Ctrl+Z"
                    ><Undo2 size={18} /></button
                >
                <button class="icon-btn" onclick={redo} disabled={!canRedo} aria-label="Повторить" title="Повторить · Ctrl+Shift+Z"
                    ><Redo2 size={18} /></button
                >
                <button class="icon-btn" onclick={() => zoom(0.5)} aria-label="Отдалить"><ZoomOut size={18} /></button>
                <button class="icon-btn" onclick={() => zoom(2)} aria-label="Приблизить"><ZoomIn size={18} /></button>
                <button class="pill" onclick={addCut} title="Вырезать кусок из середины"><Scissors size={15} /> Вырез</button>
            </div>

            {#if trim.cuts.length > 0}
                <div class="cuts">
                    <button class="pill" onclick={playJoins}><Ear size={15} /> Слушать стыки</button>
                    {#each trim.cuts as [a, b], i (i)}
                        <span class="chip" class:on={selectedCut === i}>
                            <button class="chip-main" onclick={() => (selected = { kind: "cutStart", i })}>
                                <Scissors size={14} />
                                {formatMs(a)} – {formatMs(b)}
                            </button>
                            <button class="chip-x" onclick={() => removeCut(i)} aria-label="Убрать вырез"><X size={14} /></button>
                        </span>
                    {/each}
                </div>
            {/if}

            <div class="edges">
                <EdgeCard
                    icon={ArrowRightToLine}
                    label="Начало"
                    valueMs={trim.startMs}
                    selected={isSelected({ kind: "start" })}
                    onSelect={() => (selected = { kind: "start" })}
                    onCommit={(ms) => commitEdge({ kind: "start" }, ms)}
                    onNudge={(d) => nudge({ kind: "start" }, d)}
                    onToPlayhead={hasPlayhead ? () => toPlayhead({ kind: "start" }) : null}
                />
                <EdgeCard
                    icon={ArrowLeftToLine}
                    label="Конец"
                    valueMs={trim.endMs}
                    selected={isSelected({ kind: "end" })}
                    onSelect={() => (selected = { kind: "end" })}
                    onCommit={(ms) => commitEdge({ kind: "end" }, ms)}
                    onNudge={(d) => nudge({ kind: "end" }, d)}
                    onToPlayhead={hasPlayhead ? () => toPlayhead({ kind: "end" }) : null}
                />
                {#if selectedCut !== null && trim.cuts[selectedCut]}
                    {@const i = selectedCut}
                    {#key i}
                        <EdgeCard
                            icon={Scissors}
                            label="Вырез: начало"
                            danger
                            valueMs={trim.cuts[i][0]}
                            selected={isSelected({ kind: "cutStart", i })}
                            onSelect={() => (selected = { kind: "cutStart", i })}
                            onCommit={(ms) => commitEdge({ kind: "cutStart", i }, ms)}
                            onNudge={(d) => nudge({ kind: "cutStart", i }, d)}
                            onToPlayhead={hasPlayhead ? () => toPlayhead({ kind: "cutStart", i }) : null}
                        />
                        <EdgeCard
                            icon={Scissors}
                            label="Вырез: конец"
                            danger
                            valueMs={trim.cuts[i][1]}
                            selected={isSelected({ kind: "cutEnd", i })}
                            onSelect={() => (selected = { kind: "cutEnd", i })}
                            onCommit={(ms) => commitEdge({ kind: "cutEnd", i }, ms)}
                            onNudge={(d) => nudge({ kind: "cutEnd", i }, d)}
                            onToPlayhead={hasPlayhead ? () => toPlayhead({ kind: "cutEnd", i }) : null}
                        />
                    {/key}
                {/if}
                <EdgeCard icon={RulerDimensionLine} label="Длина · из {formatMs(trim.durationMs)}" valueMs={keptMs(trim)} />
            </div>

            <p class="hint">
                Тяните ручки и курсор; отпущенная ручка прилипает к ближайшей тишине. Клик по волне — курсор, колесо или
                щипок — масштаб, ←/→ двигают выбранную ручку (с Shift — крупнее), пробел — прослушать, Ctrl+Z — отменить.
                Время можно ввести.
            </p>
            <div class="modes" role="radiogroup" aria-label="Как сохранить">
                {#each modes as m (m.id)}
                    <button class:on={mode === m.id} role="radio" aria-checked={mode === m.id} onclick={() => (mode = m.id)}>
                        <m.icon size={15} />
                        {m.label}
                    </button>
                {/each}
                {#if !lossless}<span class="note">Этот формат перекодируется в M4A, замена оригинала недоступна.</span>{/if}
            </div>
        </div>
        <audio
            bind:this={audio}
            src={`/api/stream/${track.id}?preview=1`}
            preload="auto"
            onplay={() => {
                playing = true;
                cancelAnimationFrame(frame);
                frame = requestAnimationFrame(follow);
            }}
            onpause={() => {
                playing = false;
                cancelAnimationFrame(frame);
            }}
        ></audio>
    {/if}
    {#snippet footer()}
        <button class="plain" onclick={onClose}>Отмена</button>
        <button class="plain" disabled={busy || loading} onclick={download}><Download size={15} /> Скачать результат</button>
        <button class="primary" disabled={busy || loading || keptMs(trim) <= 0} onclick={save}>
            {#if busy}<LoaderCircle size={15} class="spin" />{/if}
            {mode === "SPLIT" ? `Сохранить части: ${trim.cuts.length + 1}` : "Сохранить"}
        </button>
    {/snippet}
</Modal>

<style>
    .loading {
        display: flex;
        gap: 10px;
        align-items: center;
        justify-content: center;
        padding: 50px;
        color: var(--fg-muted);
    }
    .editor {
        display: flex;
        flex-direction: column;
        gap: 12px;
        outline: none;
        min-width: 0;
    }
    .wave {
        position: relative;
        height: 168px;
        border-radius: var(--radius-md);
        background: var(--bg-elev-1);
        overflow: hidden;
    }
    canvas {
        width: 100%;
        height: 100%;
        display: block;
        touch-action: none;
        cursor: col-resize;
    }
    .axis {
        position: absolute;
        left: 8px;
        right: 8px;
        bottom: 4px;
        display: flex;
        justify-content: space-between;
        font-size: 0.68rem;
        color: var(--fg-dim);
        font-variant-numeric: tabular-nums;
        pointer-events: none;
    }
    .axis .now {
        color: var(--info);
    }
    .transport {
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        gap: 4px;
    }
    .round {
        width: 44px;
        height: 44px;
        padding: 0;
        border: none;
        border-radius: 50%;
        background: var(--fg);
        color: var(--bg);
        margin-right: 4px;
    }
    .round:hover {
        background: color-mix(in srgb, var(--fg) 86%, var(--bg));
    }
    .icon-btn {
        width: 38px;
        height: 38px;
        padding: 0;
        border: none;
        background: none;
        color: var(--fg-muted);
        touch-action: manipulation;
        -webkit-user-select: none;
        user-select: none;
    }
    .icon-btn:hover {
        background: none;
        color: var(--fg);
    }
    .icon-btn:disabled {
        color: var(--fg-dim);
        opacity: 0.5;
    }
    .pill {
        border: none;
        background: var(--bg-elev-1);
        color: var(--fg-muted);
        border-radius: 999px;
        padding: 8px 14px;
        font-size: 0.8rem;
    }
    .pill:hover {
        background: var(--bg-elev-1);
        color: var(--fg);
    }
    .grow {
        flex: 1;
    }
    .cuts {
        display: flex;
        align-items: center;
        gap: 6px;
        overflow-x: auto;
        scrollbar-width: none;
        padding-bottom: 2px;
    }
    .cuts::-webkit-scrollbar {
        display: none;
    }
    .cuts > * {
        flex: 0 0 auto;
    }
    .chip {
        display: inline-flex;
        align-items: center;
        border-radius: 999px;
        background: var(--bg-elev-1);
        font-variant-numeric: tabular-nums;
    }
    .chip.on {
        background: color-mix(in srgb, var(--danger) 16%, transparent);
    }
    .chip-main {
        border: none;
        background: none;
        gap: 6px;
        padding: 7px 4px 7px 12px;
        font-size: 0.8rem;
        color: var(--fg-soft);
    }
    .chip-main :global(svg) {
        color: var(--danger);
    }
    .chip-main:hover {
        background: none;
        color: var(--fg);
    }
    .chip-x {
        border: none;
        background: none;
        width: 30px;
        height: 30px;
        padding: 0;
        color: var(--fg-muted);
    }
    .chip-x:hover {
        background: none;
        color: var(--fg);
    }
    .edges {
        display: grid;
        grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
        gap: 8px;
    }
    .hint {
        margin: 0;
        font-size: 0.74rem;
        color: var(--fg-dim);
    }
    @media (hover: none) {
        .hint {
            display: none;
        }
    }
    .modes {
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        gap: 6px;
    }
    .modes button {
        border: none;
        background: var(--bg-elev-1);
        color: var(--fg-muted);
        border-radius: 999px;
        padding: 7px 14px;
        font-size: 0.82rem;
    }
    .modes button:hover {
        background: var(--bg-elev-1);
        color: var(--fg);
    }
    .modes button.on {
        background: var(--fg);
        color: var(--bg);
    }
    .note {
        font-size: 0.74rem;
        color: var(--fg-dim);
    }
</style>
