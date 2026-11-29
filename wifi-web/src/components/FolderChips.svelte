<script lang="ts">
    import { Folder as FolderIcon, LibraryBig, ListMusic, Sparkles, MicVocal, ChevronRight, Search } from "@lucide/svelte";
    import type { Artist, Folder, Playlist } from "../lib/types";
    import { ARTISTS_EXPANDED_KEY, PLAYLISTS_EXPANDED_KEY, readPref, writePref } from "../lib/prefs";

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
        onMenu,
        onPlaylistMenu,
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
        onMenu: (folder: Folder, e: MouseEvent) => void;
        onPlaylistMenu: (playlist: Playlist, e: MouseEvent) => void;
    } = $props();

    const allActive = $derived(current === null && currentPlaylist === null && currentArtist === null);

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
</script>

<div class="chips" role="tablist" aria-label="Папки">
    <button class="chip" class:active={allActive} role="tab" aria-selected={allActive} onclick={() => onSelect(null)}>
        <LibraryBig size={14} />
        Все
        <span class="c">{total}</span>
    </button>
    {#each folders as f (f.id)}
        <button
            class="chip"
            class:active={current === f.id}
            role="tab"
            aria-selected={current === f.id}
            onclick={() => onSelect(f.id)}
            oncontextmenu={(e) => onMenu(f, e)}
        >
            <FolderIcon size={14} />
            <span class="nm">{f.name}</span>
            <span class="c">{f.trackCount}</span>
        </button>
    {/each}
    {#if playlists.length > 0}
        <span class="divider" aria-hidden="true"></span>
        <button class="chip group" class:open={playlistsOpen} onclick={togglePlaylists} aria-expanded={playlistsOpen}>
            <ListMusic size={14} />
            Плейлисты
            <span class="c">{playlists.length}</span>
            <ChevronRight size={13} class="chev" />
        </button>
    {/if}
    {#each playlistsOpen ? playlists : [] as p (p.id)}
        <button
            class="chip"
            class:active={currentPlaylist === p.id}
            role="tab"
            aria-selected={currentPlaylist === p.id}
            onclick={() => onSelectPlaylist(p.id)}
            oncontextmenu={(e) => onPlaylistMenu(p, e)}
        >
            {#if p.smart}<Sparkles size={14} />{:else}<ListMusic size={14} />{/if}
            <span class="nm">{p.name}</span>
            <span class="c">{p.entries.length}</span>
        </button>
    {/each}
    {#if artists.length > 0}
        <span class="divider" aria-hidden="true"></span>
        <button class="chip group" class:open={artistsOpen} onclick={toggleArtists} aria-expanded={artistsOpen}>
            <MicVocal size={14} />
            Исполнители
            <span class="c">{artists.length}</span>
            <ChevronRight size={13} class="chev" />
        </button>
        {#if artistsOpen}
            <label class="chip find">
                <Search size={13} />
                <input bind:value={artistQuery} placeholder="Найти" aria-label="Найти исполнителя" />
            </label>
        {/if}
    {/if}
    {#each artistsOpen ? shownArtists : [] as a (a.name)}
        <button
            class="chip"
            class:active={currentArtist === a.name}
            role="tab"
            aria-selected={currentArtist === a.name}
            onclick={() => onSelectArtist(a.name)}
            oncontextmenu={(e) => onArtistMenu(a, e)}
        >
            <MicVocal size={14} />
            <span class="nm">{a.name}</span>
            <span class="c">{a.count}</span>
        </button>
    {/each}
</div>

<style>
    .chips {
        display: flex;
        gap: 8px;
        overflow-x: auto;
        padding-bottom: 4px;
        scrollbar-width: none;
        -webkit-overflow-scrolling: touch;
    }
    .chips::-webkit-scrollbar {
        display: none;
    }
    .chip {
        flex: 0 0 auto;
        gap: 7px;
        padding: 7px 12px;
        border-radius: 999px;
        font-size: 0.8rem;
        color: var(--fg-soft);
        border: none;
        background: var(--bg-elev-2);
    }
    .divider {
        flex: 0 0 auto;
        width: 1px;
        margin: 6px 2px;
        background: var(--border-strong);
    }
    .chip .nm {
        max-width: 160px;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }
    .chip.group :global(.chev) {
        opacity: 0.6;
        transition: transform var(--t-fast);
    }
    .chip.group.open :global(.chev) {
        transform: rotate(90deg);
    }
    .chip.find {
        gap: 6px;
        padding: 0 12px;
        color: var(--fg-muted);
    }
    .chip.find input {
        width: 110px;
        border: none;
        background: none;
        padding: 7px 0;
        font-size: 0.8rem;
    }
    .chip.find input:focus {
        box-shadow: none;
        background: none;
    }
    .chip.active {
        background: var(--fg);
        color: var(--bg);
    }
    .c {
        font-family: var(--font-mono);
        font-size: 0.7rem;
        opacity: 0.7;
        font-variant-numeric: tabular-nums;
    }
</style>
