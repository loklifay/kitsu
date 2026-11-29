/**
 * Undo and redo over settled states. [record] is called when an edit is finished (a drag let go, a
 * run of steps gone quiet), so one gesture is one step back, not a hundred.
 */
export class History<T> {
    private past: T[] = [];
    private future: T[] = [];
    private settled: T;

    constructor(
        initial: T,
        private readonly same: (a: T, b: T) => boolean,
        private readonly limit = 100,
    ) {
        this.settled = initial;
    }

    reset(state: T): void {
        this.past = [];
        this.future = [];
        this.settled = state;
    }

    /** Takes [state] as the new settled one; returns false when nothing changed. */
    record(state: T): boolean {
        if (this.same(state, this.settled)) return false;
        this.past.push(this.settled);
        if (this.past.length > this.limit) this.past.shift();
        this.future = [];
        this.settled = state;
        return true;
    }

    undo(): T | null {
        const previous = this.past.pop();
        if (previous === undefined) return null;
        this.future.push(this.settled);
        this.settled = previous;
        return previous;
    }

    redo(): T | null {
        const next = this.future.pop();
        if (next === undefined) return null;
        this.past.push(this.settled);
        this.settled = next;
        return next;
    }

    get canUndo(): boolean {
        return this.past.length > 0;
    }

    get canRedo(): boolean {
        return this.future.length > 0;
    }
}
