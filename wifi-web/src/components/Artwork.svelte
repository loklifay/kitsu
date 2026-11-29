<script lang="ts">
    import { Music } from "@lucide/svelte";

    let {
        id,
        hasArt,
        size = 44,
        radius = 8,
    }: { id: number; hasArt: boolean; size?: number; radius?: number } = $props();

    let failed = $state(false);

    // Reset the error flag when the row is recycled for another track.
    $effect(() => {
        void id;
        failed = false;
    });
</script>

<div class="art" style="--s:{size}px;--r:{radius}px">
    {#if hasArt && !failed}
        <img
            src={`/api/artwork/${id}?s=${Math.round(size * 2)}`}
            alt=""
            loading="lazy"
            decoding="async"
            onerror={() => (failed = true)}
        />
    {:else}
        <Music size={Math.round(size * 0.42)} />
    {/if}
</div>

<style>
    .art {
        width: var(--s);
        height: var(--s);
        border-radius: var(--r);
        background: var(--bg-elev-3);
        color: var(--fg-dim);
        display: grid;
        place-items: center;
        overflow: hidden;
        flex: 0 0 auto;
    }
    .art img {
        width: 100%;
        height: 100%;
        object-fit: cover;
        display: block;
    }
</style>
