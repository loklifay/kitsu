<script lang="ts">
    import { Play, Pause, Download, Check, EyeOff, EllipsisVertical, Heart } from "@lucide/svelte";
    import type { Track } from "../lib/types";
    import Artwork from "./Artwork.svelte";
    import { formatDuration, formatBytes } from "../lib/format";
    import { player } from "../stores/player";
    import { startTrackDrag, carriesTracks, droppedTracks } from "../lib/drag";

    let {
        tracks,
        selectMode,
        selected,
        onToggle,
        onLongPress,
        onMenu,
        reveal = null,
        onRevealed,
        dragEnabled = false,
        onReorder,
    }: {
        tracks: Track[];
        selectMode: boolean;
        selected: Set<number>;
        onToggle: (id: number, range: boolean) => void;
        onLongPress: (id: number) => void;
        onMenu: (track: Track, e: MouseEvent, from?: Element) => void;
        /** Scrolls to and flashes this track; a new nonce repeats it for the same id. */
        reveal?: { id: number; nonce: number } | null;
        /** A reveal happens once: kept, it would pull the list back to the track whenever the list is rebuilt. */
        onRevealed?: () => void;
        /** Rows can be dragged onto a folder or playlist in the sidebar. */
        dragEnabled?: boolean;
        /** Set in an editable playlist shown in its own order: a row dropped on a row moves there. */
        onReorder?: (entryIds: number[], targetEntryId: number, after: boolean) => void;
    } = $props();

    const rowKey = (t: Track): number => t.entryId ?? t.id;

    // What a drag carries: the whole selection when the row is part of it, else the row alone.
    function dragStart(t: Track, e: DragEvent): void {
        pressEnd();
        const rows = selected.has(t.id) && selected.size > 1 ? tracks.filter((r) => selected.has(r.id)) : [t];
        startTrackDrag(e, {
            trackIds: [...new Set(rows.map((r) => r.id))],
            entryIds: rows.map((r) => r.entryId).filter((id): id is number => id !== undefined),
        });
    }

    let dropAt = $state<{ key: number; after: boolean } | null>(null);

    function dragOver(t: Track, e: DragEvent): void {
        if (!onReorder || t.entryId === undefined || !carriesTracks(e)) return;
        e.preventDefault();
        const box = (e.currentTarget as HTMLElement).getBoundingClientRect();
        dropAt = { key: rowKey(t), after: e.clientY > box.top + box.height / 2 };
    }

    function drop(t: Track, e: DragEvent): void {
        const target = dropAt;
        dropAt = null;
        const payload = droppedTracks(e);
        if (!onReorder || !target || t.entryId === undefined || !payload || payload.entryIds.length === 0) return;
        e.preventDefault();
        e.stopPropagation();
        if (!payload.entryIds.includes(t.entryId)) onReorder(payload.entryIds, t.entryId, target.after);
    }

    const LOSSLESS = new Set(["flac", "wav", "alac", "ape", "aiff", "wv"]);
    const ROW = 56;
    const OVERSCAN = 8;

    let scroller = $state<HTMLElement | null>(null);
    let scrollTop = $state(0);
    let viewH = $state(700);

    const start = $derived(Math.max(0, Math.floor(scrollTop / ROW) - OVERSCAN));
    const end = $derived(Math.min(tracks.length, Math.ceil((scrollTop + viewH) / ROW) + OVERSCAN));
    const visible = $derived(tracks.slice(start, end));

    function onScroll(): void {
        if (scroller) scrollTop = scroller.scrollTop;
    }

    $effect(() => {
        if (!scroller) return;
        const measure = () => (viewH = scroller!.clientHeight);
        measure();
        const ro = new ResizeObserver(measure);
        ro.observe(scroller);
        return () => ro.disconnect();
    });

    // Reset scroll to top when the filtered set changes (folder/search/sort switch).
    let sig = $derived(`${tracks.length}:${tracks[0]?.id ?? 0}`);
    $effect(() => {
        void sig;
        if (scroller) scroller.scrollTop = 0;
        scrollTop = 0;
    });

    let handledReveal = 0;
    let flashId = $state<number | null>(null);
    $effect(() => {
        if (!reveal || reveal.nonce === handledReveal || !scroller) return;
        const index = tracks.findIndex((t) => t.id === reveal.id);
        if (index === -1) return;
        handledReveal = reveal.nonce;
        const target = Math.max(0, index * ROW - (viewH - ROW) / 2);
        scroller.scrollTo({ top: target, behavior: "smooth" });
        flashId = reveal.id;
        setTimeout(() => (flashId = null), 1600);
        onRevealed?.();
    });

    // Android fires contextmenu on a long press too; that gesture already means "select".
    let lastPointer = "mouse";
    function contextMenu(t: Track, e: MouseEvent): void {
        if (lastPointer === "touch") {
            e.preventDefault();
            return;
        }
        onMenu(t, e);
    }

    let pressTimer: ReturnType<typeof setTimeout> | null = null;
    let longFired = false;

    function pressStart(id: number, e: PointerEvent): void {
        lastPointer = e.pointerType;
        longFired = false;
        pressTimer = setTimeout(() => {
            longFired = true;
            onLongPress(id);
        }, 480);
    }
    function pressEnd(): void {
        if (pressTimer) {
            clearTimeout(pressTimer);
            pressTimer = null;
        }
    }
    function rowClick(t: Track, e: MouseEvent): void {
        if (longFired) {
            longFired = false;
            return;
        }
        if (selectMode) onToggle(t.id, e.shiftKey);
        else player.play(t, tracks);
    }
</script>

{#if tracks.length === 0}
    <div class="empty">Ничего не найдено</div>
{:else}
    <div class="scroller" bind:this={scroller} onscroll={onScroll}>
        <div class="spacer" style="height:{tracks.length * ROW}px">
            <ul class="list" style="transform:translateY({start * ROW}px)">
                {#each visible as t (rowKey(t))}
                    {@const isCurrent = $player.track?.id === t.id}
                    <li
                        class="row"
                        class:sel={selected.has(t.id)}
                        class:current={isCurrent}
                        class:flash={flashId === t.id}
                        class:drop-before={dropAt?.key === rowKey(t) && !dropAt.after}
                        class:drop-after={dropAt?.key === rowKey(t) && dropAt.after}
                        draggable={dragEnabled}
                        ondragstart={(e) => dragStart(t, e)}
                        ondragover={(e) => dragOver(t, e)}
                        ondragleave={() => dropAt?.key === rowKey(t) && (dropAt = null)}
                        ondrop={(e) => drop(t, e)}
                        ondragend={() => (dropAt = null)}
                        oncontextmenu={(e) => contextMenu(t, e)}
                    >
                        {#if selectMode}
                            <button
                                class="check"
                                class:on={selected.has(t.id)}
                                onclick={(e) => onToggle(t.id, e.shiftKey)}
                                aria-label="Выбрать"
                                aria-pressed={selected.has(t.id)}
                            >
                                {#if selected.has(t.id)}<Check size={13} strokeWidth={3} />{/if}
                            </button>
                        {/if}

                        <button class="art-btn" onclick={() => player.play(t, tracks)} aria-label="Слушать {t.title}">
                            <Artwork id={t.id} hasArt={t.hasArt} size={40} />
                            <span class="ov">
                                {#if isCurrent && $player.playing}<Pause size={15} fill="currentColor" />{:else}<Play
                                        size={15}
                                        fill="currentColor"
                                    />{/if}
                            </span>
                        </button>

                        <button
                            class="info"
                            onclick={(e) => rowClick(t, e)}
                            onpointerdown={(e) => pressStart(t.id, e)}
                            onpointerup={pressEnd}
                            onpointerleave={pressEnd}
                            onpointercancel={pressEnd}
                        >
                            <span class="title">
                                {#if t.hidden}<EyeOff size={12} class="hidmark" />{/if}
                                {#if t.favorite}<Heart size={11} class="favmark" fill="currentColor" />{/if}
                                {t.title}
                            </span>
                            <span class="sub">{t.artist}{t.album ? ` · ${t.album}` : ""}</span>
                        </button>

                        <span class="badge" class:lossless={LOSSLESS.has(t.format)}>{t.format.toUpperCase()}</span>
                        <span class="dur mono">{formatDuration(t.durationMs)}</span>
                        <span class="size mono">{formatBytes(t.sizeBytes)}</span>
                        <a class="dl" href={`/download/${t.id}`} download aria-label="Скачать {t.title}"><Download size={16} /></a>
                        <button
                            class="more"
                            onclick={(e) => onMenu(t, e, e.currentTarget)}
                            aria-label="Действия"
                            aria-haspopup="menu"><EllipsisVertical size={16} /></button
                        >
                    </li>
                {/each}
            </ul>
        </div>
    </div>
{/if}

<style>
    .empty {
        padding: 60px 16px;
        text-align: center;
        color: var(--fg-muted);
        font-size: 0.875rem;
    }
    .scroller {
        flex: 1;
        min-height: 0;
        overflow-y: auto;
        overflow-x: hidden;
    }
    .spacer {
        position: relative;
        width: 100%;
    }
    .list {
        list-style: none;
        margin: 0;
        padding: 0;
        position: absolute;
        top: 0;
        left: 0;
        right: 0;
        will-change: transform;
    }
    .row {
        height: 56px;
        display: flex;
        align-items: center;
        gap: 12px;
        padding: 0 8px;
        border-radius: var(--radius-md);
        transition: background var(--t-fast);
    }
    .row:hover {
        background: var(--accent-hover);
    }
    .row.sel {
        background: var(--accent-soft);
    }
    .row.drop-before {
        box-shadow: inset 0 2px 0 var(--fg);
    }
    .row.drop-after {
        box-shadow: inset 0 -2px 0 var(--fg);
    }
    .row.flash {
        animation: flash 1.6s ease;
    }
    @keyframes flash {
        0%,
        40% {
            background: color-mix(in srgb, var(--fg) 16%, transparent);
        }
    }

    .check {
        width: 22px;
        height: 22px;
        min-width: 22px;
        padding: 0;
        border-radius: 6px;
        border: 1.5px solid var(--border-strong);
        color: var(--bg);
        flex: 0 0 auto;
    }
    .check.on {
        background: var(--fg);
        border-color: var(--fg);
    }

    .art-btn {
        position: relative;
        padding: 0;
        border: none;
        background: none;
        border-radius: 8px;
        flex: 0 0 auto;
    }
    .art-btn .ov {
        position: absolute;
        inset: 0;
        display: grid;
        place-items: center;
        background: rgba(0, 0, 0, 0.5);
        color: #fff;
        border-radius: 8px;
        opacity: 0;
        transition: opacity var(--t-fast);
    }
    .art-btn:hover .ov,
    .row.current .art-btn .ov {
        opacity: 1;
    }

    .info {
        flex: 1;
        min-width: 0;
        height: 100%;
        display: flex;
        flex-direction: column;
        justify-content: center;
        align-items: flex-start;
        gap: 1px;
        padding: 0;
        border: none;
        background: none;
        text-align: left;
        touch-action: pan-y;
        -webkit-user-select: none;
        user-select: none;
    }
    .title {
        font-size: 0.875rem;
        font-weight: 500;
        color: var(--fg);
        white-space: nowrap;
        overflow: hidden;
        text-overflow: ellipsis;
        max-width: 100%;
        display: inline-flex;
        align-items: center;
        gap: 5px;
    }
    .title :global(.hidmark),
    .title :global(.favmark) {
        color: var(--fg-dim);
        flex: 0 0 auto;
    }
    .sub {
        font-size: 0.76rem;
        color: var(--fg-muted);
        white-space: nowrap;
        overflow: hidden;
        text-overflow: ellipsis;
        max-width: 100%;
    }

    .badge {
        font-family: var(--font-mono);
        font-size: 0.62rem;
        letter-spacing: 0.04em;
        padding: 3px 6px;
        border-radius: 5px;
        background: var(--bg-elev-3);
        color: var(--fg-muted);
        flex: 0 0 auto;
    }
    .badge.lossless {
        background: color-mix(in srgb, var(--info) 16%, transparent);
        color: var(--info);
    }
    .dur,
    .size {
        font-size: 0.74rem;
        color: var(--fg-muted);
        flex: 0 0 auto;
        font-variant-numeric: tabular-nums;
    }
    .mono {
        font-family: var(--font-mono);
    }
    .size {
        width: 62px;
        text-align: right;
    }
    .dl {
        display: grid;
        place-items: center;
        width: 34px;
        height: 34px;
        color: var(--fg-muted);
        border-radius: var(--radius-sm);
        flex: 0 0 auto;
    }
    .dl,
    .more {
        transition: color var(--t-fast), opacity var(--t-fast);
    }
    .dl:hover,
    .more:hover {
        color: var(--fg);
        background: transparent;
    }
    .more {
        width: 32px;
        height: 34px;
        padding: 0;
        border: none;
        border-radius: var(--radius-sm);
        color: var(--fg-muted);
        flex: 0 0 auto;
        opacity: 0;
    }
    .row:hover .more,
    .more:focus-visible {
        opacity: 1;
    }
    @media (hover: none) {
        .more {
            opacity: 1;
        }
    }

    @media (max-width: 620px) {
        .badge,
        .size,
        .dl {
            display: none;
        }
        .row {
            gap: 10px;
            padding: 0 4px;
        }
    }
</style>
