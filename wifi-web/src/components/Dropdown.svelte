<script lang="ts">
    import { ChevronDown } from "@lucide/svelte";
    import { menu, type DropdownOption, type MenuIcon } from "../stores/menu";

    let {
        value,
        options,
        onChange,
        triggerLabel,
        icon,
        align = "end",
    }: {
        value: string;
        options: DropdownOption[];
        onChange: (v: string) => void;
        triggerLabel?: string;
        icon?: MenuIcon;
        align?: "start" | "end";
    } = $props();

    let trigger = $state<HTMLElement | null>(null);
    let open = $state(false);

    const selected = $derived(options.find((o) => o.value === value));
    const label = $derived(triggerLabel ?? selected?.label ?? "");
    const TriggerIcon = $derived(icon ?? selected?.icon);

    function toggle(): void {
        if (!trigger) return;
        open = !menu.isOwnedBy(trigger);
        menu.from(
            trigger,
            options.map((o) => ({
                label: o.label,
                icon: o.icon,
                checked: o.value === value,
                action: () => onChange(o.value),
            })),
            align,
            () => (open = false),
        );
    }
</script>

<button
    class="trigger"
    class:open
    class:compact={!!TriggerIcon}
    bind:this={trigger}
    onclick={toggle}
    aria-haspopup="menu"
    aria-expanded={open}
    title={label}
>
    {#if TriggerIcon}<TriggerIcon size={15} />{/if}
    <span class="cur">{label}</span>
    <ChevronDown size={14} class="chev" />
</button>

<style>
    .trigger {
        gap: 7px;
        border: none;
        background: transparent;
        color: var(--fg-soft);
        padding: 8px 10px;
        border-radius: var(--radius-sm);
        font-size: 0.82rem;
        flex: 0 0 auto;
        transition: color var(--t-fast);
    }
    .trigger:hover,
    .trigger.open {
        background: transparent;
        color: var(--fg);
    }
    .trigger :global(.chev) {
        color: var(--fg-dim);
        transition: transform var(--t-fast);
    }
    .trigger.open :global(.chev) {
        transform: rotate(180deg);
    }
    @media (max-width: 620px) {
        .trigger {
            padding: 8px;
        }
        .trigger.compact .cur {
            display: none;
        }
    }
</style>
