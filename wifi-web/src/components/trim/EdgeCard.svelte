<script lang="ts">
    import type { Component } from "svelte";
    import { LocateFixed } from "@lucide/svelte";
    import { formatMs, parseTrimTime, STEPS_MS } from "../../lib/trim";
    import { repeating } from "./hold";

    let {
        icon: Icon,
        label,
        valueMs,
        selected = false,
        danger = false,
        onSelect,
        onCommit,
        onNudge,
        onToPlayhead,
    }: {
        icon: Component<{ size?: number }>;
        label: string;
        valueMs: number;
        selected?: boolean;
        danger?: boolean;
        /** Absent on a card that only reads, like the length. */
        onSelect?: () => void;
        onCommit?: (ms: number) => void;
        onNudge?: (deltaMs: number) => void;
        /** Null while there is no place to put the edge. */
        onToPlayhead?: (() => void) | null;
    } = $props();

    let editing = $state(false);
    let text = $state("");

    function startEditing(): void {
        if (!onCommit) return;
        onSelect?.();
        text = formatMs(valueMs);
        editing = true;
    }
    function finish(): void {
        if (!editing) return;
        editing = false;
        const ms = parseTrimTime(text);
        if (ms !== null) onCommit?.(ms);
    }
    function focusSelected(node: HTMLInputElement): void {
        node.focus();
        node.select();
    }
    const stepLabel = (delta: number): string =>
        `${delta < 0 ? "−" : "+"}${(Math.abs(delta) / 1000).toLocaleString("ru-RU", { maximumFractionDigits: 1 })}`;
</script>

<!-- svelte-ignore a11y_no_static_element_interactions, a11y_click_events_have_key_events -->
<div class="card" class:selected class:danger class:reads={!onSelect} onclick={() => onSelect?.()}>
    <div class="head">
        <span class="label"><Icon size={14} /> {label}</span>
        {#if onToPlayhead !== undefined}
            <button
                class="here"
                disabled={!onToPlayhead}
                onclick={(e) => {
                    e.stopPropagation();
                    onToPlayhead?.();
                }}
                title="Поставить на место прослушивания"
            >
                <LocateFixed size={13} /> Сюда
            </button>
        {/if}
    </div>
    {#if editing}
        <input
            class="value field"
            bind:value={text}
            use:focusSelected
            inputmode="decimal"
            aria-label={label}
            data-own-escape
            onblur={finish}
            onkeydown={(e) => {
                if (e.key === "Enter") {
                    e.preventDefault();
                    finish();
                } else if (e.key === "Escape") {
                    e.preventDefault();
                    editing = false;
                }
            }}
        />
    {:else if onCommit}
        <button class="value" onclick={startEditing} title="Ввести время">{formatMs(valueMs)}</button>
    {:else}
        <span class="value">{formatMs(valueMs)}</span>
    {/if}
    {#if onNudge}
        <div class="steps">
            {#each STEPS_MS as delta (delta)}
                <button
                    class="step"
                    use:repeating={() => {
                        // An open field commits what was typed first, or the step would be undone when it closes.
                        finish();
                        onNudge?.(delta);
                    }}
                    aria-label="{stepLabel(delta)} с">{stepLabel(delta)}</button
                >
            {/each}
        </div>
    {/if}
</div>

<style>
    .card {
        display: flex;
        flex-direction: column;
        gap: 4px;
        padding: 10px 12px;
        border-radius: var(--radius-md);
        background: var(--bg-elev-1);
        transition: background var(--t-fast);
        min-width: 0;
    }
    .card.selected {
        background: var(--accent-soft);
    }
    .card.danger .label {
        color: var(--danger);
    }
    .head {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 8px;
        min-height: 26px;
    }
    .label {
        display: inline-flex;
        align-items: center;
        gap: 6px;
        font-size: 0.76rem;
        color: var(--fg-muted);
    }
    .here {
        border: none;
        background: none;
        padding: 3px 4px;
        gap: 4px;
        font-size: 0.74rem;
        color: var(--fg-muted);
    }
    .here:hover:not(:disabled) {
        background: none;
        color: var(--fg);
    }
    .here:disabled {
        opacity: 0.4;
    }
    .value {
        font-size: 1.3rem;
        font-weight: 600;
        font-variant-numeric: tabular-nums;
        color: var(--fg);
        text-align: left;
        justify-content: flex-start;
        padding: 0;
        border: none;
        background: none;
        line-height: 1.3;
    }
    button.value:hover {
        background: none;
        color: var(--fg-soft);
    }
    .field {
        width: 100%;
        padding: 0 6px;
        margin-left: -6px;
        border-radius: var(--radius-sm);
        background: var(--bg-elev-3);
        box-shadow: none;
    }
    .steps {
        display: grid;
        grid-template-columns: repeat(4, 1fr);
        gap: 6px;
        margin-top: 4px;
    }
    .step {
        height: 34px;
        padding: 0;
        border: none;
        border-radius: 999px;
        background: var(--bg-elev-3);
        color: var(--fg-muted);
        font-size: 0.8rem;
        font-variant-numeric: tabular-nums;
        touch-action: manipulation;
        -webkit-user-select: none;
        user-select: none;
    }
    .step:hover {
        background: var(--bg-elev-3);
        color: var(--fg);
    }
</style>
