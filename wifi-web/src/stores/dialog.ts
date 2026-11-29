import { writable } from "svelte/store";

export type DialogTone = "primary" | "danger" | "plain";

export interface DialogAction {
    id: string;
    label: string;
    tone?: DialogTone;
}

export interface DialogRequest {
    title: string;
    message?: string;
    details?: string[];
    input?: { value: string; placeholder?: string };
    actions: DialogAction[];
}

export interface DialogAnswer {
    /** null when the dialog was dismissed rather than answered. */
    action: string | null;
    value: string;
}

export interface OpenDialog extends DialogRequest {
    resolve: (answer: DialogAnswer) => void;
}

// One dialog at a time: a second request waits behind the first instead of stacking over it.
function createDialog() {
    const current = writable<OpenDialog | null>(null);
    const waiting: OpenDialog[] = [];
    let showing = false;

    function next(): void {
        const request = waiting.shift() ?? null;
        showing = request !== null;
        current.set(request);
    }

    function open(request: DialogRequest): Promise<DialogAnswer> {
        return new Promise((resolve) => {
            waiting.push({ ...request, resolve });
            if (!showing) next();
        });
    }

    function answer(dialog: OpenDialog, action: string | null, value: string): void {
        dialog.resolve({ action, value });
        next();
    }

    async function confirm(title: string, message: string, okLabel: string, danger = false): Promise<boolean> {
        const res = await open({
            title,
            message,
            actions: [
                { id: "cancel", label: "Отмена", tone: "plain" },
                { id: "ok", label: okLabel, tone: danger ? "danger" : "primary" },
            ],
        });
        return res.action === "ok";
    }

    async function prompt(title: string, value: string, okLabel: string, placeholder = ""): Promise<string | null> {
        const res = await open({
            title,
            input: { value, placeholder },
            actions: [
                { id: "cancel", label: "Отмена", tone: "plain" },
                { id: "ok", label: okLabel, tone: "primary" },
            ],
        });
        const text = res.value.trim();
        return res.action === "ok" && text ? text : null;
    }

    return { subscribe: current.subscribe, open, answer, confirm, prompt };
}

export const dialog = createDialog();
