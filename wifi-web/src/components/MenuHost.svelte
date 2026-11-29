<script lang="ts">
    import { menu } from "../stores/menu";
    import MenuPanel from "./MenuPanel.svelte";

    $effect(() => {
        if (!$menu) return;
        const owner = $menu.owner ?? null;
        const onDown = (e: PointerEvent) => {
            const target = e.target as Element | null;
            if (target?.closest(".menu")) return;
            // The trigger's own click toggles the menu; closing it here first would reopen it.
            if (owner && target && owner.contains(target)) return;
            menu.close();
        };
        // Marked as handled, so the page's own Escape (leaving the selection) does not fire as well.
        const onKey = (e: KeyboardEvent) => {
            if (e.key !== "Escape") return;
            e.preventDefault();
            menu.close();
        };
        const onScroll = (e: Event) => {
            if (!(e.target as Element | null)?.closest?.(".menu")) menu.close();
        };
        const onBlur = () => menu.close();
        document.addEventListener("pointerdown", onDown, true);
        document.addEventListener("keydown", onKey);
        document.addEventListener("scroll", onScroll, true);
        window.addEventListener("resize", onBlur);
        window.addEventListener("blur", onBlur);
        return () => {
            document.removeEventListener("pointerdown", onDown, true);
            document.removeEventListener("keydown", onKey);
            document.removeEventListener("scroll", onScroll, true);
            window.removeEventListener("resize", onBlur);
            window.removeEventListener("blur", onBlur);
        };
    });
</script>

{#if $menu}
    {#key $menu.id}
        <MenuPanel entries={$menu.entries} anchor={$menu.anchor} onPick={menu.close} onBack={menu.close} />
    {/key}
{/if}
