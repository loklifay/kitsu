<script lang="ts">
    import { fade, scale } from "svelte/transition";
    import { X } from "@lucide/svelte";

    let { id, title, onClose }: { id: number; title: string; onClose: () => void } = $props();

    $effect(() => {
        const onKey = (e: KeyboardEvent) => {
            if (e.key !== "Escape") return;
            e.preventDefault();
            e.stopPropagation();
            onClose();
        };
        window.addEventListener("keydown", onKey, true);
        return () => window.removeEventListener("keydown", onKey, true);
    });
</script>

<div class="backdrop" role="presentation" transition:fade={{ duration: 160 }} onclick={onClose}>
    <img src={`/api/artwork/${id}?s=1024`} alt={title} transition:scale={{ start: 0.92, duration: 200 }} />
    <button class="close" onclick={onClose} aria-label="Закрыть"><X size={22} /></button>
</div>

<style>
    .backdrop {
        position: fixed;
        inset: 0;
        z-index: 450;
        display: grid;
        place-items: center;
        padding: 24px;
        background: color-mix(in srgb, var(--bg) 82%, transparent);
        backdrop-filter: blur(18px);
        cursor: zoom-out;
    }
    img {
        max-width: min(92vw, 1024px);
        max-height: 88vh;
        border-radius: 18px;
        box-shadow: var(--shadow-md);
        object-fit: contain;
    }
    .close {
        position: fixed;
        top: max(14px, env(safe-area-inset-top));
        right: 14px;
        width: 42px;
        height: 42px;
        padding: 0;
        border: none;
        border-radius: 50%;
        background: transparent;
        color: var(--fg-muted);
    }
    .close:hover {
        color: var(--fg);
        background: transparent;
    }
</style>
