<script lang="ts">
    import { KeyRound, LoaderCircle } from "@lucide/svelte";
    import { api, ApiError } from "../lib/api";
    import AppIcon from "./AppIcon.svelte";

    let { onUnlocked }: { onUnlocked: () => void } = $props();

    let pin = $state("");
    let busy = $state(false);
    let error = $state<string | null>(null);

    async function submit(e: SubmitEvent) {
        e.preventDefault();
        if (!pin.trim() || busy) return;
        busy = true;
        error = null;
        try {
            await api.post("/api/login", { pin: pin.trim() });
            onUnlocked();
        } catch (err) {
            error = err instanceof ApiError && err.status === 401 ? "Неверный PIN" : "Не удалось войти";
            pin = "";
        } finally {
            busy = false;
        }
    }
</script>

<div class="page fade-in">
    <form class="card" onsubmit={submit}>
        <AppIcon size={44} />
        <h1>Kitsu</h1>
        <p class="sub">Введите PIN, показанный на устройстве</p>

        <input
            type="password"
            inputmode="numeric"
            autocomplete="one-time-code"
            placeholder="••••"
            bind:value={pin}
            disabled={busy}
            aria-label="PIN"
        />

        {#if error}<div class="err">{error}</div>{/if}

        <button type="submit" class="primary" disabled={busy || !pin.trim()}>
            {#if busy}<LoaderCircle size={16} class="spin" />{:else}<KeyRound size={16} />{/if}
            Разблокировать
        </button>
    </form>
</div>

<style>
    .page {
        min-height: 100dvh;
        display: grid;
        place-items: center;
        padding: 24px;
        background: radial-gradient(circle at 50% 18%, color-mix(in srgb, var(--bg) 90%, var(--fg)), var(--bg) 70%);
    }
    .card {
        width: 100%;
        max-width: 340px;
        display: flex;
        flex-direction: column;
        gap: 12px;
        align-items: stretch;
        padding: 30px 26px;
        background: var(--bg-elev-1);
        border: 1px solid var(--border);
        border-radius: var(--radius-lg);
        box-shadow: var(--shadow-md);
        text-align: center;
    }
    h1 {
        font-size: 1.5rem;
        letter-spacing: 0.02em;
    }
    .sub {
        margin: 0 0 6px;
        color: var(--fg-muted);
        font-size: 0.8125rem;
    }
    .err {
        color: var(--danger);
        font-size: 0.8125rem;
    }
    .card :global(.app-icon) {
        margin: 0 auto 4px;
    }
    button.primary {
        justify-content: center;
    }
</style>
