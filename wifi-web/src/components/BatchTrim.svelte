<script lang="ts">
    import { LoaderCircle, Replace, CopyPlus } from "@lucide/svelte";
    import { api, ApiError } from "../lib/api";
    import { toasts } from "../stores/toasts";
    import Modal from "./Modal.svelte";

    let { trackIds, onClose }: { trackIds: number[]; onClose: () => void } = $props();

    let head = $state("0");
    let tail = $state("0");
    let mode = $state<"REPLACE" | "COPY">("REPLACE");
    let busy = $state(false);

    const seconds = (v: string): number => Math.max(0, Number.parseFloat(v.replace(",", ".")) || 0);
    const nothing = $derived(seconds(head) === 0 && seconds(tail) === 0);

    async function start(e?: SubmitEvent): Promise<void> {
        e?.preventDefault();
        if (busy || nothing) return;
        busy = true;
        try {
            await api.post("/api/trim/batch", {
                trackIds,
                headMs: Math.round(seconds(head) * 1000),
                tailMs: Math.round(seconds(tail) * 1000),
                mode,
            });
            toasts.success(`Обрезка ${trackIds.length} трек(ов) запущена на устройстве`);
            onClose();
        } catch (err) {
            toasts.error(err instanceof ApiError ? err.message : "Не удалось запустить обрезку");
        } finally {
            busy = false;
        }
    }
</script>

<Modal title="Обрезать треки: {trackIds.length}" {onClose} width={420}>
    <form id="batch-trim" onsubmit={start}>
        <p class="hint">Срезает одинаковое время с начала и с конца каждого трека. Работа идёт на телефоне в фоне.</p>
        <div class="row">
            <label>С начала, сек<input bind:value={head} inputmode="decimal" /></label>
            <label>С конца, сек<input bind:value={tail} inputmode="decimal" /></label>
        </div>
        <div class="modes" role="radiogroup" aria-label="Как сохранить">
            <button type="button" class:on={mode === "REPLACE"} onclick={() => (mode = "REPLACE")}><Replace size={15} /> Заменить</button>
            <button type="button" class:on={mode === "COPY"} onclick={() => (mode = "COPY")}><CopyPlus size={15} /> Копии</button>
        </div>
        {#if mode === "REPLACE"}<p class="hint">Треки в форматах без обрезки без потерь будут сохранены копиями.</p>{/if}
    </form>
    {#snippet footer()}
        <button class="plain" onclick={onClose}>Отмена</button>
        <button class="primary" type="submit" form="batch-trim" disabled={busy || nothing}>
            {#if busy}<LoaderCircle size={15} class="spin" />{/if} Обрезать
        </button>
    {/snippet}
</Modal>

<style>
    .hint {
        margin: 0 0 12px;
        font-size: 0.8rem;
        color: var(--fg-muted);
    }
    .row {
        display: grid;
        grid-template-columns: 1fr 1fr;
        gap: 12px;
        margin-bottom: 12px;
    }
    label {
        display: flex;
        flex-direction: column;
        gap: 4px;
        font-size: 0.72rem;
        color: var(--fg-muted);
    }
    input {
        border: none;
        background: var(--bg-elev-3);
        padding: 9px 11px;
    }
    .modes {
        display: flex;
        gap: 6px;
        margin-bottom: 8px;
    }
    .modes button {
        border: none;
        background: var(--bg-elev-3);
        color: var(--fg-soft);
        border-radius: 999px;
        padding: 7px 14px;
        font-size: 0.82rem;
    }
    .modes button.on {
        background: var(--fg);
        color: var(--bg);
    }
</style>
