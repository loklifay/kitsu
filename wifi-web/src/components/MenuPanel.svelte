<script lang="ts">
    import { onMount, tick } from "svelte";
    import { Check, ChevronRight } from "@lucide/svelte";
    import type { MenuAction, MenuAnchor, MenuEntry } from "../stores/menu";
    import MenuPanel from "./MenuPanel.svelte";

    let {
        entries,
        anchor,
        side = null,
        onPick,
        onBack,
    }: {
        entries: MenuEntry[];
        anchor: MenuAnchor;
        /** Set for a submenu: the row it grows out of. */
        side?: DOMRect | null;
        onPick: () => void;
        onBack?: () => void;
    } = $props();

    const MARGIN = 8;
    const HOVER_OPEN_MS = 140;

    let panel = $state<HTMLElement | null>(null);
    let left = $state(-9999);
    let top = $state(-9999);
    let active = $state(-1);
    let sub = $state<{ index: number; rect: DOMRect } | null>(null);
    let hoverTimer: ReturnType<typeof setTimeout> | null = null;

    const isAction = (e: MenuEntry): e is MenuAction => e.kind === undefined || e.kind === "item";
    const enabled = (i: number): boolean => {
        const e = entries[i];
        return isAction(e) && !e.disabled;
    };

    function place(): void {
        if (!panel) return;
        const w = panel.offsetWidth;
        const h = panel.offsetHeight;
        const vw = window.innerWidth;
        const vh = window.innerHeight;
        let x: number;
        let y: number;
        if (side) {
            x = side.right - 4;
            if (x + w > vw - MARGIN) x = side.left - w + 4;
            y = side.top - 5;
        } else if ("rect" in anchor) {
            const r = anchor.rect;
            x = anchor.align === "end" ? r.right - w : r.left;
            y = r.bottom + 6;
            if (y + h > vh - MARGIN && r.top - h - 6 >= MARGIN) y = r.top - h - 6;
        } else {
            x = anchor.x;
            y = anchor.y;
            if (x + w > vw - MARGIN) x = anchor.x - w;
            if (y + h > vh - MARGIN) y = anchor.y - h;
        }
        left = Math.max(MARGIN, Math.min(x, vw - w - MARGIN));
        top = Math.max(MARGIN, Math.min(y, vh - h - MARGIN));
    }

    onMount(() => {
        place();
        panel?.focus({ preventScroll: true });
        return () => hoverTimer && clearTimeout(hoverTimer);
    });

    function rowRect(i: number): DOMRect | null {
        return panel?.querySelector<HTMLElement>(`[data-i="${i}"]`)?.getBoundingClientRect() ?? null;
    }

    function openSub(i: number): void {
        const rect = rowRect(i);
        if (rect) sub = { index: i, rect };
    }

    function activate(i: number): void {
        const e = entries[i];
        if (!isAction(e) || e.disabled) return;
        if (e.submenu) {
            openSub(i);
            return;
        }
        onPick();
        e.action?.();
    }

    function hover(i: number): void {
        active = i;
        if (hoverTimer) clearTimeout(hoverTimer);
        const e = entries[i];
        if (sub && sub.index === i) return;
        hoverTimer = setTimeout(() => {
            if (isAction(e) && e.submenu && !e.disabled) openSub(i);
            else sub = null;
        }, HOVER_OPEN_MS);
    }

    function step(dir: 1 | -1): void {
        for (let n = 1; n <= entries.length; n++) {
            const i = (active + dir * n + entries.length) % entries.length;
            if (enabled(i)) {
                active = i;
                return;
            }
        }
    }

    async function onKey(e: KeyboardEvent): Promise<void> {
        if (sub) return;
        switch (e.key) {
            case "ArrowDown":
                step(1);
                break;
            case "ArrowUp":
                step(-1);
                break;
            case "Enter":
            case " ":
                if (active >= 0) activate(active);
                break;
            case "ArrowRight":
                if (active >= 0 && enabled(active) && (entries[active] as MenuAction).submenu) openSub(active);
                break;
            case "ArrowLeft":
                onBack?.();
                break;
            default:
                return;
        }
        e.preventDefault();
        e.stopPropagation();
        await tick();
    }
</script>

<div
    class="menu"
    role="menu"
    tabindex="-1"
    bind:this={panel}
    style="left:{left}px; top:{top}px"
    onkeydown={onKey}
    oncontextmenu={(e) => e.preventDefault()}
>
    {#each entries as entry, i (i)}
        {#if entry.kind === "separator"}
            <div class="sep" role="separator"></div>
        {:else if entry.kind === "label"}
            <div class="label">{entry.label}</div>
        {:else}
            <button
                class="item"
                class:danger={entry.danger}
                class:active={active === i}
                class:open={sub?.index === i}
                role="menuitem"
                data-i={i}
                disabled={entry.disabled}
                aria-haspopup={entry.submenu ? "menu" : undefined}
                onpointerenter={() => hover(i)}
                onclick={() => activate(i)}
            >
                <span class="ic">
                    {#if entry.icon}<entry.icon size={16} />{:else if entry.checked}<Check size={16} />{/if}
                </span>
                <span class="lbl">{entry.label}</span>
                {#if entry.hint}<span class="hint">{entry.hint}</span>{/if}
                {#if entry.submenu}<ChevronRight size={15} class="more" />{:else if entry.checked && entry.icon}<Check
                        size={15}
                        class="more"
                    />{/if}
            </button>
        {/if}
    {/each}
</div>

{#if sub}
    {@const parent = entries[sub.index] as MenuAction}
    <MenuPanel
        entries={parent.submenu ?? []}
        {anchor}
        side={sub.rect}
        {onPick}
        onBack={() => {
            sub = null;
            panel?.focus({ preventScroll: true });
        }}
    />
{/if}

<style>
    .menu {
        position: fixed;
        z-index: 600;
        min-width: 200px;
        max-width: min(320px, calc(100vw - 16px));
        max-height: calc(100dvh - 16px);
        overflow-y: auto;
        padding: 5px;
        display: flex;
        flex-direction: column;
        background: color-mix(in srgb, var(--bg-elev-2) 94%, transparent);
        backdrop-filter: blur(18px) saturate(1.3);
        border-radius: var(--radius-md);
        box-shadow: var(--shadow-md);
        outline: none;
        animation: pop 0.12s ease;
    }
    @keyframes pop {
        from {
            opacity: 0;
            transform: scale(0.97);
        }
    }
    .item {
        display: flex;
        align-items: center;
        justify-content: flex-start;
        gap: 10px;
        width: 100%;
        padding: 8px 10px;
        border: none;
        border-radius: var(--radius-sm);
        background: transparent;
        color: var(--fg-soft);
        font-size: 0.84rem;
        text-align: left;
    }
    .item:hover,
    .item.active,
    .item.open {
        background: var(--accent-soft);
        color: var(--fg);
    }
    .item:active {
        transform: none;
    }
    .item.danger {
        color: var(--danger);
    }
    .item.danger:hover,
    .item.danger.active {
        background: color-mix(in srgb, var(--danger) 14%, transparent);
    }
    .item:disabled {
        color: var(--fg-dim);
        background: transparent;
    }
    .ic {
        width: 16px;
        display: grid;
        place-items: center;
        flex: 0 0 auto;
        color: var(--fg-muted);
    }
    .item:hover .ic,
    .item.active .ic,
    .item.danger .ic {
        color: inherit;
    }
    .lbl {
        flex: 1;
        min-width: 0;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }
    .hint {
        font-size: 0.72rem;
        color: var(--fg-dim);
        flex: 0 0 auto;
    }
    .item :global(.more) {
        color: var(--fg-dim);
        flex: 0 0 auto;
    }
    .sep {
        height: 1px;
        margin: 4px 8px;
        background: var(--border);
        flex: 0 0 auto;
    }
    .label {
        padding: 6px 10px 3px;
        font-size: 0.66rem;
        text-transform: uppercase;
        letter-spacing: 0.08em;
        color: var(--fg-dim);
        font-weight: 600;
    }
    @media (pointer: coarse) {
        .item {
            padding: 11px 12px;
            font-size: 0.9rem;
        }
    }
</style>
