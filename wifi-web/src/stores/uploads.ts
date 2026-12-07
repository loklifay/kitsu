import { derived, get, writable } from "svelte/store";
import { api, getCsrf, ApiError } from "../lib/api";
import { errorMessage } from "../lib/errors";
import { toasts } from "./toasts";
import { dialog } from "./dialog";
import type { Folder } from "../lib/types";

export type UploadStatus = "queued" | "uploading" | "done" | "error" | "skipped";

export interface UploadItem {
    name: string;
    size: number;
    progress: number;
    status: UploadStatus;
    /** Why the phone refused it, for an item in `error`. */
    error?: string;
}

export interface UploadSummary {
    items: UploadItem[];
    active: boolean;
    current: UploadItem | null;
    finished: number;
    total: number;
    failed: number;
    /** 0..1 over the bytes of every file that is being sent, skipped ones excluded. */
    overall: number;
}

/** The formats the phone's library takes, as `Constants.SUPPORTED_EXTENSIONS` lists them; it refuses anything else. */
const AUDIO_EXT = new Set(["mp3", "flac", "m4a", "aac", "ogg", "opus", "wav"]);
/** What the file pickers offer: the same formats, and cue sheets. */
export const UPLOAD_ACCEPT = [...AUDIO_EXT, "cue"].map((ext) => `.${ext}`).join(",");
const extensionOf = (f: File): string => f.name.split(".").pop()?.toLowerCase() ?? "";
/** A cue sheet goes up too: the phone cuts the image beside it into tracks as soon as it lands. */
const isSheet = (f: File): boolean => extensionOf(f) === "cue";
function isUploadable(f: File): boolean {
    return AUDIO_EXT.has(extensionOf(f)) || isSheet(f);
}

/** The phone's `MAX_UPLOAD_BYTES`; it would refuse a larger file only after 2 GB of it had been sent. */
const MAX_UPLOAD_BYTES = 2 * 1024 ** 3;

const HIDE_AFTER_MS = 4000;

/** `/api/upload/check`: same name and size, and the names a batch with a cue sheet shares with the folder. */
interface UploadCheck {
    duplicates: string[];
    conflicts: string[];
    subfolder: { parentId: number; name: string } | null;
}

/** `UploadResultDto`: the phone answers 200 for a file it refused too, and says so here. */
interface UploadReceipt {
    uploaded: number;
    failed: { name: string; reason: string }[];
}

function createUploads() {
    const items = writable<UploadItem[]>([]);
    const active = writable(false);
    let onComplete: (() => void) | null = null;
    let sheetsAccepted = false;
    let hideTimer: ReturnType<typeof setTimeout> | null = null;

    const summary = derived([items, active], ([$items, $active]): UploadSummary => {
        const sent = $items.filter((i) => i.status !== "skipped");
        const bytes = sent.reduce((sum, i) => sum + i.size, 0);
        const done = sent.reduce((sum, i) => sum + i.size * (i.status === "queued" ? 0 : i.progress), 0);
        return {
            items: $items,
            active: $active,
            current: $items.find((i) => i.status === "uploading") ?? null,
            finished: sent.filter((i) => i.status === "done" || i.status === "error").length,
            total: sent.length,
            failed: sent.filter((i) => i.status === "error").length,
            overall: bytes > 0 ? done / bytes : 0,
        };
    });

    function patch(idx: number, change: Partial<UploadItem>): void {
        items.update((list) => {
            if (list[idx]) list[idx] = { ...list[idx], ...change };
            return list;
        });
    }

    function one(file: File, idx: number, folderId: number | null): Promise<void> {
        return new Promise((resolve, reject) => {
            const form = new FormData();
            form.append("file", file);
            const q = folderId != null ? `?folder=${encodeURIComponent(String(folderId))}` : "";
            const xhr = new XMLHttpRequest();
            xhr.open("POST", `/api/upload${q}`);
            xhr.setRequestHeader("X-Kitsu-CSRF", getCsrf());
            xhr.upload.onprogress = (e) => {
                if (e.lengthComputable) patch(idx, { progress: e.loaded / e.total });
            };
            xhr.responseType = "json";
            xhr.onload = () => {
                const body = xhr.response as (Partial<UploadReceipt> & { code?: string }) | null;
                if (xhr.status < 200 || xhr.status >= 300) return reject(new Error(errorMessage(body?.code, xhr.status)));
                const refused = body?.failed?.[0];
                if (refused) return reject(new Error(errorMessage(refused.reason, xhr.status)));
                if (!body?.uploaded) return reject(new Error("Телефон не принял файл"));
                resolve();
            };
            xhr.onerror = () => reject(new Error("Нет соединения с сервером"));
            xhr.send(form);
        });
    }

    /** What the target folder already holds of the batch; nothing when the check itself fails. */
    async function check(list: File[], folderId: number | null): Promise<UploadCheck> {
        try {
            return await api.post<UploadCheck>("/api/upload/check", {
                folderId,
                files: list.map((f) => ({ name: f.name, size: f.size })),
            });
        } catch (e) {
            toasts.error(e instanceof ApiError ? e.message : "Не удалось проверить дубликаты");
            return { duplicates: [], conflicts: [], subfolder: null };
        }
    }

    /**
     * The folder a batch with a cue sheet goes to when the target already holds its names: numbered beside them,
     * the sheet would cut the old image. Undefined when the user cancelled the whole batch.
     */
    async function placeSheets(found: UploadCheck, folderId: number | null): Promise<number | null | undefined> {
        if (found.conflicts.length === 0 || !found.subfolder) return folderId;
        const { parentId, name } = found.subfolder;
        const res = await dialog.open({
            title: `Имена уже заняты: ${found.conflicts.length}`,
            message: `В папке уже есть образ или CUE-лист с такими именами: новый лист привязался бы к чужому образу. Загрузить в новую папку «${name}»?`,
            details: found.conflicts,
            actions: [
                { id: "cancel", label: "Отмена", tone: "plain" },
                { id: "folder", label: "В новую папку", tone: "primary" },
            ],
        });
        if (res.action !== "folder") return undefined;
        try {
            return (await api.post<Folder>("/api/mkdir", { parentId, name })).id;
        } catch (e) {
            toasts.error(e instanceof ApiError ? e.message : "Не удалось создать папку");
            return undefined;
        }
    }

    /** Resolves to the files to send, or null when the user cancelled the whole batch. */
    async function resolveDuplicates(list: File[], found: UploadCheck): Promise<File[] | null> {
        const duplicates = new Set(found.duplicates);
        if (duplicates.size === 0) return list;
        const res = await dialog.open({
            title: `Уже есть в папке: ${duplicates.size}`,
            message: "Эти файлы с тем же именем и размером уже лежат в папке назначения.",
            details: [...duplicates],
            actions: [
                { id: "cancel", label: "Отмена", tone: "plain" },
                { id: "copies", label: "Загрузить копии", tone: "plain" },
                { id: "skip", label: "Пропустить", tone: "primary" },
            ],
        });
        if (res.action === "copies") return list;
        if (res.action === "skip") return list.filter((f) => !duplicates.has(f.name));
        return null;
    }

    async function start(files: FileList | File[] | null, folderId: number | null): Promise<void> {
        if (!files || get(active)) return;
        const all = Array.from(files);
        const supported = all.filter(isUploadable);
        if (supported.length === 0) {
            toasts.error("Можно загружать MP3, FLAC, M4A, AAC, OGG, Opus, WAV и CUE-листы");
            return;
        }
        if (supported.length < all.length) toasts.info(`Пропущено в неподдерживаемых форматах: ${all.length - supported.length}`);
        const sheetsRefused = sheetsAccepted ? 0 : supported.filter(isSheet).length;
        if (sheetsRefused) {
            toasts.info(`CUE-листы не отправлены (${sheetsRefused}): без доступа ко всем файлам телефон их не сохранит`);
        }
        // Sheets last, so the images they cut are already on the phone when they land.
        const accepted = supported.filter((f) => sheetsAccepted || !isSheet(f));
        const audio = accepted
            .filter((f) => f.size <= MAX_UPLOAD_BYTES)
            .sort((a, b) => Number(isSheet(a)) - Number(isSheet(b)));
        if (audio.length < accepted.length) toasts.info(`Больше 2 ГБ, не отправлено: ${accepted.length - audio.length}`);
        if (audio.length === 0) return;

        active.set(true);
        const found = await check(audio, folderId);
        const target = await placeSheets(found, folderId);
        // A new folder holds nothing yet, so nothing in it can be a duplicate.
        const toSend = target === undefined ? null : target === folderId ? await resolveDuplicates(audio, found) : audio;
        if (target === undefined || toSend === null) {
            active.set(false);
            return;
        }
        const sending = new Set(toSend);
        const skipped = audio.length - toSend.length;
        if (hideTimer) clearTimeout(hideTimer);
        items.set(
            audio.map((f) => ({
                name: f.name,
                size: f.size,
                progress: 0,
                status: sending.has(f) ? ("queued" as const) : ("skipped" as const),
            })),
        );

        let ok = 0;
        let fail = 0;
        let lastError = "";
        for (let i = 0; i < audio.length; i++) {
            if (!sending.has(audio[i])) continue;
            patch(i, { status: "uploading" });
            try {
                await one(audio[i], i, target);
                patch(i, { status: "done", progress: 1 });
                ok++;
            } catch (e) {
                lastError = e instanceof Error ? e.message : "";
                patch(i, { status: "error", error: lastError });
                fail++;
            }
        }
        active.set(false);
        const skippedNote = skipped ? ` · пропущено: ${skipped}` : "";
        if (ok > 0) toasts.success(`Загружено: ${ok}${fail ? ` · ошибок: ${fail}` : ""}${skippedNote}`);
        else if (fail === 1) toasts.error(`Не удалось загрузить: ${lastError}`);
        else if (fail > 0) toasts.error(`Не удалось загрузить (${fail})`);
        else if (skipped > 0) toasts.info(`Все файлы уже есть в папке${skippedNote}`);
        if (ok > 0) onComplete?.();
        // Failures stay on screen until the next batch replaces them.
        if (fail === 0) hideTimer = setTimeout(() => !get(active) && items.set([]), HIDE_AFTER_MS);
    }

    return {
        subscribe: summary.subscribe,
        start,
        dismiss: (): void => {
            if (!get(active)) items.set([]);
        },
        setOnComplete: (fn: () => void): void => {
            onComplete = fn;
        },
        /** The phone keeps a cue sheet only with access to all files, which `/api/status` reports. */
        setSheetsAccepted: (accepted: boolean): void => {
            sheetsAccepted = accepted;
        },
    };
}

export const uploads = createUploads();
