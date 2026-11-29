// Tracks dragged inside the page travel under their own type, so they are never taken for files to upload.

const TRACKS_TYPE = "application/x-kitsu-tracks";

export interface DraggedTracks {
    trackIds: number[];
    /** Set when the rows came from a playlist view: the entries a reorder moves. */
    entryIds: number[];
}

export type DropTarget = { kind: "folder"; id: number } | { kind: "playlist"; id: number };

export function startTrackDrag(e: DragEvent, payload: DraggedTracks): void {
    if (!e.dataTransfer) return;
    e.dataTransfer.effectAllowed = "copyMove";
    e.dataTransfer.setData(TRACKS_TYPE, JSON.stringify(payload));
    const count = payload.trackIds.length;
    const ghost = document.createElement("div");
    ghost.className = "drag-ghost";
    ghost.textContent = count === 1 ? "1 трек" : `Треков: ${count}`;
    document.body.appendChild(ghost);
    e.dataTransfer.setDragImage(ghost, 14, 14);
    setTimeout(() => ghost.remove(), 0);
}

/** Readable during dragover, when the data itself is not. */
export function carriesTracks(e: DragEvent): boolean {
    return e.dataTransfer?.types.includes(TRACKS_TYPE) ?? false;
}

export function carriesFiles(e: DragEvent): boolean {
    return e.dataTransfer?.types.includes("Files") ?? false;
}

export function droppedTracks(e: DragEvent): DraggedTracks | null {
    const raw = e.dataTransfer?.getData(TRACKS_TYPE);
    if (!raw) return null;
    try {
        const value = JSON.parse(raw) as DraggedTracks;
        return Array.isArray(value.trackIds) ? value : null;
    } catch {
        return null;
    }
}
