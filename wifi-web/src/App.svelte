<script lang="ts">
    import { onMount } from "svelte";
    import { fly, fade } from "svelte/transition";
    import {
        Wifi, WifiOff, Lock, Sun, Moon, Search, ListChecks, Download, Trash2, X, EyeOff,
        Heart, ListMusic, LayoutGrid, CheckCheck, Pencil, ArrowLeft, Upload, Headphones, Clock, FolderInput,
        CaseSensitive, MicVocal, Disc3, HardDrive, FileMusic, Layers, Folder as FolderIcon, EllipsisVertical,
        TriangleAlert,
    } from "@lucide/svelte";
    import { api, setCsrf, ApiError } from "./lib/api";
    import { ownFiles, type ServerStatus, type Track, type TrackPage, type Folder, type Playlist, type Artist } from "./lib/types";
    import { theme } from "./stores/theme";
    import { toasts } from "./stores/toasts";
    import { player } from "./stores/player";
    import { UPLOAD_ACCEPT, uploads } from "./stores/uploads";
    import { formatBytes, formatUptime } from "./lib/format";
    import AppIcon from "./components/AppIcon.svelte";
    import FolderSidebar from "./components/FolderSidebar.svelte";
    import FolderChips from "./components/FolderChips.svelte";
    import Dropdown from "./components/Dropdown.svelte";
    import MenuHost from "./components/MenuHost.svelte";
    import { menu, type DropdownOption } from "./stores/menu";
    import { trackMenu, playerMenu, folderMenu, playlistMenu, artistMenu, type LibraryActions } from "./lib/menus";
    import { carriesFiles, type DraggedTracks, type DropTarget } from "./lib/drag";
    import TrackList from "./components/TrackList.svelte";
    import TrackGrid from "./components/TrackGrid.svelte";
    import Uploader from "./components/Uploader.svelte";
    import PlayerBar from "./components/PlayerBar.svelte";
    import PinGate from "./components/PinGate.svelte";
    import Toasts from "./components/Toasts.svelte";
    import DialogHost from "./components/DialogHost.svelte";
    import TagEditor from "./components/TagEditor.svelte";
    import TrimEditor from "./components/TrimEditor.svelte";
    import BatchTrim from "./components/BatchTrim.svelte";
    import { dialog } from "./stores/dialog";

    type Phase = "loading" | "pin" | "ready" | "error";
    type Sort = "title" | "artist" | "album" | "recent" | "size";

    let phase = $state<Phase>("loading");
    let status = $state<ServerStatus | null>(null);
    let tracks = $state<Track[]>([]);
    let tracksLoading = $state<{ loaded: number; total: number } | null>(null);
    /** A newer load drops whatever an older one still fetches. */
    let tracksLoad = 0;
    let folders = $state<Folder[]>([]);
    let loadError = $state("");
    let offline = $state(false);

    let query = $state("");
    let sort = $state<Sort>("title");
    let currentFolder = $state<number | null>(null);
    let currentPlaylist = $state<number | null>(null);
    let playlists = $state<Playlist[]>([]);
    let view = $state<"tracks" | "grid">("tracks");
    let currentArtist = $state<string | null>(null);
    let favOnly = $state(false);
    let formatFilter = $state("");
    let includeHidden = $state(false);

    let selectMode = $state(false);
    let selected = $state<Set<number>>(new Set());
    // A cue track's file is its whole image, so a selection holding one is offered no file actions.
    const selectionOwnsFiles = $derived(ownFiles(tracks.filter((t) => selected.has(t.id))));
    let lastToggled: number | null = null;

    let now = $state(Date.now());
    let desktop = $state(false);
    let pageDrag = $state(false);
    let dragDepth = 0;

    const fullAccess = $derived(status?.fullAccess ?? false);
    $effect(() => uploads.setSheetsAccepted(status?.allFilesAccess ?? false));
    const currentFolderObj = $derived(folders.find((f) => f.id === currentFolder) ?? null);
    // A folder whose every track is hidden is gone from the library; an empty one is still an upload target.
    const visibleFolders = $derived(includeHidden ? folders : folders.filter((f) => !f.hiddenOnly));
    const folderOptions = $derived<DropdownOption[]>(
        folders.map((f) => ({ value: String(f.id), label: f.name, icon: FolderIcon })),
    );
    /** "All tracks": the hidden view lists only hidden tracks, the library view omits library-hidden ones. */
    const libraryTracks = $derived(
        includeHidden ? tracks.filter((t) => t.hidden || t.libraryHidden) : tracks.filter((t) => !t.libraryHidden),
    );
    /** The server's page limit. */
    const TRACK_PAGE = 2500;
    const MIN_ARTIST_TRACKS = 2;
    const artists = $derived.by<Artist[]>(() => {
        const counts = new Map<string, number>();
        for (const t of libraryTracks) for (const name of t.artists) counts.set(name, (counts.get(name) ?? 0) + 1);
        return [...counts]
            .filter(([, count]) => count >= MIN_ARTIST_TRACKS)
            .map(([name, count]) => ({ name, count }))
            .sort((a, b) => a.name.localeCompare(b.name));
    });

    const SORTS: DropdownOption[] = [
        { value: "title", label: "Название", icon: CaseSensitive },
        { value: "artist", label: "Артист", icon: MicVocal },
        { value: "album", label: "Альбом", icon: Disc3 },
        { value: "recent", label: "Недавние", icon: Clock },
        { value: "size", label: "Размер", icon: HardDrive },
    ];
    const formatOptions = $derived<DropdownOption[]>([
        { value: "", label: "Все форматы", icon: Layers },
        ...[...new Set(tracks.map((t) => t.format))]
            .sort()
            .map((f) => ({ value: f, label: f.toUpperCase(), icon: FileMusic })),
    ]);

    let reveal = $state<{ id: number; nonce: number } | null>(null);
    let tagging = $state<Track[] | null>(null);
    let trimming = $state<Track[] | null>(null);
    let pickInput = $state<HTMLInputElement | null>(null);
    let pickFolder: number | null = null;

    const tracksById = $derived(new Map(tracks.map((t) => [t.id, t])));

    // Folder, playlist or artist + search + favourites + format.
    const baseList = $derived.by(() => {
        const q = query.trim().toLowerCase();
        const shown = (t: Track) => !includeHidden || t.hidden || t.libraryHidden;
        let list = libraryTracks;
        const playlist = playlists.find((p) => p.id === currentPlaylist);
        if (playlist) list = entryRows(playlist).filter(shown);
        if (currentFolder !== null) list = tracks.filter((t) => t.folderId === currentFolder && shown(t));
        if (currentArtist !== null) list = list.filter((t) => t.artists.includes(currentArtist!));
        if (favOnly) list = list.filter((t) => t.favorite);
        if (formatFilter) list = list.filter((t) => t.format === formatFilter);
        if (q) {
            list = list.filter(
                (t) =>
                    t.title.toLowerCase().includes(q) ||
                    t.artist.toLowerCase().includes(q) ||
                    (t.album ?? "").toLowerCase().includes(q),
            );
        }
        return list;
    });

    const filtered = $derived.by(() => {
        if (sort === "title") return baseList;
        const list = [...baseList];
        switch (sort) {
            case "artist":
                list.sort((a, b) => a.artist.localeCompare(b.artist) || a.title.localeCompare(b.title));
                break;
            case "album":
                list.sort((a, b) => (a.album ?? "").localeCompare(b.album ?? "") || a.title.localeCompare(b.title));
                break;
            case "recent":
                list.sort((a, b) => b.id - a.id);
                break;
            case "size":
                list.sort((a, b) => b.sizeBytes - a.sizeBytes);
                break;
        }
        return list;
    });

    onMount(() => {
        const mq = window.matchMedia("(min-width: 900px)");
        desktop = mq.matches;
        const onMq = () => (desktop = mq.matches);
        mq.addEventListener("change", onMq);
        uploads.setOnComplete(() => {
            void loadData();
            void refreshStatus();
        });
        void loadAll();
        const tick = setInterval(() => (now = Date.now()), 1000);
        const poll = setInterval(() => phase === "ready" && void refreshStatus(), 4000);
        return () => {
            clearInterval(tick);
            clearInterval(poll);
            mq.removeEventListener("change", onMq);
        };
    });

    async function loadAll(): Promise<void> {
        phase = "loading";
        try {
            const st = await api.get<ServerStatus>("/api/status");
            status = st;
            noteDamaged(st);
            setCsrf(st.csrf);
            offline = false;
            if (st.pinProtected && !st.authed) {
                phase = "pin";
                return;
            }
            await loadData();
            phase = "ready";
        } catch (e) {
            loadError = e instanceof ApiError ? e.message : "Ошибка загрузки";
            phase = "error";
        }
    }

    /** The library arrives in pages: the first is shown at once, the rest are appended. */
    async function loadData(): Promise<void> {
        const load = ++tracksLoad;
        const hidden = includeHidden ? "&hidden=1" : "";
        const [first, fl, pl] = await Promise.all([
            api.get<TrackPage>(`/api/tracks?limit=${TRACK_PAGE}${hidden}`),
            api.get<Folder[]>("/api/folders"),
            api.get<Playlist[]>("/api/playlists"),
        ]);
        if (load !== tracksLoad) return;
        let all = first.items;
        tracks = all;
        folders = fl;
        playlists = pl;
        if (currentPlaylist !== null && !pl.some((p) => p.id === currentPlaylist)) currentPlaylist = null;
        const total = first.total ?? all.length;
        let page = first;
        while (page.nextKey !== null && page.nextId !== null) {
            tracksLoading = { loaded: all.length, total };
            const after = `&afterKey=${encodeURIComponent(page.nextKey)}&afterId=${page.nextId}`;
            page = await api.get<TrackPage>(`/api/tracks?limit=${TRACK_PAGE}${after}${hidden}`);
            if (load !== tracksLoad) return;
            all = all.concat(page.items);
            tracks = all;
        }
        tracksLoading = null;
        player.refresh(all);
    }

    async function refreshStatus(): Promise<void> {
        try {
            status = await api.get<ServerStatus>("/api/status");
            noteDamaged(status);
            offline = false;
        } catch {
            offline = true;
        }
    }

    // How many damaged files have been announced; a toast goes out only when the count grows.
    let damagedAnnounced = 0;

    function noteDamaged(st: ServerStatus): void {
        if (st.damagedFiles > damagedAnnounced) toasts.error(damagedMessage(st.damagedFiles));
        damagedAnnounced = st.damagedFiles;
    }

    function damagedMessage(count: number): string {
        const files = count === 1 ? "файла" : "файлов";
        return `Запись ${count} ${files} прервалась. Разрешите на телефоне вернуть их прежнюю версию`;
    }

    function toggleHidden(): void {
        includeHidden = !includeHidden;
        void loadData();
    }

    function selectFolder(id: number | null): void {
        currentFolder = id;
        currentPlaylist = null;
        currentArtist = null;
    }
    function selectPlaylist(id: number): void {
        currentPlaylist = id;
        currentFolder = null;
        currentArtist = null;
    }
    function selectArtist(name: string): void {
        currentArtist = name;
        currentFolder = null;
        currentPlaylist = null;
    }
    function artistTracks(name: string): Track[] {
        return libraryTracks.filter((t) => t.artists.includes(name));
    }
    // One row per entry: a track that stands in the playlist twice is listed twice.
    function entryRows(playlist: Playlist): Track[] {
        return playlist.entries.flatMap((entry) => {
            const track = tracksById.get(entry.trackId);
            return track ? [{ ...track, entryId: entry.id }] : [];
        });
    }
    function playlistTracks(id: number): Track[] {
        const playlist = playlists.find((p) => p.id === id);
        return playlist ? entryRows(playlist) : [];
    }

    const editablePlaylist = $derived.by(() => {
        const playlist = playlists.find((p) => p.id === currentPlaylist);
        return playlist && !playlist.smart && fullAccess ? playlist : null;
    });
    // Rows can be moved only while the list shows the playlist's own order, uncut by any filter.
    const inPlaylistOrder = $derived(
        editablePlaylist !== null && sort === "title" && !query.trim() && !favOnly && !formatFilter && !includeHidden,
    );

    async function removeFromPlaylist(entryIds: number[]): Promise<void> {
        const playlist = editablePlaylist;
        if (!playlist || entryIds.length === 0) return;
        const done = `Убрано из «${playlist.name}»: ${entryIds.length}`;
        await act("/api/playlist/remove", { playlistId: playlist.id, entryIds }, done);
    }
    /** Every entry of the playlist goes back in its new order; hidden tracks keep their places among the rest. */
    async function reorderEntries(moving: number[], targetEntryId: number | "top" | "bottom", after = false): Promise<void> {
        const playlist = editablePlaylist;
        if (!playlist) return;
        const moved = new Set(moving);
        const rest = playlist.entries.map((e) => e.id).filter((id) => !moved.has(id));
        const kept = playlist.entries.map((e) => e.id).filter((id) => moved.has(id));
        let at = targetEntryId === "top" ? 0 : targetEntryId === "bottom" ? rest.length : rest.indexOf(targetEntryId);
        if (at === -1) return;
        if (after && typeof targetEntryId === "number") at++;
        const order = [...rest.slice(0, at), ...kept, ...rest.slice(at)];
        try {
            await api.post("/api/playlist/reorder", { playlistId: playlist.id, entryIds: order });
            await loadData();
        } catch (e) {
            toasts.error(e instanceof ApiError ? e.message : "Не удалось переставить");
        }
    }
    function selectedEntries(): number[] {
        return (editablePlaylist?.entries ?? []).filter((e) => selected.has(e.trackId)).map((e) => e.id);
    }

    function dropTracks(target: DropTarget, payload: DraggedTracks): void {
        if (target.kind === "folder") {
            const folder = folders.find((f) => f.id === target.id);
            const ids = payload.trackIds.filter((id) => tracksById.get(id)?.folderId !== target.id);
            if (ids.length === 0) {
                toasts.info(`Уже в папке «${folder?.name ?? ""}»`);
                return;
            }
            void move(ids, target.id);
        } else {
            void addToPlaylist(payload.trackIds, target.id);
        }
    }

    const typing = (el: EventTarget | null): boolean => {
        const node = el as HTMLElement | null;
        return !!node && (node.tagName === "INPUT" || node.tagName === "TEXTAREA" || node.isContentEditable);
    };

    // Page-wide keys; a menu, dialog or editor that is open keeps them to itself.
    function onKey(e: KeyboardEvent): void {
        if (phase !== "ready" || e.defaultPrevented || typing(e.target)) return;
        if ($menu || $dialog || tagging || trimming) return;
        if ((e.ctrlKey || e.metaKey) && e.code === "KeyA") {
            e.preventDefault();
            selectMode = true;
            selectAll();
        } else if (e.key === "Delete" && selected.size > 0) {
            e.preventDefault();
            if (editablePlaylist) void removeFromPlaylist(selectedEntries());
            else if (fullAccess) void remove([...selected]);
        } else if (e.key === "Escape" && selectMode) {
            e.preventDefault();
            clearSel();
            selectMode = false;
        }
    }
    async function addToPlaylist(ids: number[], playlistId: number): Promise<void> {
        const name = playlists.find((p) => p.id === playlistId)?.name ?? "";
        await act("/api/playlist/add", { playlistId, trackIds: ids }, `Добавлено в «${name}»: ${ids.length}`);
    }
    async function newPlaylist(ids: number[]): Promise<void> {
        const name = await dialog.prompt("Новый плейлист", "", "Создать", "Название");
        if (!name) return;
        await act("/api/playlist/create", { name, trackIds: ids }, `Плейлист «${name}» создан`);
    }

    function toggle(id: number, range: boolean): void {
        if (range && lastToggled !== null) {
            const ids = filtered.map((t) => t.id);
            const a = ids.indexOf(lastToggled);
            const b = ids.indexOf(id);
            if (a !== -1 && b !== -1) {
                const [lo, hi] = a < b ? [a, b] : [b, a];
                const next = new Set(selected);
                for (let i = lo; i <= hi; i++) next.add(ids[i]);
                selected = next;
                lastToggled = id;
                return;
            }
        }
        const next = new Set(selected);
        if (next.has(id)) next.delete(id);
        else next.add(id);
        selected = next;
        lastToggled = id;
    }
    function selectAll(): void {
        selected = new Set(filtered.map((t) => t.id));
    }
    function clearSel(): void {
        selected = new Set();
        lastToggled = null;
    }
    function toggleSelectMode(): void {
        selectMode = !selectMode;
        if (!selectMode) clearSel();
    }
    function longPress(id: number): void {
        selectMode = true;
        const next = new Set(selected);
        next.add(id);
        selected = next;
        lastToggled = id;
    }

    function download(ids: number[]): void {
        if (ids.length === 0) return;
        if (ids.length === 1) {
            const link = document.createElement("a");
            link.href = `/download/${ids[0]}`;
            link.download = "";
            link.click();
            return;
        }
        toasts.info("Скачивание началось");
        window.location.href = `/api/zip?ids=${ids.join(",")}`;
    }
    /** The ids of tracks that are their own files; a cue track's file is the whole image, shared. */
    function fileIds(ids: number[]): number[] {
        const own = ids.filter((id) => !tracks.find((t) => t.id === id)?.cue);
        if (own.length < ids.length) toasts.info("Треки CUE — части общего образа: их файл не трогается");
        return own;
    }
    async function move(requested: number[], targetFolderId: number): Promise<void> {
        const ids = fileIds(requested);
        if (ids.length === 0 || !targetFolderId) return;
        await act("/api/move", { trackIds: ids, targetFolderId }, `Перемещено: ${ids.length}`);
    }
    async function remove(requested: number[]): Promise<void> {
        const ids = fileIds(requested);
        if (ids.length === 0) return;
        const ok = await dialog.confirm(
            ids.length === 1 ? "Удалить трек?" : `Удалить треки: ${ids.length}?`,
            "Файлы будут удалены с устройства без возможности восстановления.",
            "Удалить",
            true,
        );
        if (!ok) return;
        await act("/api/delete", { trackIds: ids }, `Удалено: ${ids.length}`);
    }
    async function rename(id: number): Promise<void> {
        if (fileIds([id]).length === 0) return;
        const track = tracks.find((t) => t.id === id);
        const name = await dialog.prompt("Переименовать файл", track?.title ?? "", "Переименовать", "Имя без расширения");
        if (!name) return;
        await act("/api/rename", { trackId: id, newName: name }, "Переименовано");
    }
    async function setHidden(ids: number[], hidden: boolean): Promise<void> {
        const done = hidden ? `Скрыто: ${ids.length}` : `Показано: ${ids.length}`;
        await act("/api/hide", { trackIds: ids, value: hidden }, done);
    }
    async function setLibraryHidden(ids: number[], hidden: boolean): Promise<void> {
        const done = hidden ? `Скрыто из библиотеки: ${ids.length}` : `Возвращено в библиотеку: ${ids.length}`;
        await act("/api/library-hide", { trackIds: ids, value: hidden }, done);
    }
    async function setFavorite(ids: number[], favorite: boolean): Promise<void> {
        const done = favorite ? "Добавлено в избранное" : "Убрано из избранного";
        await act("/api/favorite", { trackIds: ids, value: favorite }, done);
    }

    // The page is served over plain HTTP, where the async clipboard API does not exist.
    function copy(text: string, what: string): void {
        const area = document.createElement("textarea");
        area.value = text;
        area.style.position = "fixed";
        area.style.opacity = "0";
        document.body.appendChild(area);
        area.select();
        const ok = document.execCommand("copy");
        area.remove();
        if (ok) toasts.success(`Скопировано: ${what.toLowerCase()}`);
        else toasts.error("Не удалось скопировать");
    }

    function revealTrack(track: Track): void {
        if (!filtered.some((t) => t.id === track.id)) {
            query = "";
            favOnly = false;
            formatFilter = "";
            if (currentArtist !== null && track.artist !== currentArtist) currentArtist = null;
            if (currentFolder !== null && track.folderId !== currentFolder) currentFolder = null;
            if (currentPlaylist !== null && !playlistTracks(currentPlaylist).some((t) => t.id === track.id)) {
                currentPlaylist = null;
            }
        }
        view = "tracks";
        reveal = { id: track.id, nonce: (reveal?.nonce ?? 0) + 1 };
    }

    function uploadInto(folderId: number | null): void {
        pickFolder = folderId;
        pickInput?.click();
    }

    const actions: LibraryActions = {
        get fullAccess() {
            return fullAccess;
        },
        get folderEdits() {
            return status?.folderEdits ?? false;
        },
        get folders() {
            return folders;
        },
        get playlists() {
            return playlists;
        },
        isPlaying: (t) => $player.track?.id === t.id && $player.playing,
        play: (t) => player.play(t, filtered),
        togglePlayback: player.toggle,
        prev: player.prev,
        next: player.next,
        stop: player.stop,
        collapsePlayer: () => player.setCollapsed(true),
        download,
        rename,
        move,
        setHidden,
        setLibraryHidden,
        setFavorite,
        remove,
        select: (ids) => {
            selectMode = true;
            selected = new Set([...selected, ...ids]);
            lastToggled = ids[ids.length - 1] ?? null;
        },
        reveal: revealTrack,
        openFolder: selectFolder,
        copy,
        uploadInto,
        newFolder,
        downloadFolder: (id) => download(tracks.filter((t) => t.folderId === id).map((t) => t.id)),
        selectFolder: (id) => {
            selectFolder(id);
            selectMode = true;
            selected = new Set(tracks.filter((t) => t.folderId === id).map((t) => t.id));
        },
        editTags: (list) => (tagging = list),
        trim: (list) => (trimming = list),
        renameFolder: async (folder) => {
            const name = await dialog.prompt("Переименовать папку", folder.name, "Переименовать", "Имя папки");
            if (!name || name === folder.name) return;
            await act("/api/folder/rename", { folderId: folder.id, name }, "Папка переименована");
        },
        deleteFolder: async (folder) => {
            const ok = await dialog.confirm(
                `Удалить папку «${folder.name}»?`,
                `Папка будет удалена с устройства вместе со всеми файлами и подпапками (треков: ${folder.trackCount}). Отменить это нельзя.`,
                "Удалить папку",
                true,
            );
            if (!ok) return;
            if (currentFolder === folder.id) selectFolder(null);
            await act("/api/folder/delete", { folderId: folder.id }, "Папка удалена");
        },
        get playlistEntryEdits() {
            return editablePlaylist !== null;
        },
        get playlistOrderEdits() {
            return inPlaylistOrder;
        },
        removeFromPlaylist: (rows) => {
            const clicked = rows.map((r) => r.entryId).filter((id): id is number => id !== undefined);
            // A menu opened on the selection acts on every copy of every selected track.
            void removeFromPlaylist(rows.length > 1 ? selectedEntries() : clicked);
        },
        moveInPlaylist: (row, where) => row.entryId !== undefined && void reorderEntries([row.entryId], where),
        addToPlaylist,
        newPlaylist,
        openPlaylist: selectPlaylist,
        playPlaylist: (id) => {
            const list = playlistTracks(id);
            if (list.length > 0) player.play(list[0], list);
        },
        selectPlaylist: (id) => {
            selectPlaylist(id);
            selectMode = true;
            selected = new Set(playlistTracks(id).map((t) => t.id));
        },
        openArtist: selectArtist,
        playArtist: (name) => {
            const list = artistTracks(name);
            if (list.length > 0) player.play(list[0], list);
        },
        selectArtist: (name) => {
            selectArtist(name);
            selectMode = true;
            selected = new Set(artistTracks(name).map((t) => t.id));
        },
        downloadArtist: (name) => download(artistTracks(name).map((t) => t.id)),
    };

    function openTrackMenu(track: Track, e: MouseEvent, from?: Element): void {
        const inSelection = selected.has(track.id) && selected.size > 1;
        const targets = inSelection ? tracks.filter((t) => selected.has(t.id)) : [track];
        const entries = trackMenu(actions, track, targets);
        if (from) menu.from(from, entries, "end");
        else menu.at(e, entries);
    }
    function openPlayerMenu(track: Track, e: MouseEvent, from?: Element): void {
        const entries = playerMenu(actions, tracks.find((t) => t.id === track.id) ?? track);
        if (from) menu.from(from, entries, "end");
        else menu.at(e, entries);
    }
    function openFolderMenu(folder: Folder, e: MouseEvent): void {
        menu.at(e, folderMenu(actions, folder));
    }
    function openPlaylistMenu(playlist: Playlist, e: MouseEvent): void {
        menu.at(e, playlistMenu(actions, playlist));
    }
    function openArtistMenu(artist: Artist, e: MouseEvent): void {
        menu.at(e, artistMenu(actions, artist));
    }
    async function newFolder(parentId: number | null): Promise<void> {
        const name = await dialog.prompt("Новая папка", "", "Создать", "Имя папки");
        if (!name) return;
        await act("/api/mkdir", { parentId, name }, "Папка создана");
    }
    async function act(path: string, body: unknown, okMsg: string): Promise<void> {
        try {
            await api.post(path, body);
            toasts.success(okMsg);
            clearSel();
            selectMode = false;
            await loadData();
            void refreshStatus();
        } catch (e) {
            toasts.error(e instanceof ApiError ? e.message : "Не удалось выполнить");
        }
    }

    // Hidden ones come back only when every selected track is hidden already.
    function hideSelected(): void {
        const chosen = tracks.filter((t) => selected.has(t.id));
        void setHidden([...selected], !chosen.every((t) => t.hidden));
    }

    // Only files from outside the page are uploads; tracks dragged inside it carry their own type.
    function onPageDrop(e: DragEvent): void {
        if (!carriesFiles(e)) return;
        e.preventDefault();
        pageDrag = false;
        dragDepth = 0;
        if (fullAccess) void uploads.start(e.dataTransfer?.files ?? null, currentFolder);
    }
</script>

<svelte:window
    ondragenter={(e) => {
        if (!fullAccess || phase !== "ready" || !carriesFiles(e)) return;
        e.preventDefault();
        dragDepth++;
        pageDrag = true;
    }}
    ondragover={(e) => fullAccess && carriesFiles(e) && e.preventDefault()}
    ondragleave={(e) => {
        if (carriesFiles(e) && --dragDepth <= 0) pageDrag = false;
    }}
    ondrop={onPageDrop}
    onkeydown={onKey}
/>

{#if phase === "loading"}
    <div class="center"><span class="spinner"></span></div>
{:else if phase === "pin"}
    <PinGate onUnlocked={loadAll} />
{:else if phase === "error"}
    <div class="center col fade-in">
        <WifiOff size={30} />
        <p>{loadError}</p>
        <button onclick={loadAll}>Повторить</button>
    </div>
{:else}
    <div class="app">
        <header class="top">
            <div class="brand">
                <AppIcon size={30} />
                <div class="name">Kitsu</div>
            </div>
            <div class="top-right">
                {#if status}
                    <div class="stats">
                        <span title="Прослушано"><Headphones size={13} />{status.plays}</span>
                        <span title="Скачано"><Download size={13} />{status.downloads}</span>
                        <span title="Загружено"><Upload size={13} />{status.uploads}</span>
                        <span title="Отдано">{formatBytes(status.bytesServed)}</span>
                        <span title="Время работы"><Clock size={13} />{formatUptime(now - status.startedAtMs)}</span>
                    </div>
                {/if}
                {#if status?.damagedFiles}
                    <div class="damaged" title={damagedMessage(status.damagedFiles)} transition:fade={{ duration: 150 }}>
                        <TriangleAlert size={14} />{status.damagedFiles}
                    </div>
                {/if}
                <div class="status-dot" class:on={status?.running && !offline}>
                    {#if status?.running && !offline}<Wifi size={14} />{:else}<WifiOff size={14} />{/if}
                    {#if status?.pinProtected}<Lock size={11} />{/if}
                </div>
                <button
                    class="ghost icon"
                    onclick={(e) => {
                        const box = e.currentTarget.getBoundingClientRect();
                        theme.toggle({ x: box.left + box.width / 2, y: box.top + box.height / 2 });
                    }}
                    aria-label="Тема"
                >
                    {#if $theme === "dark"}<Sun size={17} />{:else}<Moon size={17} />{/if}
                </button>
            </div>
        </header>

        {#if offline}
            <div class="offline" transition:fly={{ y: -8, duration: 200 }}>
                <span class="spinner"></span> Соединение потеряно
            </div>
        {/if}

        <div class="body">
            {#if desktop && (folders.length > 0 || playlists.length > 0 || artists.length > 0)}
                <FolderSidebar
                    folders={visibleFolders}
                    {playlists}
                    {artists}
                    current={currentFolder}
                    {currentPlaylist}
                    {currentArtist}
                    total={libraryTracks.length}
                    onSelect={selectFolder}
                    onSelectPlaylist={selectPlaylist}
                    onSelectArtist={selectArtist}
                    onArtistMenu={openArtistMenu}
                    onNewFolder={fullAccess ? newFolder : undefined}
                    onNewPlaylist={fullAccess ? () => newPlaylist([]) : undefined}
                    onMenu={openFolderMenu}
                    onPlaylistMenu={openPlaylistMenu}
                    onDropTracks={fullAccess ? dropTracks : undefined}
                />
            {/if}

            <main class="main">
                {#if !desktop && (folders.length > 0 || playlists.length > 0 || artists.length > 0)}
                    <FolderChips
                        folders={visibleFolders}
                        {playlists}
                        {artists}
                        current={currentFolder}
                        {currentPlaylist}
                        {currentArtist}
                        total={libraryTracks.length}
                        onSelect={selectFolder}
                        onSelectPlaylist={selectPlaylist}
                        onSelectArtist={selectArtist}
                        onArtistMenu={openArtistMenu}
                        onMenu={openFolderMenu}
                        onPlaylistMenu={openPlaylistMenu}
                    />
                {/if}

                <div class="toolbar">
                    <div class="search">
                        <Search size={16} />
                        <input placeholder="Поиск…" bind:value={query} />
                    </div>
                    <div class="tools">
                    <div class="seg">
                        <button class:on={view === "tracks"} onclick={() => (view = "tracks")} aria-label="Список"><ListMusic size={16} /></button>
                        <button class:on={view === "grid"} onclick={() => (view = "grid")} aria-label="Сетка"><LayoutGrid size={16} /></button>
                    </div>
                    <Dropdown value={sort} options={SORTS} onChange={(v) => (sort = v as Sort)} />
                    <Dropdown
                        value={formatFilter}
                        options={formatOptions}
                        onChange={(v) => (formatFilter = v)}
                        triggerLabel={formatFilter ? formatFilter.toUpperCase() : "Формат"}
                    />
                    <button class="tool" class:on={favOnly} onclick={() => (favOnly = !favOnly)} title="Избранное" aria-label="Избранное"><Heart size={16} /></button>
                    <button class="tool" class:on={includeHidden} onclick={toggleHidden} title="Только скрытые" aria-label="Только скрытые"><EyeOff size={16} /></button>
                    <button class="tool" class:on={selectMode} onclick={toggleSelectMode} title="Выбор" aria-label="Выбор"><ListChecks size={16} /></button>
                    </div>
                </div>

                {#if currentArtist !== null}
                    <button class="crumb" onclick={() => (currentArtist = null)}><ArrowLeft size={14} /> {currentArtist}</button>
                {/if}

                {#if fullAccess}
                    <Uploader folder={currentFolderObj} showDrop={view === "tracks"} />
                {/if}

                {#if tracksLoading}
                    <div class="loading-more" role="status">Загружено {tracksLoading.loaded} из {tracksLoading.total}</div>
                {/if}

                {#if tracks.length === 0}
                    <div class="skel">
                        {#each Array(8) as _, i (i)}<div class="skrow"><div class="ska"></div><div class="skt"></div></div>{/each}
                    </div>
                {:else if view === "grid"}
                    <TrackGrid
                        tracks={filtered}
                        {selectMode}
                        {selected}
                        onToggle={toggle}
                        onLongPress={longPress}
                        onMenu={openTrackMenu}
                    />
                {:else}
                    <TrackList
                        tracks={filtered}
                        {selectMode}
                        {selected}
                        {reveal}
                        onRevealed={() => (reveal = null)}
                        onToggle={toggle}
                        onLongPress={longPress}
                        onMenu={openTrackMenu}
                        dragEnabled={fullAccess && desktop}
                        onReorder={inPlaylistOrder ? (ids, target, after) => void reorderEntries(ids, target, after) : undefined}
                    />
                {/if}
            </main>
        </div>
    </div>

    {#if selectMode && selected.size > 0}
        <div class="selbar" class:lifted={$player.track !== null} transition:fly={{ y: 20, duration: 200 }}>
            <span class="cnt">{selected.size}</span>
            <button class="sel-act" onclick={selectAll} title="Выбрать всё"><CheckCheck size={16} /></button>
            <button class="sel-act" onclick={() => download([...selected])} title="Скачать">
                <Download size={16} /> <span class="lbl">Скачать</span>
            </button>
            {#if fullAccess}
                {#if selected.size === 1 && selectionOwnsFiles}
                    <button class="sel-act" onclick={() => rename([...selected][0])} title="Переименовать" aria-label="Переименовать">
                        <Pencil size={15} />
                    </button>
                {/if}
                <button class="sel-act" onclick={hideSelected} title="Скрыть" aria-label="Скрыть"><EyeOff size={16} /></button>
                {#if selectionOwnsFiles}
                    <Dropdown
                        value=""
                        options={folderOptions}
                        onChange={(v) => move([...selected], Number(v))}
                        triggerLabel="Переместить"
                        icon={FolderInput}
                        align="start"
                    />
                    <button class="sel-act danger" onclick={() => remove([...selected])} title="Удалить" aria-label="Удалить">
                        <Trash2 size={16} />
                    </button>
                {/if}
            {/if}
            <button
                class="sel-act"
                onclick={(e) => {
                    const first = tracks.find((t) => selected.has(t.id));
                    if (first) openTrackMenu(first, e, e.currentTarget);
                }}
                title="Ещё"
                aria-label="Ещё"
                aria-haspopup="menu"><EllipsisVertical size={16} /></button
            >
            <button class="sel-act" onclick={clearSel} aria-label="Сброс"><X size={16} /></button>
        </div>
    {/if}

    {#if pageDrag}
        <div class="pagedrop" transition:fade={{ duration: 120 }}>
            <div class="pagedrop-in"><Upload size={40} /><span>Отпустите, чтобы загрузить</span></div>
        </div>
    {/if}

    <PlayerBar onReveal={revealTrack} onMenu={openPlayerMenu} />
    <input
        bind:this={pickInput}
        type="file"
        accept={UPLOAD_ACCEPT}
        multiple
        hidden
        onchange={(e) => {
            const input = e.currentTarget as HTMLInputElement;
            void uploads.start(input.files ? Array.from(input.files) : null, pickFolder);
            input.value = "";
        }}
    />
{/if}

<Toasts />
{#if tagging}
    <TagEditor tracks={tagging} onClose={() => (tagging = null)} onSaved={() => void loadData()} />
{/if}
{#if trimming && trimming.length === 1}
    <TrimEditor track={trimming[0]} onClose={() => (trimming = null)} onSaved={() => void loadData()} />
{:else if trimming}
    <BatchTrim trackIds={trimming.map((t) => t.id)} onClose={() => (trimming = null)} />
{/if}
<DialogHost />
<MenuHost />

<style>
    .center {
        min-height: 100dvh;
        display: grid;
        place-items: center;
        gap: 14px;
        color: var(--fg-muted);
    }
    .center.col {
        grid-auto-flow: row;
        text-align: center;
        align-content: center;
    }
    .app {
        max-width: 1180px;
        margin: 0 auto;
        height: 100dvh;
        display: flex;
        flex-direction: column;
        padding: 14px 18px 0;
    }
    .top {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 12px;
        margin-bottom: 14px;
        flex: 0 0 auto;
    }
    .brand {
        display: flex;
        align-items: center;
        gap: 11px;
    }
    .name {
        font-size: 1.1rem;
        font-weight: 660;
        line-height: 1.05;
    }
    .top-right {
        display: flex;
        align-items: center;
        gap: 12px;
    }
    .stats {
        display: flex;
        gap: 14px;
        font-size: 0.74rem;
        color: var(--fg-dim);
        font-variant-numeric: tabular-nums;
    }
    .stats span {
        display: inline-flex;
        align-items: center;
        gap: 4px;
    }
    .status-dot {
        display: inline-flex;
        align-items: center;
        gap: 5px;
        color: var(--fg-muted);
    }
    .status-dot.on {
        color: var(--ok);
    }
    .damaged {
        display: inline-flex;
        align-items: center;
        gap: 4px;
        color: var(--danger);
        font-size: 12px;
        font-weight: 600;
    }
    .offline {
        display: flex;
        align-items: center;
        gap: 10px;
        justify-content: center;
        padding: 8px;
        margin-bottom: 10px;
        border-radius: var(--radius-sm);
        background: color-mix(in srgb, var(--warn) 14%, transparent);
        color: var(--warn);
        font-size: 0.82rem;
        flex: 0 0 auto;
    }

    .body {
        flex: 1;
        min-height: 0;
        display: flex;
        gap: 22px;
        align-items: stretch;
    }
    .main {
        flex: 1;
        min-width: 0;
        display: flex;
        flex-direction: column;
        min-height: 0;
        gap: 12px;
        padding-bottom: 12px;
    }

    .toolbar {
        display: flex;
        align-items: center;
        gap: 5px;
        flex: 0 0 auto;
    }
    .tools {
        display: flex;
        align-items: center;
        gap: 5px;
        flex: 0 0 auto;
    }
    .search {
        flex: 1;
        display: flex;
        align-items: center;
        gap: 9px;
        color: var(--fg-muted);
        border-bottom: 1.5px solid var(--border-strong);
        transition: border-color var(--t-med);
        min-width: 90px;
    }
    .search:focus-within {
        border-color: var(--fg);
        color: var(--fg);
    }
    .search input {
        border: none;
        background: none;
        padding: 8px 0;
        width: 100%;
    }
    .search input:focus {
        box-shadow: none;
    }
    .seg {
        display: flex;
        gap: 0;
    }
    .seg button {
        width: 34px;
        height: 34px;
        padding: 0;
        border: none;
        background: transparent;
        color: var(--fg-dim);
        transition: color var(--t-fast);
    }
    .seg button:hover {
        background: transparent;
        color: var(--fg-soft);
    }
    .seg button.on {
        color: var(--fg);
    }
    .tool {
        width: 36px;
        height: 36px;
        padding: 0;
        border: none;
        background: transparent;
        color: var(--fg-muted);
        flex: 0 0 auto;
    }
    .tool {
        transition: color var(--t-fast);
    }
    .tool:hover {
        background: transparent;
        color: var(--fg);
    }
    .tool.on {
        color: var(--fg);
        background: transparent;
    }
    .tool.on :global(svg) {
        filter: drop-shadow(0 0 6px color-mix(in srgb, var(--fg) 45%, transparent));
    }
    .crumb {
        align-self: flex-start;
        gap: 7px;
        border: none;
        background: var(--bg-elev-2);
        color: var(--fg-soft);
        font-size: 0.8rem;
        padding: 6px 12px;
        border-radius: 999px;
        flex: 0 0 auto;
    }

    .loading-more {
        align-self: flex-start;
        color: var(--fg-soft);
        font-size: 0.8rem;
        padding: 2px 4px;
    }

    .skel {
        display: flex;
        flex-direction: column;
        gap: 8px;
        padding-top: 6px;
    }
    .skrow {
        display: flex;
        align-items: center;
        gap: 12px;
        padding: 6px 8px;
    }
    .ska {
        width: 44px;
        height: 44px;
        border-radius: 8px;
        background: var(--bg-elev-2);
        flex: 0 0 auto;
    }
    .skt {
        height: 12px;
        border-radius: 6px;
        background: var(--bg-elev-2);
        flex: 1;
        max-width: 60%;
    }
    .skel :global(*) {
        animation: pulse 1.4s ease-in-out infinite;
    }
    @keyframes pulse {
        50% {
            opacity: 0.45;
        }
    }

    .selbar {
        position: fixed;
        left: 50%;
        bottom: max(16px, env(safe-area-inset-bottom));
        transform: translateX(-50%);
        z-index: 210;
        display: flex;
        align-items: center;
        gap: 4px;
        padding: 6px 8px 6px 14px;
        background: color-mix(in srgb, var(--bg-elev-2) 84%, transparent);
        backdrop-filter: blur(20px) saturate(1.4);
        border: 1px solid var(--border-strong);
        border-radius: 999px;
        box-shadow: var(--shadow-md);
        max-width: calc(100vw - 20px);
    }
    .selbar.lifted {
        bottom: calc(84px + env(safe-area-inset-bottom));
    }
    .cnt {
        font-family: var(--font-mono);
        font-weight: 700;
        font-size: 0.9rem;
        min-width: 20px;
        text-align: center;
        color: var(--fg);
    }
    .sel-act {
        gap: 6px;
        border: none;
        background: transparent;
        color: var(--fg-soft);
        border-radius: 999px;
        padding: 8px 11px;
        font-size: 0.82rem;
    }
    .sel-act:hover {
        background: transparent;
        color: var(--fg);
    }
    .sel-act.danger {
        color: var(--danger);
    }
    .sel-act.danger:hover {
        background: transparent;
        filter: brightness(1.25);
    }

    .pagedrop {
        position: fixed;
        inset: 0;
        z-index: 400;
        background: color-mix(in srgb, var(--bg) 78%, transparent);
        backdrop-filter: blur(6px);
        display: grid;
        place-items: center;
        pointer-events: none;
    }
    .pagedrop-in {
        display: flex;
        flex-direction: column;
        align-items: center;
        gap: 14px;
        padding: 48px 64px;
        border: 2px dashed var(--fg);
        border-radius: var(--radius-lg);
        color: var(--fg);
        font-size: 1rem;
    }

    @media (max-width: 620px) {
        .stats {
            display: none;
        }
        .app {
            padding: max(12px, env(safe-area-inset-top)) 12px 0;
        }
        .top {
            margin-bottom: 10px;
        }
        .toolbar {
            flex-wrap: wrap;
            row-gap: 8px;
        }
        .search {
            flex: 1 1 100%;
        }
        .search input {
            padding: 10px 0;
            font-size: 16px;
        }
        .tools {
            flex: 1 1 100%;
            overflow-x: auto;
            scrollbar-width: none;
            margin: 0 -12px;
            padding: 0 12px;
        }
        .tools::-webkit-scrollbar {
            display: none;
        }
        .body {
            gap: 0;
        }
        .selbar {
            left: 10px;
            right: 10px;
            transform: none;
            max-width: none;
            overflow-x: auto;
            scrollbar-width: none;
        }
        .selbar .lbl {
            display: none;
        }
        .pagedrop-in {
            padding: 32px 28px;
            margin: 16px;
            text-align: center;
        }
    }
</style>
