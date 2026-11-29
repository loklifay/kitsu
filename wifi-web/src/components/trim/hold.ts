const REPEAT_DELAY_MS = 400;
const REPEAT_START_MS = 160;
const REPEAT_FASTEST_MS = 40;
const REPEAT_ACCELERATION = 0.85;
const HOLD_MS = 500;

/**
 * A Svelte action: a press steps once; held, it steps again after a moment and then faster and faster,
 * like a key held down. The release that ends a hold is not one more step. Keyboard clicks step once.
 */
export function repeating(node: HTMLElement, step: () => void) {
    let current = step;
    let timer: ReturnType<typeof setTimeout> | null = null;
    let repeated = false;

    function stop(): void {
        if (timer) clearTimeout(timer);
        timer = null;
    }
    function tick(interval: number): void {
        current();
        repeated = true;
        timer = setTimeout(() => tick(Math.max(REPEAT_FASTEST_MS, interval * REPEAT_ACCELERATION)), interval);
    }
    function down(e: PointerEvent): void {
        if (e.button !== 0) return;
        repeated = false;
        node.setPointerCapture(e.pointerId);
        timer = setTimeout(() => tick(REPEAT_START_MS), REPEAT_DELAY_MS);
    }
    function up(): void {
        const wasPressed = timer !== null;
        stop();
        if (wasPressed && !repeated) current();
    }
    function key(e: MouseEvent): void {
        if (e.detail === 0) current();
    }
    node.addEventListener("pointerdown", down);
    node.addEventListener("pointerup", up);
    node.addEventListener("pointercancel", stop);
    node.addEventListener("click", key);
    return {
        update(next: () => void) {
            current = next;
        },
        destroy() {
            stop();
            node.removeEventListener("pointerdown", down);
            node.removeEventListener("pointerup", up);
            node.removeEventListener("pointercancel", stop);
            node.removeEventListener("click", key);
        },
    };
}

/** A Svelte action: a tap does one thing, a press held for half a second another. */
export function tapOrHold(node: HTMLElement, handlers: { tap: () => void; hold: () => void }) {
    let current = handlers;
    let timer: ReturnType<typeof setTimeout> | null = null;
    let held = false;

    function down(e: PointerEvent): void {
        if (e.button !== 0) return;
        held = false;
        node.setPointerCapture(e.pointerId);
        timer = setTimeout(() => {
            timer = null;
            held = true;
            navigator.vibrate?.(12);
            current.hold();
        }, HOLD_MS);
    }
    function up(): void {
        if (timer) {
            clearTimeout(timer);
            timer = null;
            if (!held) current.tap();
        }
    }
    function cancel(): void {
        if (timer) clearTimeout(timer);
        timer = null;
    }
    function key(e: MouseEvent): void {
        if (e.detail === 0) current.tap();
    }
    node.addEventListener("pointerdown", down);
    node.addEventListener("pointerup", up);
    node.addEventListener("pointercancel", cancel);
    node.addEventListener("click", key);
    return {
        update(next: { tap: () => void; hold: () => void }) {
            current = next;
        },
        destroy() {
            cancel();
            node.removeEventListener("pointerdown", down);
            node.removeEventListener("pointerup", up);
            node.removeEventListener("pointercancel", cancel);
            node.removeEventListener("click", key);
        },
    };
}
