<script lang="ts">
    import {
        Folder as FolderIcon, LibraryBig, ChevronRight, FolderPlus, ListMusic, Sparkles, Pin, MicVocal, Search,
    } from "@lucide/svelte";
    import type { Artist, Folder, Playlist } from "../lib/types";
    import { ARTISTS_EXPANDED_KEY, PLAYLISTS_EXPANDED_KEY, readPref, writePref } from "../lib/prefs";
    import { carriesTracks, droppedTracks, type DraggedTracks, type DropTarget } from "../lib/drag";

    let {
        folders,
        playlists,
        artists,
        current,
        currentPlaylist,
        currentArtist,
        total,
        onSelect,
        onSelectPlaylist,
        onSelectArtist,
        onArtistMenu,
        onNewFolder,
        onNewPlaylist,
        onMenu,
        onPlaylistMenu,
        onDropTracks,
    }: {
        folders: Folder[];
        playlists: Playlist[];
        artists: Artist[];
        current: number | null;
        currentPlaylist: number | null;
        currentArtist: string | null;
        total: number;
        onSelect: (id: number | null) => void;
        onSelectPlaylist: (id: number) => void;
        onSelectArtist: (name: string) => void;
        onArtistMenu: (artist: Artist, e: MouseEvent) => void;
        onNewFolder?: (parentId: number | null) => void;
        onNewPlaylist?: () => void;
        onMenu: (folder: Folder, e: MouseEvent) => void;
        onPlaylistMenu: (playlist: Playlist, e: MouseEvent) => void;
        /** Absent without full access: nothing then accepts a drop. */
        onDropTracks?: (target: DropTarget, tracks: DraggedTracks) => void;
    } = $props();

    let dropKey = $state<string | null>(null);
    const keyOf = (t: DropTarget): string => `${t.kind}:${t.id}`;

    function over(target: DropTarget, e: DragEvent): void {
        if (!onDropTracks || !carriesTracks(e)) return;
        e.preventDefault();
        if (e.dataTransfer) e.dataTransfer.dropEffect = target.kind === "folder" ? "move" : "copy";
        dropKey = keyOf(target);
    }
    function leave(target: DropTarget): void {
        if (dropKey === keyOf(target)) dropKey = null;
    }
    function drop(target: DropTarget, e: DragEvent): void {
        dropKey = null;
        const payload = droppedTracks(e);
        if (!onDropTracks || !payload) return;
        e.preventDefault();
        onDropTracks(target, payload);
    }

    const ROOT = "__root__";

    const childrenOf = $derived.by(() => {
        const paths = new Set(folders.map((f) => f.path));
        const m = new Map<string, Folder[]>();
        for (const f of folders) {
            const parent = f.parentPath && paths.has(f.parentPath) ? f.parentPath : ROOT;
            const arr = m.get(parent);
            if (arr) arr.push(f);
            else m.set(parent, [f]);
        }
        for (const arr of m.values()) arr.sort((a, b) => a.name.localeCompare(b.name));
        return m;
    });

    let expanded = $state<Set<string>>(new Set());

    interface Row {
        folder: Folder;
        depth: number;
        hasKids: boolean;
    }
    const rows = $derived.by(() => {
        const out: Row[] = [];
        const walk = (parent: string, depth: number) => {
            for (const f of childrenOf.get(parent) ?? []) {
                const kids = childrenOf.get(f.path);
                out.push({ folder: f, depth, hasKids: !!kids && kids.length > 0 });
                if (kids && expanded.has(f.path)) walk(f.path, depth + 1);
            }
        };
        walk(ROOT, 0);
        return out;
    });

    let playlistsOpen = $state(readPref(PLAYLISTS_EXPANDED_KEY, false));
    let artistsOpen = $state(readPref(ARTISTS_EXPANDED_KEY, false));
    function togglePlaylists(): void {
        playlistsOpen = !playlistsOpen;
        writePref(PLAYLISTS_EXPANDED_KEY, playlistsOpen);
    }
    function toggleArtists(): void {
        artistsOpen = !artistsOpen;
        writePref(ARTISTS_EXPANDED_KEY, artistsOpen);
    }

    let artistQuery = $state("");
    const shownArtists = $derived.by(() => {
        const q = artistQuery.trim().toLowerCase();
        return q ? artists.filter((a) => a.name.toLowerCase().includes(q)) : artists;
    });

    function toggleExpand(path: string): void {
        const next = new Set(expanded);
        if (next.has(path)) next.delete(path);
        else next.add(path);
        expanded = next;
    }
</script>

<aside class="sidebar">
    <div class="head">
        <span>Папки</span>
        {#if onNewFolder}
            <button class="add" onclick={() => onNewFolder?.(current)} title="Новая папка" aria-label="Новая папка">
                <FolderPlus size={15} />
            </button>
        {/if}
    </div>
    <div class="list">
        <button
            class="item"
            class:active={current === null && currentPlaylist === null && currentArtist === null}
            onclick={() => onSelect(null)}
        >
            <LibraryBig size={15} />
            <span class="nm">Все треки</span>
            <span class="c">{total}</span>
        </button>
        {#each rows as r (r.folder.id)}
            <div
                class="item"
                class:active={current === r.folder.id}
                class:drop={dropKey === `folder:${r.folder.id}`}
                style="padding-left:{8 + r.depth * 15}px"
                role="presentation"
                oncontextmenu={(e) => onMenu(r.folder, e)}
                ondragover={(e) => over({ kind: "folder", id: r.folder.id }, e)}
                ondragleave={() => leave({ kind: "folder", id: r.folder.id })}
                ondrop={(e) => drop({ kind: "folder", id: r.folder.id }, e)}
            >
                {#if r.hasKids}
                    <button
                        class="chev"
                        class:open={expanded.has(r.folder.path)}
                        onclick={() => toggleExpand(r.folder.path)}
                        aria-label="Развернуть"
                    >
                        <ChevronRight size={13} />
                    </button>
                {:else}
                    <span class="chev-spacer"></span>
                {/if}
                <button class="pick" onclick={() => onSelect(r.folder.id)}>
                    <FolderIcon size={15} />
                    <span class="nm">{r.folder.name}</span>
                    <span class="c">{r.folder.trackCount}</span>
                </button>
            </div>
        {/each}

        <!-- A drag held over the closed section opens it, so a playlist stays a drop target. -->
        <div
            class="head section"
            role="presentation"
            ondragover={(e) => {
                if (!playlistsOpen && onDropTracks && carriesTracks(e)) togglePlaylists();
            }}
        >
            <button class="toggle" onclick={togglePlaylists} aria-expanded={playlistsOpen}>
                <ChevronRight size={13} class={playlistsOpen ? "turned" : ""} />
                <span>Плейлисты</span>
                <span class="c">{playlists.length}</span>
            </button>
            {#if onNewPlaylist}
                <button class="add" onclick={() => onNewPlaylist?.()} title="Новый плейлист" aria-label="Новый плейлист">
                    <ListMusic size={15} />
                </button>
            {/if}
        </div>
        {#if playlistsOpen}
            {#each playlists as p (p.id)}
                <button
                    class="item"
                    class:active={currentPlaylist === p.id}
                    class:drop={dropKey === `playlist:${p.id}`}
                    onclick={() => onSelectPlaylist(p.id)}
                    oncontextmenu={(e) => onPlaylistMenu(p, e)}
                    ondragover={(e) => !p.smart && over({ kind: "playlist", id: p.id }, e)}
                    ondragleave={() => leave({ kind: "playlist", id: p.id })}
                    ondrop={(e) => !p.smart && drop({ kind: "playlist", id: p.id }, e)}
                >
                    {#if p.smart}<Sparkles size={15} />{:else}<ListMusic size={15} />{/if}
                    <span class="nm">{p.name}</span>
                    {#if p.pinned}<Pin size={11} class="pin" />{/if}
                    <span class="c">{p.entries.length}</span>
                </button>
            {:else}
                <div class="empty">Плейлистов пока нет</div>
            {/each}
        {/if}

        {#if artists.length > 0}
            <div class="head section">
                <button class="toggle" onclick={toggleArtists} aria-expanded={artistsOpen}>
                    <ChevronRight size={13} class={artistsOpen ? "turned" : ""} />
                    <span>Исполнители</span>
                    <span class="c">{artists.length}</span>
                </button>
            </div>
            {#if artistsOpen}
                <div class="find">
                    <Search size={13} />
                    <input
                        bind:value={artistQuery}
                        placeholder="Найти исполнителя"
                        aria-label="Найти исполнителя"
                        onkeydown={(e) => {
                            if (e.key === "Escape" && artistQuery) {
                                e.stopPropagation();
                                artistQuery = "";
                            }
                        }}
                    />
                </div>
                {#each shownArtists as a (a.name)}
                    <button
                        class="item"
                        class:active={currentArtist === a.name}
                        onclick={() => onSelectArtist(a.name)}
                        oncontextmenu={(e) => onArtistMenu(a, e)}
                    >
                        <MicVocal size={15} />
                        <span class="nm">{a.name}</span>
                        <span class="c">{a.count}</span>
                    </button>
                {:else}
                    <div class="empty">Никого не нашлось</div>
                {/each}
            {/if}
        {/if}
    </div>
</aside>

<style>
    .sidebar {
        width: 240px;
        flex: 0 0 auto;
        display: flex;
        flex-direction: column;
        gap: 6px;
        min-height: 0;
    }
    .head {
        display: flex;
        align-items: center;
        justify-content: space-between;
        font-size: 0.68rem;
        text-transform: uppercase;
        letter-spacing: 0.09em;
        color: var(--fg-muted);
        padding: 0 6px 0 10px;
        font-weight: 600;
    }
    .head.section {
        margin-top: 14px;
        padding-bottom: 4px;
    }
    .toggle {
        flex: 1;
        justify-content: flex-start;
        gap: 6px;
        border: none;
        background: none;
        padding: 0;
        margin-left: -4px;
        color: inherit;
        font: inherit;
        letter-spacing: inherit;
        text-transform: inherit;
        transition: color var(--t-fast);
    }
    .toggle:hover {
        color: var(--fg);
        background: none;
    }
    .toggle .c {
        margin-left: 2px;
        text-transform: none;
        letter-spacing: 0;
    }
    .find {
        display: flex;
        align-items: center;
        gap: 7px;
        margin: 2px 8px 4px 12px;
        color: var(--fg-dim);
        border-bottom: 1px solid var(--border);
        transition: border-color var(--t-fast), color var(--t-fast);
    }
    .find:focus-within {
        color: var(--fg);
        border-color: var(--fg-muted);
    }
    .find input {
        border: none;
        background: none;
        padding: 6px 0;
        font-size: 0.8rem;
    }
    .find input:focus {
        box-shadow: none;
        background: none;
    }
    .head :global(svg) {
        transition: transform var(--t-fast);
    }
    .head :global(.turned) {
        transform: rotate(90deg);
    }
    .empty {
        padding: 6px 10px 6px 33px;
        font-size: 0.78rem;
        color: var(--fg-dim);
    }
    .item :global(.pin) {
        color: var(--fg-dim);
        flex: 0 0 auto;
    }
    .add {
        width: 26px;
        height: 26px;
        padding: 0;
        border: none;
        background: transparent;
        color: var(--fg-muted);
    }
    .add:hover {
        background: none;
        color: var(--fg);
    }
    .list {
        display: flex;
        flex-direction: column;
        gap: 1px;
        overflow-y: auto;
        padding-right: 2px;
        min-height: 0;
    }
    .item {
        display: flex;
        align-items: center;
        gap: 3px;
        width: 100%;
        border: none;
        border-radius: var(--radius-sm);
        color: var(--fg-soft);
    }
    button.item {
        gap: 9px;
        justify-content: flex-start;
        padding: 7px 8px 7px 33px;
        font-size: 0.84rem;
        text-align: left;
    }
    .item.active {
        background: var(--accent-soft);
        color: var(--fg);
    }
    .item:hover {
        background: var(--accent-hover);
    }
    .item.drop {
        background: var(--fg);
        color: var(--bg);
    }
    .item.drop .c,
    .item.drop :global(svg) {
        color: inherit;
    }
    .chev,
    .chev-spacer {
        width: 20px;
        height: 30px;
        flex: 0 0 auto;
    }
    .chev {
        display: grid;
        place-items: center;
        padding: 0;
        border: none;
        background: transparent;
        color: var(--fg-dim);
    }
    .chev :global(svg) {
        transition: transform var(--t-fast);
    }
    .chev.open :global(svg) {
        transform: rotate(90deg);
    }
    .pick {
        display: flex;
        align-items: center;
        gap: 9px;
        flex: 1;
        min-width: 0;
        padding: 7px 8px 7px 2px;
        border: none;
        background: transparent;
        color: inherit;
        font-size: 0.84rem;
        text-align: left;
    }
    .nm {
        flex: 1;
        min-width: 0;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }
    .c {
        font-size: 0.72rem;
        line-height: 1;
        color: var(--fg-dim);
        font-variant-numeric: tabular-nums;
        flex: 0 0 auto;
    }
</style>
