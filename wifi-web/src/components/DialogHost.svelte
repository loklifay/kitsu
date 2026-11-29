<script lang="ts">
    import { dialog, type OpenDialog } from "../stores/dialog";
    import Modal from "./Modal.svelte";

    let value = $state("");

    $effect(() => {
        value = $dialog?.input?.value ?? "";
    });

    // Enter answers with the first action that is not "cancel".
    function submit(e: SubmitEvent, current: OpenDialog): void {
        e.preventDefault();
        const primary = current.actions.find((a) => a.tone !== "plain");
        if (primary) dialog.answer(current, primary.id, value);
    }
</script>

{#if $dialog}
    {@const current = $dialog}
    <Modal title={current.title} onClose={() => dialog.answer(current, null, value)}>
        <form onsubmit={(e) => submit(e, current)}>
            {#if current.message}<p class="msg">{current.message}</p>{/if}
            {#if current.details && current.details.length > 0}
                <ul class="details">
                    {#each current.details as line, i (i)}<li>{line}</li>{/each}
                </ul>
            {/if}
            {#if current.input}
                <input bind:value placeholder={current.input.placeholder ?? ""} />
            {/if}
        </form>
        {#snippet footer()}
            {#each current.actions as action (action.id)}
                <button class={action.tone ?? "plain"} onclick={() => dialog.answer(current, action.id, value)}>
                    {action.label}
                </button>
            {/each}
        {/snippet}
    </Modal>
{/if}

<style>
    .msg {
        margin: 0 0 10px;
        color: var(--fg-soft);
        font-size: 0.88rem;
    }
    .details {
        margin: 0 0 6px;
        padding: 8px 12px;
        list-style: none;
        max-height: 180px;
        overflow-y: auto;
        border-radius: var(--radius-sm);
        background: var(--bg-elev-3);
        font-size: 0.8rem;
        color: var(--fg-muted);
    }
    .details li {
        white-space: nowrap;
        overflow: hidden;
        text-overflow: ellipsis;
        padding: 2px 0;
    }
    input {
        border: none;
        background: var(--bg-elev-3);
    }
    input:focus {
        box-shadow: none;
    }
</style>
