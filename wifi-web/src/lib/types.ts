/** One page of `/api/tracks`: the total comes with the first, the cursor of the next with each. */
export interface TrackPage {
    items: Track[];
    total: number | null;
    nextKey: string | null;
    nextId: number | null;
}

export interface Track {
    id: number;
    title: string;
    artist: string;
    /** Everyone the credit names, main artist first: "A feat. B" counts for A and for B. */
    artists: string[];
    album: string | null;
    genre: string | null;
    year: number | null;
    durationMs: number;
    sizeBytes: number;
    format: string;
    bitrate: number | null;
    folderId: number | null;
    favorite: boolean;
    hasArt: boolean;
    hidden: boolean;
    /** Out of "all tracks" only; folders and playlists still list it. */
    libraryHidden: boolean;
    /** Moves when the file is rewritten in place, as a trim does: the stream URL carries it. */
    modifiedMs: number;
    /** Set on a row shown from a playlist: the entry it stands for, as one track may stand there twice. */
    entryId?: number;
    /**
     * Set on a track a cue sheet cuts out of a disc image: its stream is the whole image, played from
     * [startMs] to [endMs] (null: to the end). Its file is shared, so nothing trims, moves or deletes it;
     * its tags are edited in the sheet.
     */
    cue?: { number: number; startMs: number; endMs: number | null } | null;
}

/** Whether every track is its own file, which the file actions need. */
export const ownFiles = (tracks: Track[]): boolean => tracks.every((t) => !t.cue);

export interface Folder {
    id: number;
    name: string;
    path: string;
    parentPath: string | null;
    trackCount: number;
    /** Every track in it is hidden; an empty folder is not, it is still an upload target. */
    hiddenOnly: boolean;
}

/** Built on the page from the track list: the server has no artist call, and the list already holds every track. */
export interface Artist {
    name: string;
    count: number;
}

export interface Playlist {
    id: number;
    name: string;
    smart: boolean;
    pinned: boolean;
    /** In playlist order, hidden tracks included; one track may appear more than once. */
    entries: { id: number; trackId: number }[];
}

export interface NetworkAddress {
    ip: string;
    type: string;
}

export interface ServerStatus {
    running: boolean;
    version: string;
    deviceName: string;
    fullAccess: boolean;
    pinProtected: boolean;
    /** Whole-folder renames and deletes; the server allows them only with full access and a PIN. */
    folderEdits: boolean;
    authed: boolean;
    allFilesAccess: boolean;
    port: number;
    addresses: NetworkAddress[];
    startedAtMs: number;
    downloads: number;
    uploads: number;
    plays: number;
    bytesServed: number;
    trackCount: number;
    /** Files an interrupted write damaged, whose restore waits for consent on the phone. */
    damagedFiles: number;
    csrf: string;
}

