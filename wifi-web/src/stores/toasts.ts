import { writable } from "svelte/store";

export type ToastKind = "info" | "success" | "error";

export interface Toast {
    id: number;
    kind: ToastKind;
    message: string;
}

let seq = 1;

function createToasts() {
    const { subscribe, update } = writable<Toast[]>([]);

    function dismiss(id: number): void {
        update((list) => list.filter((t) => t.id !== id));
    }

    function push(kind: ToastKind, message: string, ttl: number): number {
        const id = seq++;
        update((list) => [...list, { id, kind, message }]);
        setTimeout(() => dismiss(id), ttl);
        return id;
    }

    return {
        subscribe,
        info: (m: string): number => push("info", m, 3500),
        success: (m: string): number => push("success", m, 3500),
        error: (m: string): number => push("error", m, 5500),
        dismiss,
    };
}

export const toasts = createToasts();
