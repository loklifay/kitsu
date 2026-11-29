<script lang="ts">
    import { Play, Pause, Check } from "@lucide/svelte";
    import type { Track } from "../lib/types";
    import Artwork from "./Artwork.svelte";
    import { player } from "../stores/player";

    let {
        tracks,
        selectMode,
        selected,
        onToggle,
        onLongPress,
        onMenu,
    }: {
        tracks: Track[];
        selectMode: boolean;
        selected: Set<number>;
        onToggle: (id: number, range: boolean) => void;
        onLongPress: (id: number) => void;
        onMenu: (track: Track, e: MouseEvent, from?: Element) => void;
    } = $props();

    const rowKey = (t: Track): number => t.entryId ?? t.id;

    let pressTimer: ReturnType<typeof setTimeout> | null = null;
    let longFired = false;
    let lastPointer = "mouse";

    function pressStart(id: number, e: PointerEvent): void {
        lastPointer = e.pointerType;
        longFired = false;
        pressTimer = setTimeout(() => {
            longFired = true;
            onLongPress(id);
        }, 480);
    }
    function pressEnd(): void {
        if (pressTimer) clearTimeout(pressTimer);
        pressTimer = null;
    }
    function open(t: Track, e: MouseEvent): void {
        if (longFired) {
            longFired = false;
            return;
        }
        if (selectMode) onToggle(t.id, e.shiftKey);
        else if ($player.track?.id === t.id) player.toggle();
        else player.play(t, tracks);
    }
    // Android fires contextmenu on a long press too; that gesture already means "select".
    function contextMenu(t: Track, e: MouseEvent): void {
        if (lastPointer === "touch") {
            e.preventDefault();
            return;
        }
        onMenu(t, e);
    }
</script>

{#if tracks.length === 0}
    <div class="empty">Ничего не найдено</div>
{:else}
    <div class="grid">
        {#each tracks as t (rowKey(t))}
            {@const isCurrent = $player.track?.id === t.id}
            <button
                class="card"
                class:current={isCurrent}
                class:sel={selected.has(t.id)}
                onclick={(e) => open(t, e)}
                onpointerdown={(e) => pressStart(t.id, e)}
                onpointerup={pressEnd}
                onpointerleave={pressEnd}
                onpointercancel={pressEnd}
                oncontextmenu={(e) => contextMenu(t, e)}
                title={`${t.title} — ${t.artist}`}
            >
                <span class="art">
                    <Artwork id={t.id} hasArt={t.hasArt} size={172} radius={14} />
                    <span class="ov">
                        {#if isCurrent && $player.playing}<Pause size={26} fill="currentColor" />{:else}<Play
                                size={26}
                                fill="currentColor"
                            />{/if}
                    </span>
                    {#if selectMode}
                        <span class="check" class:on={selected.has(t.id)}>
                            {#if selected.has(t.id)}<Check size={13} strokeWidth={3} />{/if}
                        </span>
                    {/if}
                </span>
                <span class="nm">{t.title}</span>
                <span class="ar">{t.artist}</span>
            </button>
        {/each}
    </div>
{/if}

<style>
    .empty {
        padding: 60px 16px;
        text-align: center;
        color: var(--fg-muted);
        font-size: 0.875rem;
    }
    .grid {
        display: grid;
        grid-template-columns: repeat(auto-fill, minmax(140px, 1fr));
        gap: 18px 14px;
        overflow-y: auto;
        padding: 4px 2px 20px;
        align-content: start;
        flex: 1;
        min-height: 0;
    }
    .card {
        border: none;
        background: none;
        padding: 0;
        display: flex;
        flex-direction: column;
        align-items: stretch;
        gap: 4px;
        text-align: left;
        white-space: normal;
        -webkit-user-select: none;
        user-select: none;
    }
    .card:hover {
        background: none;
    }
    .art {
        position: relative;
        display: block;
        margin-bottom: 4px;
    }
    .art :global(.art) {
        width: 100% !important;
        height: auto !important;
        aspect-ratio: 1;
        transition: transform var(--t-med), opacity var(--t-med);
    }
    .card:hover .art :global(.art) {
        transform: translateY(-3px);
    }
    .card.sel .art :global(.art) {
        opacity: 0.55;
    }
    .ov {
        position: absolute;
        right: 10px;
        bottom: 10px;
        width: 44px;
        height: 44px;
        border-radius: 50%;
        display: grid;
        place-items: center;
        background: var(--fg);
        color: var(--bg);
        box-shadow: var(--shadow-sm);
        opacity: 0;
        transform: translateY(6px);
        transition: opacity var(--t-fast), transform var(--t-fast);
    }
    .card:hover .ov,
    .card.current .ov {
        opacity: 1;
        transform: none;
    }
    .check {
        position: absolute;
        left: 10px;
        top: 10px;
        width: 22px;
        height: 22px;
        border-radius: 6px;
        display: grid;
        place-items: center;
        background: color-mix(in srgb, var(--bg) 60%, transparent);
        box-shadow: inset 0 0 0 1.5px var(--fg);
        color: var(--bg);
    }
    .check.on {
        background: var(--fg);
    }
    .nm {
        font-size: 0.84rem;
        font-weight: 600;
        color: var(--fg);
        white-space: nowrap;
        overflow: hidden;
        text-overflow: ellipsis;
    }
    .card.current .nm {
        text-decoration: underline;
        text-underline-offset: 3px;
    }
    .ar {
        font-size: 0.74rem;
        color: var(--fg-muted);
        white-space: nowrap;
        overflow: hidden;
        text-overflow: ellipsis;
    }
    @media (hover: none) {
        .ov {
            display: none;
        }
    }
</style>
