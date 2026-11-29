<script lang="ts">
    import type { Snippet } from "svelte";
    import { fade, scale } from "svelte/transition";
    import { X } from "@lucide/svelte";

    let {
        title,
        onClose,
        width = 420,
        children,
        footer,
    }: {
        title: string;
        onClose: () => void;
        width?: number;
        children: Snippet;
        footer?: Snippet;
    } = $props();

    let card = $state<HTMLElement | null>(null);

    $effect(() => {
        const previous = document.activeElement as HTMLElement | null;
        const first = card?.querySelector<HTMLElement>("input, textarea, [data-autofocus]");
        (first ?? card)?.focus();
        const onKey = (e: KeyboardEvent) => {
            if (e.key !== "Escape") return;
            // A field that takes Escape back for itself (cancelling what was typed) keeps the dialog open.
            if ((e.target as Element | null)?.closest?.("[data-own-escape]")) return;
            e.stopPropagation();
            onClose();
        };
        window.addEventListener("keydown", onKey, true);
        return () => {
            window.removeEventListener("keydown", onKey, true);
            previous?.focus?.();
        };
    });
</script>

<div
    class="backdrop"
    role="presentation"
    transition:fade={{ duration: 140 }}
    onpointerdown={(e) => e.target === e.currentTarget && onClose()}
>
    <div
        class="card"
        style="--w:{width}px"
        role="dialog"
        aria-modal="true"
        aria-label={title}
        tabindex="-1"
        bind:this={card}
        transition:scale={{ start: 0.96, duration: 160 }}
    >
        <header>
            <h2>{title}</h2>
            <button class="close" onclick={onClose} aria-label="Закрыть"><X size={17} /></button>
        </header>
        <div class="body">{@render children()}</div>
        {#if footer}<footer>{@render footer()}</footer>{/if}
    </div>
</div>

<style>
    .backdrop {
        position: fixed;
        inset: 0;
        z-index: 500;
        display: grid;
        place-items: center;
        padding: 16px;
        background: color-mix(in srgb, var(--bg) 62%, transparent);
        backdrop-filter: blur(6px);
    }
    .card {
        width: min(var(--w), 100%);
        max-height: calc(100dvh - 32px);
        display: flex;
        flex-direction: column;
        background: var(--bg-elev-2);
        border-radius: var(--radius-lg);
        box-shadow: var(--shadow-md);
        outline: none;
    }
    header {
        display: flex;
        align-items: center;
        gap: 10px;
        padding: 16px 12px 6px 20px;
    }
    h2 {
        flex: 1;
        min-width: 0;
        font-size: 1rem;
    }
    .close {
        width: 32px;
        height: 32px;
        padding: 0;
        border: none;
        border-radius: 50%;
        color: var(--fg-muted);
    }
    .close:hover {
        color: var(--fg);
    }
    .body {
        padding: 6px 20px 14px;
        overflow-y: auto;
        min-height: 0;
    }
    footer {
        display: flex;
        justify-content: flex-end;
        flex-wrap: wrap;
        gap: 8px;
        padding: 4px 16px 16px;
    }
    footer :global(button) {
        border: none;
        border-radius: 999px;
        padding: 9px 16px;
        font-size: 0.86rem;
    }
    footer :global(button.plain) {
        color: var(--fg-soft);
    }
    footer :global(button.primary) {
        background: var(--fg);
        color: var(--bg);
    }
    footer :global(button.primary:hover) {
        background: color-mix(in srgb, var(--fg) 86%, var(--bg));
    }
    footer :global(button.danger) {
        background: color-mix(in srgb, var(--danger) 16%, transparent);
        color: var(--danger);
    }
    @media (max-width: 620px) {
        .backdrop {
            place-items: end stretch;
            padding: 0;
        }
        .card {
            width: 100%;
            max-height: 92dvh;
            border-radius: var(--radius-lg) var(--radius-lg) 0 0;
            padding-bottom: env(safe-area-inset-bottom);
        }
    }
</style>
