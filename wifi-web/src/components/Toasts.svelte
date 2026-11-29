<script lang="ts">
    import { fly } from "svelte/transition";
    import { flip } from "svelte/animate";
    import { CircleCheck, TriangleAlert, Info, X } from "@lucide/svelte";
    import { toasts, type ToastKind } from "../stores/toasts";

    function iconFor(kind: ToastKind) {
        if (kind === "success") return CircleCheck;
        if (kind === "error") return TriangleAlert;
        return Info;
    }
</script>

<div class="host" aria-live="polite">
    {#each $toasts as t (t.id)}
        {@const Icon = iconFor(t.kind)}
        <div class="toast {t.kind}" animate:flip={{ duration: 200 }} transition:fly={{ y: -14, duration: 240 }}>
            <Icon size={17} />
            <span class="msg">{t.message}</span>
            <button class="ghost icon x" onclick={() => toasts.dismiss(t.id)} aria-label="Закрыть">
                <X size={15} />
            </button>
        </div>
    {/each}
</div>

<style>
    /* Top centre on a phone, top right where the page is wide enough to keep a corner free. */
    .host {
        position: fixed;
        left: 50%;
        top: max(12px, env(safe-area-inset-top));
        transform: translateX(-50%);
        z-index: 300;
        display: flex;
        flex-direction: column;
        gap: 10px;
        width: min(440px, calc(100vw - 24px));
        pointer-events: none;
    }
    @media (min-width: 900px) {
        .host {
            left: auto;
            right: 18px;
            top: 72px;
            transform: none;
            width: 380px;
        }
    }
    .toast {
        pointer-events: auto;
        display: flex;
        align-items: center;
        gap: 11px;
        padding: 11px 12px 11px 14px;
        background: color-mix(in srgb, var(--bg-elev-2) 94%, transparent);
        backdrop-filter: blur(20px) saturate(1.4);
        -webkit-backdrop-filter: blur(20px) saturate(1.4);
        border-radius: var(--radius-lg);
        box-shadow: var(--shadow-md);
        font-size: 0.875rem;
    }
    .toast.success {
        color: var(--ok);
    }
    .toast.error {
        color: var(--danger);
    }
    .msg {
        flex: 1;
        color: var(--fg);
        min-width: 0;
    }
    .x {
        width: 26px;
        height: 26px;
        color: var(--fg-muted);
    }
</style>
