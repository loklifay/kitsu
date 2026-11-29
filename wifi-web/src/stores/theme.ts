import { writable } from "svelte/store";

export type ThemeMode = "dark" | "light";

const STORAGE_KEY = "kitsu-wifi-theme";

function read(): ThemeMode {
    try {
        const v = localStorage.getItem(STORAGE_KEY);
        if (v === "light" || v === "dark") return v;
    } catch {
        /* private mode */
    }
    return "dark";
}

function apply(mode: ThemeMode): void {
    document.documentElement.dataset.theme = mode;
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.setAttribute("content", mode === "dark" ? "#000000" : "#fbfbfc");
}

/**
 * The new theme is drawn under a snapshot of the old one, cut away as a circle growing from [origin].
 * The radius is a percentage of the snapshot, so it reaches the far corner whatever the window size;
 * 145% covers it from any point.
 */
function reveal(change: () => void, origin?: { x: number; y: number }): void {
    const calm = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    if (!origin || calm || !("startViewTransition" in document)) {
        change();
        return;
    }
    const { x, y } = origin;
    document.startViewTransition(change).ready.then(() => {
        document.documentElement.animate(
            { clipPath: [`circle(0% at ${x}px ${y}px)`, `circle(145% at ${x}px ${y}px)`] },
            {
                // Near-linear with a soft stop: a front-loaded curve leaves the circle crawling to the corner.
                duration: 420,
                easing: "cubic-bezier(0.3, 0.1, 0.2, 1)",
                pseudoElement: "::view-transition-new(root)",
            },
        );
    });
}

function createTheme() {
    let current = read();
    const { subscribe, set } = writable<ThemeMode>(current);

    return {
        subscribe,
        init: (): void => apply(current),
        /** [origin] is where the click was: the new theme spreads from there as a circle. */
        toggle: (origin?: { x: number; y: number }): void => {
            current = current === "dark" ? "light" : "dark";
            const next = current;
            reveal(() => {
                apply(next);
                set(next);
            }, origin);
            try {
                localStorage.setItem(STORAGE_KEY, next);
            } catch {
                /* private mode */
            }
        },
    };
}

export const theme = createTheme();
