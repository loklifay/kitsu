<script lang="ts">
    import { slide } from "svelte/transition";
    import { Upload, CircleCheck, TriangleAlert, FolderInput, LoaderCircle, ChevronDown, X } from "@lucide/svelte";
    import { UPLOAD_ACCEPT, uploads } from "../stores/uploads";
    import { formatBytes } from "../lib/format";
    import type { Folder } from "../lib/types";

    let { folder = null, showDrop = true }: { folder?: Folder | null; showDrop?: boolean } = $props();

    let dragOver = $state(false);
    let listOpen = $state(false);
    let fileInput = $state<HTMLInputElement | null>(null);

    function onDrop(e: DragEvent): void {
        e.preventDefault();
        dragOver = false;
        void uploads.start(e.dataTransfer?.files ?? null, folder?.id ?? null);
    }
</script>

{#if showDrop}
<div
    class="drop"
    class:over={dragOver}
    role="button"
    tabindex="0"
    ondragover={(e) => {
        e.preventDefault();
        dragOver = true;
    }}
    ondragleave={() => (dragOver = false)}
    ondrop={onDrop}
    onclick={() => fileInput?.click()}
    onkeydown={(e) => (e.key === "Enter" || e.key === " ") && fileInput?.click()}
>
    <input
        bind:this={fileInput}
        type="file"
        accept={UPLOAD_ACCEPT}
        multiple
        hidden
        onchange={(e) => uploads.start((e.currentTarget as HTMLInputElement).files, folder?.id ?? null)}
    />
    <Upload size={20} />
    <div class="text">
        <strong class="for-mouse">Перетащите файлы сюда</strong>
        <span class="for-mouse">или нажмите для выбора</span>
        <strong class="for-touch">Загрузить музыку</strong>
        <span class="for-touch">Нажмите, чтобы выбрать файлы</span>
    </div>
    {#if folder}
        <div class="target"><FolderInput size={14} /> {folder.name}</div>
    {/if}
</div>
{/if}

{#if $uploads.items.length > 0}
    {@const u = $uploads}
    <div class="batch" class:failed={!u.active && u.failed > 0}>
        <button class="head" onclick={() => (listOpen = !listOpen)} aria-expanded={listOpen}>
            <span class="state">
                {#if u.active}<LoaderCircle size={16} class="spin" />{:else if u.failed > 0}<TriangleAlert
                        size={16}
                    />{:else}<CircleCheck size={16} class="ok" />{/if}
            </span>
            <span class="head-text">
                <strong>
                    {#if u.active}Загрузка {Math.min(u.finished + 1, u.total)} из {u.total}{:else if u.failed > 0}Ошибок: {u.failed} из {u.total}{:else}Загружено: {u.total}{/if}
                </strong>
                <span class="cur">{u.current?.name ?? (u.active ? "Проверка…" : "")}</span>
            </span>
            <span class="pct">{Math.round(u.overall * 100)}%</span>
            <ChevronDown size={16} class="chev {listOpen ? 'open' : ''}" />
        </button>
        {#if u.current}
            <div class="bar thin"><div class="fill" style="width:{u.current.progress * 100}%"></div></div>
        {/if}
        <div class="bar"><div class="fill" style="width:{u.overall * 100}%"></div></div>
        {#if listOpen}
            <ul class="queue" transition:slide={{ duration: 160 }}>
                {#each u.items as it, i (i)}
                    <li class={it.status}>
                        <span class="qname">{it.name}</span>
                        {#if it.status === "done"}
                            <CircleCheck size={14} class="ok" />
                        {:else if it.status === "error"}
                            {#if it.error}<span class="tag">{it.error}</span>{/if}
                            <TriangleAlert size={14} />
                        {:else if it.status === "skipped"}
                            <span class="tag">дубликат</span>
                        {:else if it.status === "uploading"}
                            <span class="qpct">{Math.round(it.progress * 100)}%</span>
                        {:else}
                            <span class="qpct">{formatBytes(it.size)}</span>
                        {/if}
                    </li>
                {/each}
            </ul>
        {/if}
        {#if !u.active}
            <button class="dismiss" onclick={() => uploads.dismiss()} aria-label="Скрыть"><X size={14} /></button>
        {/if}
    </div>
{/if}

<style>
    .drop {
        display: flex;
        align-items: center;
        gap: 14px;
        padding: 15px 18px;
        border: 1.5px dashed var(--border-strong);
        border-radius: var(--radius-md);
        background: var(--bg-elev-1);
        color: var(--fg-muted);
        cursor: pointer;
        transition:
            border-color var(--t-fast),
            background var(--t-fast),
            color var(--t-fast);
    }
    .drop:hover,
    .drop.over {
        border-color: var(--fg);
        color: var(--fg);
        background: var(--accent-hover);
    }
    .drop.over {
        border-style: solid;
    }
    .text {
        display: flex;
        flex-direction: column;
        line-height: 1.3;
        flex: 1;
    }
    .for-touch {
        display: none;
    }
    @media (hover: none) {
        .for-mouse {
            display: none;
        }
        .for-touch {
            display: inline;
        }
        .drop {
            padding: 12px 14px;
            border-style: solid;
            border-color: transparent;
        }
    }
    .text strong {
        color: var(--fg);
        font-weight: 600;
        font-size: 0.88rem;
    }
    .text span {
        font-size: 0.76rem;
    }
    .target {
        display: inline-flex;
        align-items: center;
        gap: 6px;
        font-size: 0.75rem;
        padding: 4px 9px;
        border-radius: 999px;
        background: var(--bg-elev-3);
        color: var(--fg-soft);
        white-space: nowrap;
    }
    .batch {
        position: relative;
        display: flex;
        flex-direction: column;
        gap: 6px;
        margin-top: 10px;
        padding: 10px 12px 12px;
        border-radius: var(--radius-md);
        background: var(--bg-elev-1);
    }
    .head {
        display: flex;
        align-items: center;
        gap: 10px;
        width: 100%;
        padding: 0 26px 0 0;
        border: none;
        background: transparent;
        text-align: left;
        justify-content: flex-start;
    }
    .head:hover {
        background: transparent;
    }
    .state {
        display: grid;
        place-items: center;
        color: var(--fg-muted);
        flex: 0 0 auto;
    }
    .batch.failed .state {
        color: var(--danger);
    }
    .head-text {
        flex: 1;
        min-width: 0;
        display: flex;
        flex-direction: column;
        line-height: 1.25;
    }
    .head-text strong {
        font-size: 0.84rem;
        font-weight: 600;
    }
    .cur {
        font-size: 0.74rem;
        color: var(--fg-muted);
        white-space: nowrap;
        overflow: hidden;
        text-overflow: ellipsis;
    }
    .pct,
    .qpct {
        font-size: 0.74rem;
        color: var(--fg-muted);
        font-variant-numeric: tabular-nums;
        flex: 0 0 auto;
    }
    .head :global(.chev) {
        color: var(--fg-dim);
        transition: transform var(--t-fast);
        flex: 0 0 auto;
    }
    .head :global(.chev.open) {
        transform: rotate(180deg);
    }
    .bar {
        height: 4px;
        border-radius: 2px;
        background: var(--bg-elev-3);
        overflow: hidden;
    }
    .bar.thin {
        height: 2px;
        opacity: 0.7;
    }
    .fill {
        height: 100%;
        background: var(--fg);
        transition: width 0.15s ease;
    }
    .queue {
        list-style: none;
        margin: 4px 0 0;
        padding: 0;
        display: flex;
        flex-direction: column;
        gap: 2px;
        max-height: 240px;
        overflow-y: auto;
    }
    .queue li {
        display: flex;
        align-items: center;
        gap: 10px;
        padding: 3px 2px;
        font-size: 0.78rem;
    }
    .qname {
        flex: 1;
        min-width: 0;
        white-space: nowrap;
        overflow: hidden;
        text-overflow: ellipsis;
        color: var(--fg-soft);
    }
    .queue li.error .qname {
        color: var(--danger);
    }
    .queue li.skipped .qname,
    .queue li.queued .qname {
        color: var(--fg-muted);
    }
    .tag {
        font-size: 0.68rem;
        color: var(--fg-dim);
    }
    .batch :global(.ok) {
        color: var(--ok);
    }
    .dismiss {
        position: absolute;
        top: 8px;
        right: 8px;
        width: 26px;
        height: 26px;
        padding: 0;
        border: none;
        border-radius: 50%;
        color: var(--fg-muted);
    }
</style>
