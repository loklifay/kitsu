import type { Component } from "svelte";
import { writable } from "svelte/store";

export type MenuIcon = Component<{ size?: number }>;

export interface MenuAction {
    kind?: "item";
    label: string;
    icon?: MenuIcon;
    hint?: string;
    danger?: boolean;
    disabled?: boolean;
    checked?: boolean;
    action?: () => void;
    submenu?: MenuEntry[];
}

export type MenuEntry = MenuAction | { kind: "separator" } | { kind: "label"; label: string };

export interface DropdownOption {
    value: string;
    label: string;
    icon?: MenuIcon;
}

/** A point for a right click, or the element a dropdown hangs from. */
export type MenuAnchor = { x: number; y: number } | { rect: DOMRect; align?: "start" | "end" };

export interface OpenMenu {
    id: number;
    anchor: MenuAnchor;
    entries: MenuEntry[];
    /** The element that opened it: a second press on it closes the menu instead of reopening it. */
    owner?: Element | null;
    onClose?: () => void;
}

let seq = 1;

// Every popup on the page goes through here, so opening one always closes the one before.
function createMenu() {
    const current = writable<OpenMenu | null>(null);
    let open: OpenMenu | null = null;

    function close(): void {
        const closing = open;
        open = null;
        current.set(null);
        closing?.onClose?.();
    }

    function show(anchor: MenuAnchor, entries: MenuEntry[], owner?: Element | null, onClose?: () => void): void {
        if (open && owner && open.owner === owner) {
            close();
            return;
        }
        close();
        open = { id: seq++, anchor, entries, owner, onClose };
        current.set(open);
    }

    return {
        subscribe: current.subscribe,
        close,
        /** For a contextmenu event: the menu opens at the pointer. */
        at(e: MouseEvent, entries: MenuEntry[]): void {
            e.preventDefault();
            e.stopPropagation();
            show({ x: e.clientX, y: e.clientY }, entries);
        },
        /** For a button: the menu hangs from it and the same button toggles it. */
        from(el: Element, entries: MenuEntry[], align: "start" | "end" = "start", onClose?: () => void): void {
            show({ rect: el.getBoundingClientRect(), align }, entries, el, onClose);
        },
        isOwnedBy(el: Element | null): boolean {
            return !!el && open?.owner === el;
        },
    };
}

export const menu = createMenu();
