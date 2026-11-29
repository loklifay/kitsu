import {
    Play, Pause, Download, Pencil, FolderInput, EyeOff, Eye, Heart, HeartOff, SquareCheckBig, FolderOpen, Copy,
    Trash2, LocateFixed, SkipBack, SkipForward, X, Upload, FolderPlus, Folder as FolderIcon, ListPlus, ListMusic,
    Plus, FolderPen, FolderX, Tag, Scissors, ListMinus, ArrowUpToLine, ArrowDownToLine, LibraryBig, Minimize2,
} from "@lucide/svelte";
import type { MenuEntry } from "../stores/menu";
import { ownFiles, type Artist, type Folder, type Playlist, type Track } from "./types";

/** What the page can do to tracks and folders; the menus only decide which of it to offer. */
export interface LibraryActions {
    fullAccess: boolean;
    folderEdits: boolean;
    folders: Folder[];
    playlists: Playlist[];
    isPlaying: (track: Track) => boolean;
    play: (track: Track) => void;
    togglePlayback: () => void;
    prev: () => void;
    next: () => void;
    stop: () => void;
    collapsePlayer: () => void;
    download: (ids: number[]) => void;
    rename: (id: number) => void;
    move: (ids: number[], folderId: number) => void;
    setHidden: (ids: number[], hidden: boolean) => void;
    setLibraryHidden: (ids: number[], hidden: boolean) => void;
    setFavorite: (ids: number[], favorite: boolean) => void;
    remove: (ids: number[]) => void;
    select: (ids: number[]) => void;
    reveal: (track: Track) => void;
    openFolder: (folderId: number | null) => void;
    copy: (text: string, what: string) => void;
    uploadInto: (folderId: number) => void;
    newFolder: (parentId: number | null) => void;
    downloadFolder: (folderId: number) => void;
    selectFolder: (folderId: number) => void;
    editTags: (tracks: Track[]) => void;
    trim: (tracks: Track[]) => void;
    renameFolder: (folder: Folder) => void;
    deleteFolder: (folder: Folder) => void;
    /** The open playlist takes removals; and, while shown in its own order, moves. */
    playlistEntryEdits: boolean;
    playlistOrderEdits: boolean;
    removeFromPlaylist: (rows: Track[]) => void;
    moveInPlaylist: (row: Track, where: "top" | "bottom") => void;
    addToPlaylist: (ids: number[], playlistId: number) => void;
    newPlaylist: (ids: number[]) => void;
    openPlaylist: (playlistId: number) => void;
    playPlaylist: (playlistId: number) => void;
    selectPlaylist: (playlistId: number) => void;
    openArtist: (name: string) => void;
    playArtist: (name: string) => void;
    selectArtist: (name: string) => void;
    downloadArtist: (name: string) => void;
}

const sep: MenuEntry = { kind: "separator" };

function folderTargets(a: LibraryActions, ids: number[], exclude: number | null): MenuEntry[] {
    const list = a.folders.filter((f) => f.id !== exclude);
    if (list.length === 0) return [{ label: "Нет других папок", disabled: true }];
    return list.map((f) => ({ label: f.name, icon: FolderIcon, action: () => a.move(ids, f.id) }));
}

// Smart playlists are filled by their rules, so they never take tracks by hand.
function playlistTargets(a: LibraryActions, ids: number[]): MenuEntry[] {
    const entries: MenuEntry[] = a.playlists
        .filter((p) => !p.smart)
        .map((p) => ({ label: p.name, icon: ListMusic, action: () => a.addToPlaylist(ids, p.id) }));
    if (entries.length > 0) entries.push(sep);
    entries.push({ label: "Новый плейлист…", icon: Plus, action: () => a.newPlaylist(ids) });
    return entries;
}

/**
 * [tracks] is either the one track the menu was opened on or the whole selection it belongs to;
 * [track] is the one under the pointer, which single-track entries act on.
 */
export function trackMenu(a: LibraryActions, track: Track, tracks: Track[]): MenuEntry[] {
    const ids = tracks.map((t) => t.id);
    const many = tracks.length > 1;
    const count = many ? ` (${tracks.length})` : "";
    const allFav = tracks.every((t) => t.favorite);
    const allHidden = tracks.every((t) => t.hidden);
    const allOutOfLibrary = tracks.every((t) => t.libraryHidden);
    const folder = a.folders.find((f) => f.id === track.folderId);
    const files = ownFiles(tracks);

    const entries: MenuEntry[] = [];
    if (!many) {
        const playing = a.isPlaying(track);
        entries.push({
            label: playing ? "Пауза" : "Слушать",
            icon: playing ? Pause : Play,
            action: () => (playing ? a.togglePlayback() : a.play(track)),
        });
    }
    entries.push({
        label: many ? `Скачать ZIP${count}` : track.cue ? "Скачать образ" : "Скачать",
        icon: Download,
        action: () => a.download(ids),
    });
    entries.push(sep);
    entries.push({
        label: allFav ? `Убрать из избранного${count}` : `В избранное${count}`,
        icon: allFav ? HeartOff : Heart,
        disabled: !a.fullAccess,
        action: () => a.setFavorite(ids, !allFav),
    });
    entries.push({
        label: allHidden ? `Показать${count}` : `Скрыть${count}`,
        icon: allHidden ? Eye : EyeOff,
        disabled: !a.fullAccess,
        action: () => a.setHidden(ids, !allHidden),
    });
    entries.push({
        label: allOutOfLibrary ? `Вернуть в библиотеку${count}` : `Скрыть из библиотеки${count}`,
        icon: LibraryBig,
        disabled: !a.fullAccess,
        action: () => a.setLibraryHidden(ids, !allOutOfLibrary),
    });
    if (a.fullAccess) {
        entries.push(sep);
        entries.push({ label: `Редактировать теги${count}…`, icon: Tag, action: () => a.editTags(tracks) });
        if (files) {
            entries.push({ label: `Обрезать${count}…`, icon: Scissors, action: () => a.trim(tracks) });
            if (!many) entries.push({ label: "Переименовать…", icon: Pencil, action: () => a.rename(track.id) });
            entries.push({
                label: `Переместить${count}`,
                icon: FolderInput,
                submenu: folderTargets(a, ids, many ? null : track.folderId),
            });
        }
        entries.push({ label: `Добавить в плейлист${count}`, icon: ListPlus, submenu: playlistTargets(a, ids) });
    }
    if (a.playlistEntryEdits) {
        entries.push(sep);
        entries.push({
            label: `Убрать из плейлиста${count}`,
            icon: ListMinus,
            hint: "Del",
            action: () => a.removeFromPlaylist(tracks),
        });
        if (a.playlistOrderEdits && !many) {
            entries.push({ label: "В начало плейлиста", icon: ArrowUpToLine, action: () => a.moveInPlaylist(track, "top") });
            entries.push({ label: "В конец плейлиста", icon: ArrowDownToLine, action: () => a.moveInPlaylist(track, "bottom") });
        }
    }
    entries.push(sep);
    if (!many) {
        entries.push({ label: "Выбрать", icon: SquareCheckBig, action: () => a.select(ids) });
        if (folder) {
            entries.push({ label: `Открыть папку «${folder.name}»`, icon: FolderOpen, action: () => a.openFolder(folder.id) });
        }
        entries.push({
            label: "Копировать название",
            icon: Copy,
            action: () => a.copy(`${track.artist} — ${track.title}`, "Название"),
        });
    }
    if (a.fullAccess && files) {
        entries.push(sep);
        entries.push({
            label: `Удалить${count}…`,
            icon: Trash2,
            hint: a.playlistEntryEdits ? undefined : "Del",
            danger: true,
            action: () => a.remove(ids),
        });
    }
    return entries;
}

export function playerMenu(a: LibraryActions, track: Track): MenuEntry[] {
    const playing = a.isPlaying(track);
    return [
        { label: playing ? "Пауза" : "Слушать", icon: playing ? Pause : Play, hint: "Пробел", action: a.togglePlayback },
        { label: "Предыдущий", icon: SkipBack, hint: "⇧←", action: a.prev },
        { label: "Следующий", icon: SkipForward, hint: "⇧→", action: a.next },
        sep,
        { label: "Показать в списке", icon: LocateFixed, action: () => a.reveal(track) },
        { label: track.cue ? "Скачать образ" : "Скачать", icon: Download, action: () => a.download([track.id]) },
        {
            label: track.favorite ? "Убрать из избранного" : "В избранное",
            icon: track.favorite ? HeartOff : Heart,
            disabled: !a.fullAccess,
            action: () => a.setFavorite([track.id], !track.favorite),
        },
        { label: "Копировать название", icon: Copy, action: () => a.copy(`${track.artist} — ${track.title}`, "Название") },
        ...(a.fullAccess
            ? [
                  sep,
                  { label: "Редактировать теги…", icon: Tag, action: () => a.editTags([track]) },
                  ...(track.cue ? [] : [{ label: "Обрезать…", icon: Scissors, action: () => a.trim([track]) }]),
              ]
            : []),
        sep,
        { label: "Скрыть", icon: Minimize2, action: a.collapsePlayer },
        { label: "Закрыть плеер", icon: X, action: a.stop },
    ];
}

export function playlistMenu(a: LibraryActions, playlist: Playlist): MenuEntry[] {
    const trackIds = [...new Set(playlist.entries.map((e) => e.trackId))];
    const empty = trackIds.length === 0;
    return [
        { label: "Открыть", icon: FolderOpen, action: () => a.openPlaylist(playlist.id) },
        { label: "Слушать", icon: Play, disabled: empty, action: () => a.playPlaylist(playlist.id) },
        { label: "Выбрать все треки", icon: SquareCheckBig, disabled: empty, action: () => a.selectPlaylist(playlist.id) },
        { label: "Скачать ZIP", icon: Download, disabled: empty, action: () => a.download(trackIds) },
        sep,
        { label: "Копировать название", icon: Copy, action: () => a.copy(playlist.name, "Название") },
    ];
}

export function artistMenu(a: LibraryActions, artist: Artist): MenuEntry[] {
    return [
        { label: "Открыть", icon: FolderOpen, action: () => a.openArtist(artist.name) },
        { label: "Слушать", icon: Play, action: () => a.playArtist(artist.name) },
        { label: "Выбрать все треки", icon: SquareCheckBig, action: () => a.selectArtist(artist.name) },
        { label: "Скачать ZIP", icon: Download, action: () => a.downloadArtist(artist.name) },
        sep,
        { label: "Копировать имя", icon: Copy, action: () => a.copy(artist.name, "Имя") },
    ];
}

export function folderMenu(a: LibraryActions, folder: Folder): MenuEntry[] {
    const entries: MenuEntry[] = [
        { label: "Открыть", icon: FolderOpen, action: () => a.openFolder(folder.id) },
        { label: "Выбрать все треки", icon: SquareCheckBig, disabled: folder.trackCount === 0, action: () => a.selectFolder(folder.id) },
        { label: "Скачать ZIP", icon: Download, disabled: folder.trackCount === 0, action: () => a.downloadFolder(folder.id) },
    ];
    if (a.fullAccess) {
        entries.push(sep);
        entries.push({ label: "Загрузить сюда…", icon: Upload, action: () => a.uploadInto(folder.id) });
        entries.push({ label: "Новая подпапка…", icon: FolderPlus, action: () => a.newFolder(folder.id) });
    }
    entries.push(sep);
    entries.push({ label: "Копировать путь", icon: Copy, action: () => a.copy(folder.path, "Путь") });
    if (a.folderEdits) {
        entries.push(sep);
        entries.push({ label: "Переименовать…", icon: FolderPen, action: () => a.renameFolder(folder) });
        entries.push({ label: "Удалить папку…", icon: FolderX, danger: true, action: () => a.deleteFolder(folder) });
    }
    return entries;
}
