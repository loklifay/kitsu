<script lang="ts">
    import { APP_ICON } from "../lib/icon";
    let { size = 28 }: { size?: number } = $props();
</script>

<img class="app-icon" src={APP_ICON} alt="Kitsu" style="--s:{size}px" />

<style>
    .app-icon {
        width: var(--s);
        height: var(--s);
        border-radius: 8px;
        display: block;
        flex: 0 0 auto;
        object-fit: contain;
    }
</style>
