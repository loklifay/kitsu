<script lang="ts">
    import { untrack } from "svelte";
    import { fade, scale } from "svelte/transition";
    import {
        Play, Pause, X, EllipsisVertical, GripVertical, GripHorizontal, SkipBack, SkipForward, Volume2, Volume1,
        VolumeX,
    } from "@lucide/svelte";
    import { player } from "../stores/player";
    import { formatDuration } from "../lib/format";
    import { readPref, writePref } from "../lib/prefs";
    import Artwork from "./Artwork.svelte";
    import CoverLightbox from "./CoverLightbox.svelte";
    import type { Track } from "../lib/types";

    let {
        onReveal,
        onMenu,
    }: {
        onReveal: (track: Track) => void;
        onMenu: (track: Track, e: MouseEvent, from?: Element) => void;
    } = $props();

    const LONG_PRESS_MS = 480;
    const PRESS_SLOP_PX = 8;
    const VOLUME_KEY = "kitsu-wifi-volume";
    const SIZE_KEY = "kitsu-wifi-player-size";
    /** The narrowest a bar gets; below [ROW_MIN_W] it stands upright, cover on top. */
    const MIN_W = 220;
    const ROW_MIN_W = 420;
    const MIN_H = 62;
    const VERTICAL_CHROME_H = 196;
    const MIN_COVER_PX = 96;
    /** From this height the bar lays itself out around a large cover. */
    const TALL_H = 132;
    const MAX_H = 760;
    const EDGE_PX = 6;

    let pressTimer: ReturnType<typeof setTimeout> | null = null;
    let pressAt = { x: 0, y: 0 };
    let longFired = false;

    // Controls keep their own clicks; a press anywhere else on the bar finds the track in the list.
    function barDown(e: PointerEvent, track: Track): void {
        if ((e.target as Element).closest("button, a, input, .handle, .grip") || e.button !== 0) return;
        longFired = false;
        pressAt = { x: e.clientX, y: e.clientY };
        pressTimer = setTimeout(() => {
            longFired = true;
            navigator.vibrate?.(12);
            onReveal(track);
        }, LONG_PRESS_MS);
    }
    function barMove(e: PointerEvent): void {
        if (pressTimer && Math.hypot(e.clientX - pressAt.x, e.clientY - pressAt.y) > PRESS_SLOP_PX) barUp();
    }
    function barUp(): void {
        if (pressTimer) clearTimeout(pressTimer);
        pressTimer = null;
    }

    let audio = $state<HTMLAudioElement | null>(null);
    let bar = $state<HTMLElement | null>(null);
    let position = $state(0);
    let duration = $state(0);
    let paused = $state(true);
    let lightbox = $state(false);

    let volume = $state(readPref(VOLUME_KEY, 1));
    let muted = $state(false);
    $effect(() => {
        if (!audio) return;
        audio.volume = volume;
        audio.muted = muted;
    });
    function setVolume(value: number): void {
        volume = value;
        if (value > 0) muted = false;
        writePref(VOLUME_KEY, value);
    }

    // Free-drag position; null = docked bottom-centre.
    let pos = $state<{ x: number; y: number } | null>(null);
    let size = $state(readPref<{ w: number; h: number } | null>(SIZE_KEY, null));
    // A phone keeps the one-line bar across the bottom whatever size was set on a desktop.
    let wide = $state(window.matchMedia("(min-width: 621px)").matches);
    $effect(() => {
        const query = window.matchMedia("(min-width: 621px)");
        const onChange = () => (wide = query.matches);
        query.addEventListener("change", onChange);
        return () => query.removeEventListener("change", onChange);
    });
    type Layout = "row" | "tall" | "vertical";
    const layout = $derived.by<Layout>(() => {
        if (!wide || !size) return "row";
        if (size.w < ROW_MIN_W) return "vertical";
        return size.h >= TALL_H ? "tall" : "row";
    });
    const tall = $derived(layout === "tall");
    let dragging = false;
    let offset = { x: 0, y: 0 };

    /**
     * A cue track plays its stretch of the image: [position] and [duration] are the track's, the element's
     * time is the image's, offset by [startS]; reaching [endS] counts as the track's end.
     */
    const startS = $derived(($player.track?.cue?.startMs ?? 0) / 1000);
    const endS = $derived.by(() => {
        const endMs = $player.track?.cue?.endMs;
        return endMs != null ? endMs / 1000 : null;
    });
    let endedAt: string | null = null;
    function timeUpdate(): void {
        if (!audio) return;
        position = Math.max(0, audio.currentTime - startS);
        if (endS !== null && audio.currentTime >= endS && endedAt !== loadedKey) {
            endedAt = loadedKey;
            player.endedNext();
        }
    }

    /** What the playing element holds: a rewritten file keeps its id and gets a new modification time. */
    let loadedKey: string | null = null;
    let pendingSeekMs = 0;
    $effect(() => {
        const track = $player.track;
        if (!track) {
            loadedKey = null;
            return;
        }
        const key = `${track.id}:${track.modifiedMs}`;
        if (key === loadedKey) return;
        const sameTrack = loadedKey?.startsWith(`${track.id}:`) ?? false;
        loadedKey = key;
        const heardMs = untrack(() => position) * 1000;
        if (sameTrack) {
            const map = player.takeRemap(track.id);
            pendingSeekMs = map ? map(heardMs) : heardMs;
        } else {
            pendingSeekMs = 0;
            position = 0;
        }
        duration = track.durationMs / 1000;
    });

    $effect(() => {
        const want = $player.playing;
        if (!audio) return;
        if (want && audio.paused) void audio.play().catch(() => player.setPlaying(false));
        else if (!want && !audio.paused) audio.pause();
    });

    function loaded(): void {
        if (!audio) return;
        if (!$player.track?.cue) duration = audio.duration || duration;
        if (pendingSeekMs > 0 || startS > 0) audio.currentTime = startS + pendingSeekMs / 1000;
        pendingSeekMs = 0;
        if ($player.playing) void audio.play().catch(() => player.setPlaying(false));
    }

    function toggle(): void {
        if (!audio) return;
        if (audio.paused) void audio.play();
        else audio.pause();
    }
    function onScrub(e: Event): void {
        const t = Number((e.currentTarget as HTMLInputElement).value);
        position = t;
        if (audio) audio.currentTime = startS + t;
    }
    const progress = $derived(duration > 0 ? position / duration : 0);

    // OS media controls (lock screen / keyboard media keys) via the Media Session API.
    $effect(() => {
        const track = $player.track;
        if (!("mediaSession" in navigator)) return;
        navigator.mediaSession.metadata = track
            ? new MediaMetadata({
                  title: track.title,
                  artist: track.artist,
                  album: track.album ?? "",
                  artwork: track.hasArt
                      ? [{ src: `/api/artwork/${track.id}?s=256`, sizes: "256x256", type: "image/jpeg" }]
                      : [],
              })
            : null;
    });
    $effect(() => {
        if (!("mediaSession" in navigator)) return;
        const ms = navigator.mediaSession;
        ms.setActionHandler("play", () => void audio?.play());
        ms.setActionHandler("pause", () => audio?.pause());
        ms.setActionHandler("previoustrack", () => player.prev());
        ms.setActionHandler("nexttrack", () => player.next());
        try {
            ms.setActionHandler("seekto", (d) => {
                if (audio && d.seekTime != null) audio.currentTime = startS + d.seekTime;
            });
        } catch {
            /* seekto unsupported on this browser */
        }
    });

    $effect(() => {
        function onKey(e: KeyboardEvent): void {
            const el = e.target as HTMLElement | null;
            if (el && (el.tagName === "INPUT" || el.tagName === "TEXTAREA" || el.isContentEditable)) return;
            if (e.code === "Space") {
                e.preventDefault();
                toggle();
            } else if (e.shiftKey && e.code === "ArrowRight") {
                player.next();
            } else if (e.shiftKey && e.code === "ArrowLeft") {
                player.prev();
            }
        }
        window.addEventListener("keydown", onKey);
        return () => window.removeEventListener("keydown", onKey);
    });

    /** Leaves the dock where the bar stands, so a drag or a resize starts from what is on screen. */
    function float(): DOMRect | null {
        const r = bar?.getBoundingClientRect();
        if (!r) return null;
        pos = { x: r.left, y: r.top };
        return r;
    }

    function clampPos(x: number, y: number, r: DOMRect): { x: number; y: number } {
        return {
            x: Math.max(EDGE_PX, Math.min(window.innerWidth - r.width - EDGE_PX, x)),
            y: Math.max(EDGE_PX, Math.min(window.innerHeight - r.height - EDGE_PX, y)),
        };
    }

    function down(e: PointerEvent): void {
        const r = float();
        if (!r) return;
        dragging = true;
        offset = { x: e.clientX - r.left, y: e.clientY - r.top };
        (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
    }
    function move(e: PointerEvent): void {
        const r = bar?.getBoundingClientRect();
        if (!dragging || !r) return;
        pos = clampPos(e.clientX - offset.x, e.clientY - offset.y, r);
    }
    function up(e: PointerEvent): void {
        dragging = false;
        (e.currentTarget as HTMLElement).releasePointerCapture(e.pointerId);
    }

    let resizing: { x: number; y: number; w: number; h: number } | null = null;
    function resizeDown(e: PointerEvent): void {
        const r = float();
        if (!r) return;
        resizing = { x: e.clientX, y: e.clientY, w: r.width, h: r.height };
        (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
    }
    function resizeMove(e: PointerEvent): void {
        if (!resizing || !pos) return;
        const maxW = window.innerWidth - pos.x - EDGE_PX;
        const maxH = Math.min(MAX_H, window.innerHeight - pos.y - EDGE_PX);
        const w = Math.round(Math.max(MIN_W, Math.min(maxW, resizing.w + e.clientX - resizing.x)));
        // An upright bar is never shorter than a small cover and what stands under it.
        const minH = w < ROW_MIN_W ? MIN_COVER_PX + VERTICAL_CHROME_H : MIN_H;
        size = { w, h: Math.round(Math.max(minH, Math.min(Math.max(maxH, minH), resizing.h + e.clientY - resizing.y))) };
    }
    function resizeUp(e: PointerEvent): void {
        if (!resizing) return;
        resizing = null;
        (e.currentTarget as HTMLElement).releasePointerCapture(e.pointerId);
        writePref(SIZE_KEY, size);
    }
    function resetSize(): void {
        size = null;
        writePref(SIZE_KEY, null);
    }

    const coverPx = $derived.by(() => {
        if (!size || layout === "row") return 38;
        if (layout === "tall") return Math.max(MIN_COVER_PX, size.h - 28);
        return Math.max(MIN_COVER_PX, Math.min(size.w - 32, size.h - VERTICAL_CHROME_H));
    });
    const barStyle = $derived(
        [pos ? `left:${pos.x}px; top:${pos.y}px` : "", size ? `width:${size.w}px; height:${size.h}px` : ""]
            .filter(Boolean)
            .join("; "),
    );
</script>

{#snippet transport()}
    <div class="transport">
        <button class="ctl" onclick={() => player.prev()} aria-label="Предыдущий"><SkipBack size={19} fill="currentColor" /></button>
        <button class="play" onclick={toggle} aria-label={paused ? "Играть" : "Пауза"}>
            {#if paused}<Play size={22} fill="currentColor" />{:else}<Pause size={22} fill="currentColor" />{/if}
        </button>
        <button class="ctl" onclick={() => player.next()} aria-label="Следующий"><SkipForward size={19} fill="currentColor" /></button>
    </div>
{/snippet}

{#snippet cover(track: Track)}
    <button
        class="cover"
        onclick={() => track.hasArt && (lightbox = true)}
        disabled={!track.hasArt}
        aria-label="Обложка во весь размер"
    >
        <Artwork id={track.id} hasArt={track.hasArt} size={coverPx} radius={layout === "row" ? 9 : 14} />
    </button>
{/snippet}

{#snippet scrubber()}
    <div class="scrub">
        <span class="t mono">{formatDuration(position * 1000)}</span>
        <input
            class="range"
            type="range"
            min="0"
            max={duration || 1}
            step="0.1"
            value={position}
            oninput={onScrub}
            style="--p:{progress * 100}%"
            aria-label="Позиция"
        />
        <span class="t mono">{formatDuration(duration * 1000)}</span>
    </div>
{/snippet}

{#snippet volumeControl()}
    <div class="volume">
        <button class="ctl" onclick={() => (muted = !muted)} aria-label={muted ? "Включить звук" : "Выключить звук"}>
            {#if muted || volume === 0}<VolumeX size={17} />{:else if volume < 0.5}<Volume1 size={17} />{:else}<Volume2 size={17} />{/if}
        </button>
        <input
            class="range"
            type="range"
            min="0"
            max="1"
            step="0.01"
            value={muted ? 0 : volume}
            oninput={(e) => setVolume(Number((e.currentTarget as HTMLInputElement).value))}
            style="--p:{(muted ? 0 : volume) * 100}%"
            aria-label="Громкость"
        />
    </div>
{/snippet}

{#snippet actions(track: Track)}
    <button class="ctl" onclick={(e) => onMenu(track, e, e.currentTarget)} aria-label="Действия" aria-haspopup="menu"
        ><EllipsisVertical size={17} /></button
    >
    <button class="ctl" onclick={() => player.stop()} aria-label="Закрыть"><X size={17} /></button>
{/snippet}

{#if $player.track}
    {@const track = $player.track}
    <audio
        bind:this={audio}
        src={`/api/stream/${track.id}?v=${track.modifiedMs}`}
        preload="metadata"
        onplay={() => {
            paused = false;
            player.setPlaying(true);
        }}
        onpause={() => {
            paused = true;
            player.setPlaying(false);
        }}
        ontimeupdate={timeUpdate}
        onloadedmetadata={loaded}
        onended={() => player.endedNext()}
    ></audio>

    {#if $player.collapsed}
        <button
            class="pill"
            style="--p:{progress * 100}%"
            transition:scale={{ start: 0.6, duration: 180 }}
            onclick={() => player.setCollapsed(false)}
            oncontextmenu={(e) => onMenu(track, e)}
            aria-label="Развернуть плеер"
            title={`${track.title} — ${track.artist}`}
        >
            <Artwork id={track.id} hasArt={track.hasArt} size={48} radius={24} />
            {#if !paused}<span class="eq" aria-hidden="true"></span>{/if}
        </button>
    {:else}
        <div
            bind:this={bar}
            class="bar"
            class:floating={pos !== null}
            class:sized={size !== null}
            class:tall
            class:vertical={layout === "vertical"}
            style={barStyle}
            transition:fade={{ duration: 160 }}
            role="toolbar"
            tabindex="-1"
            aria-label="Плеер"
            onpointerdown={(e) => barDown(e, track)}
            onpointermove={barMove}
            onpointerup={barUp}
            onpointerleave={barUp}
            onpointercancel={barUp}
            oncontextmenu={(e) => {
                barUp();
                if (longFired) e.preventDefault();
                else onMenu(track, e);
            }}
        >
            <div
                class="handle"
                role="button"
                tabindex="-1"
                aria-label="Перетащить плеер"
                onpointerdown={down}
                onpointermove={move}
                onpointerup={up}
            >
                {#if layout === "vertical"}<GripHorizontal size={16} />{:else}<GripVertical size={16} />{/if}
            </div>

            {#if layout === "vertical"}
                {@render cover(track)}
                <div class="meta big centred">
                    <div class="title">{track.title}</div>
                    <div class="artist">{track.artist}</div>
                </div>
                {@render scrubber()}
                <div class="row centred">{@render transport()}</div>
                <div class="row">
                    {@render volumeControl()}
                    <span class="fill"></span>
                    {@render actions(track)}
                </div>
            {:else if tall}
                {@render cover(track)}
                <div class="column">
                    <div class="meta big">
                        <div class="title">{track.title}</div>
                        <div class="artist">{track.artist}{track.album ? ` · ${track.album}` : ""}</div>
                    </div>
                    {@render scrubber()}
                    <div class="row">
                        {@render transport()}
                        <span class="fill"></span>
                        {@render volumeControl()}
                        {@render actions(track)}
                    </div>
                </div>
            {:else}
                {@render transport()}
                {@render cover(track)}
                <div class="meta">
                    <div class="title">{track.title}</div>
                    <div class="artist">{track.artist}</div>
                </div>
                {@render scrubber()}
                {@render volumeControl()}
                {@render actions(track)}
            {/if}

            <div
                class="grip"
                role="separator"
                aria-label="Изменить размер (двойной щелчок — сбросить)"
                onpointerdown={resizeDown}
                onpointermove={resizeMove}
                onpointerup={resizeUp}
                ondblclick={resetSize}
            ></div>
            <div class="mini-progress" style="width:{progress * 100}%"></div>
        </div>
    {/if}

    {#if lightbox}
        <CoverLightbox id={track.id} title={track.title} onClose={() => (lightbox = false)} />
    {/if}
{/if}

<style>
    .bar {
        position: fixed;
        left: 50%;
        bottom: max(16px, env(safe-area-inset-bottom));
        transform: translateX(-50%);
        z-index: 200;
        width: min(720px, calc(100vw - 20px));
        min-height: 62px;
        display: flex;
        align-items: center;
        gap: 10px;
        padding: 8px 14px 8px 6px;
        background: color-mix(in srgb, var(--bg-elev-2) 92%, transparent);
        backdrop-filter: blur(24px) saturate(1.5);
        -webkit-backdrop-filter: blur(24px) saturate(1.5);
        border-radius: 22px;
        box-shadow: var(--shadow-md);
        -webkit-user-select: none;
        user-select: none;
        overflow: hidden;
    }
    .bar.floating {
        bottom: auto;
        transform: none;
    }
    .bar.tall {
        align-items: stretch;
        gap: 16px;
        padding: 14px 18px 14px 6px;
    }
    .bar.vertical {
        flex-direction: column;
        align-items: stretch;
        justify-content: center;
        gap: 10px;
        padding: 22px 16px 14px;
    }
    .bar.vertical .handle {
        position: absolute;
        top: 3px;
        left: 50%;
        transform: translateX(-50%);
        padding: 2px 12px;
    }
    .bar.vertical .scrub {
        flex: 0 0 auto;
        min-width: 0;
    }
    .bar.vertical .volume {
        flex: 1;
        min-width: 0;
    }
    .bar.vertical .volume .range {
        width: 100%;
        max-width: 140px;
    }
    .meta.centred {
        text-align: center;
    }
    .row.centred {
        justify-content: center;
    }
    .handle {
        display: grid;
        place-items: center;
        color: var(--fg-dim);
        cursor: grab;
        touch-action: none;
        padding: 4px 0;
        flex: 0 0 auto;
        transition: color var(--t-fast);
    }
    .handle:hover {
        color: var(--fg-muted);
    }
    .handle:active {
        cursor: grabbing;
    }
    .transport {
        display: flex;
        align-items: center;
        gap: 2px;
        flex: 0 0 auto;
    }
    .play {
        width: 44px;
        height: 44px;
        padding: 0;
        border: none;
        background: var(--fg);
        color: var(--bg);
        border-radius: 50%;
        flex: 0 0 auto;
        transition: transform var(--t-fast), opacity var(--t-fast);
    }
    .play:hover {
        background: var(--fg);
        opacity: 0.88;
    }
    .cover {
        padding: 0;
        border: none;
        background: none;
        border-radius: 10px;
        flex: 0 0 auto;
        cursor: zoom-in;
        align-self: center;
    }
    .cover:disabled {
        cursor: default;
        background: none;
    }
    .cover:hover {
        background: none;
    }
    .column {
        flex: 1;
        min-width: 0;
        display: flex;
        flex-direction: column;
        justify-content: center;
        gap: 12px;
    }
    .row {
        display: flex;
        align-items: center;
        gap: 6px;
        min-width: 0;
    }
    .fill {
        flex: 1;
    }
    .meta {
        min-width: 0;
        width: 120px;
        flex: 0 1 auto;
    }
    .meta.big {
        width: auto;
    }
    .title {
        font-size: 0.84rem;
        font-weight: 600;
        white-space: nowrap;
        overflow: hidden;
        text-overflow: ellipsis;
    }
    .meta.big .title {
        font-size: 1.05rem;
    }
    .artist {
        font-size: 0.73rem;
        color: var(--fg-muted);
        white-space: nowrap;
        overflow: hidden;
        text-overflow: ellipsis;
    }
    .meta.big .artist {
        font-size: 0.82rem;
    }
    .scrub {
        flex: 1;
        display: flex;
        align-items: center;
        gap: 9px;
        min-width: 150px;
    }
    .t {
        font-size: 0.68rem;
        color: var(--fg-muted);
        flex: 0 0 auto;
        font-variant-numeric: tabular-nums;
    }
    .mono {
        font-family: var(--font-mono);
    }
    .volume {
        display: flex;
        align-items: center;
        gap: 2px;
        flex: 0 0 auto;
    }
    .volume .range {
        width: 78px;
    }
    .range {
        -webkit-appearance: none;
        appearance: none;
        width: 100%;
        height: 4px;
        border-radius: 3px;
        background: linear-gradient(to right, var(--fg) var(--p), var(--bg-elev-3) var(--p));
        cursor: pointer;
        padding: 0;
        border: none;
    }
    .range:focus {
        box-shadow: none;
        background: linear-gradient(to right, var(--fg) var(--p), var(--bg-elev-3) var(--p));
    }
    .range::-webkit-slider-thumb {
        -webkit-appearance: none;
        width: 12px;
        height: 12px;
        border-radius: 50%;
        background: var(--fg);
    }
    .range::-moz-range-thumb {
        width: 12px;
        height: 12px;
        border-radius: 50%;
        background: var(--fg);
        border: none;
    }
    .ctl {
        display: grid;
        place-items: center;
        width: 34px;
        height: 34px;
        padding: 0;
        color: var(--fg-muted);
        border-radius: 50%;
        border: none;
        background: transparent;
        flex: 0 0 auto;
        transition: color var(--t-fast);
    }
    .ctl:hover {
        color: var(--fg);
        background: transparent;
    }
    .grip {
        position: absolute;
        right: 0;
        bottom: 0;
        width: 16px;
        height: 16px;
        cursor: nwse-resize;
        touch-action: none;
        background:
            linear-gradient(135deg, transparent 55%, var(--fg-dim) 55%, var(--fg-dim) 62%, transparent 62%),
            linear-gradient(135deg, transparent 75%, var(--fg-dim) 75%, var(--fg-dim) 82%, transparent 82%);
        opacity: 0;
        transition: opacity var(--t-fast);
    }
    .bar:hover .grip {
        opacity: 1;
    }

    .pill {
        position: fixed;
        right: 18px;
        bottom: max(18px, env(safe-area-inset-bottom));
        z-index: 200;
        width: 58px;
        height: 58px;
        padding: 0;
        border: none;
        border-radius: 50%;
        display: grid;
        place-items: center;
        background: conic-gradient(var(--fg) var(--p), color-mix(in srgb, var(--bg-elev-3) 80%, transparent) var(--p));
        box-shadow: var(--shadow-md);
    }
    .pill:hover {
        background: conic-gradient(var(--fg) var(--p), color-mix(in srgb, var(--bg-elev-3) 80%, transparent) var(--p));
        transform: scale(1.05);
    }
    .eq {
        position: absolute;
        inset: 5px;
        border-radius: 50%;
        box-shadow: inset 0 0 0 2px color-mix(in srgb, var(--bg) 40%, transparent);
        animation: breathe 1.8s ease-in-out infinite;
    }
    @keyframes breathe {
        50% {
            box-shadow: inset 0 0 0 4px color-mix(in srgb, var(--bg) 25%, transparent);
        }
    }

    .mini-progress {
        display: none;
    }
    @media (max-width: 620px) {
        .bar,
        .bar.sized {
            left: 10px;
            right: 10px;
            width: auto;
            height: auto;
            transform: none;
            gap: 6px;
            padding: 6px 6px 6px 10px;
        }
        .bar.floating {
            left: 10px;
            right: 10px;
        }
        .mini-progress {
            display: block;
            position: absolute;
            left: 0;
            bottom: 0;
            height: 2px;
            background: var(--fg);
            transition: width 0.25s linear;
        }
        .scrub,
        .volume,
        .handle,
        .grip {
            display: none;
        }
        .meta {
            width: auto;
            flex: 1;
        }
        .pill {
            right: 12px;
        }
    }
</style>
