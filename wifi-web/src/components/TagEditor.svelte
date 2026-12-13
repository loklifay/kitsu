<script lang="ts">
    import { onMount } from "svelte";
    import { FileText, Globe, ImageUp, LoaderCircle } from "@lucide/svelte";
    import { api, ApiError } from "../lib/api";
    import type { Track } from "../lib/types";
    import { toasts } from "../stores/toasts";
    import Modal from "./Modal.svelte";
    import Artwork from "./Artwork.svelte";

    interface TagFields {
        title?: string | null;
        artist?: string | null;
        album?: string | null;
        albumArtist?: string | null;
        year?: number | null;
        genre?: string | null;
        trackNumber?: number | null;
        discNumber?: number | null;
        /** Keyed by the app's ExtendedTag names; on save only the changed ones, a blank one clearing the tag. */
        extended?: Record<string, string>;
        /** Found by a confident MusicBrainz match; written with the save unless dropped. */
        musicBrainz?: MusicBrainzIds | null;
    }

    interface MusicBrainzIds {
        recordingId?: string | null;
        releaseTrackId?: string | null;
        releaseId?: string | null;
        releaseGroupId?: string | null;
        artistIds?: string[];
    }

    interface ExtendedField {
        key: string;
        label: string;
        numeric?: boolean;
        /** Usually the same across an album: the batch editor offers these. */
        albumWide?: boolean;
    }

    const EXTENDED: ExtendedField[] = [
        { key: "COMPOSER", label: "Композитор", albumWide: true },
        { key: "LYRICIST", label: "Автор текста" },
        { key: "CONDUCTOR", label: "Дирижёр", albumWide: true },
        { key: "ORCHESTRA", label: "Оркестр", albumWide: true },
        { key: "WORK", label: "Произведение", albumWide: true },
        { key: "MOVEMENT", label: "Часть" },
        { key: "MOVEMENT_NUMBER", label: "№ части", numeric: true },
        { key: "MOVEMENT_COUNT", label: "Из", numeric: true },
        { key: "BPM", label: "BPM", numeric: true },
        { key: "TITLE_SORT", label: "Название для сортировки" },
        { key: "ARTIST_SORT", label: "Исполнитель для сортировки" },
        { key: "ALBUM_SORT", label: "Альбом для сортировки", albumWide: true },
        { key: "ALBUM_ARTIST_SORT", label: "Исполнитель альбома для сортировки", albumWide: true },
        { key: "COMPOSER_SORT", label: "Композитор для сортировки" },
    ];

    let { tracks, onClose, onSaved }: { tracks: Track[]; onClose: () => void; onSaved: () => void } = $props();

    const batch = $derived(tracks.length > 1);
    const single = $derived(tracks[0]);
    /** A cue track's tags live in its sheet, and the cover and the file name are the whole image's. */
    const sheetEdit = $derived(tracks.some((t) => t.cue));

    const BLANK = {
        title: "",
        artist: "",
        album: "",
        albumArtist: "",
        year: "",
        genre: "",
        trackNumber: "",
        discNumber: "",
    };
    // The title, the artist and the track and disc numbers cannot be emptied.
    let form = $state({ ...BLANK });
    let initial = { ...BLANK };
    let extended = $state<Record<string, string>>({});
    let initialExtended: Record<string, string> = {};
    let moreOpen = $state(false);
    let musicBrainz = $state<MusicBrainzIds | null>(null);
    /** What MusicBrainz offered when nothing matched the fields; picking one fills them. */
    let choices = $state<TagFields[]>([]);
    const musicBrainzParts = $derived(
        musicBrainz
            ? [
                  musicBrainz.recordingId && "запись",
                  musicBrainz.artistIds?.length && "исполнитель",
                  musicBrainz.releaseId && "релиз",
              ].filter(Boolean)
            : [],
    );
    let fromFileName = $state<TagFields | null>(null);
    let loading = $state(true);
    let busy = $state(false);
    let coverPreview = $state<string | null>(null);
    let coverData: string | null = null;
    let coverInput = $state<HTMLInputElement | null>(null);

    const text = (v: string | number | null | undefined): string => (v === null || v === undefined ? "" : String(v));
    /** A cue track's sheet has a line for the composer and none for the rest. */
    const extendedFields = $derived(
        EXTENDED.filter((f) => (batch ? f.albumWide : !sheetEdit || f.key === "COMPOSER")),
    );
    const extendedFilled = $derived(extendedFields.filter((f) => (extended[f.key] ?? "").trim()).length);
    const num = (v: string): number | null => {
        const n = Number.parseInt(v, 10);
        return Number.isFinite(n) ? n : null;
    };

    function fill(fields: TagFields, onlyEmpty = false): void {
        for (const key of Object.keys(form) as (keyof typeof form)[]) {
            const value = text(fields[key]);
            if (value && (!onlyEmpty || !form[key])) form[key] = value;
        }
    }

    onMount(() => {
        if (batch) {
            loading = false;
            return;
        }
        void (async () => {
            try {
                const res = await api.get<{ fields: TagFields; fileName: string; fromFileName: TagFields }>(
                    `/api/tags/${single.id}`,
                );
                fill(res.fields);
                initial = { ...form };
                initialExtended = { ...(res.fields.extended ?? {}) };
                extended = { ...initialExtended };
                moreOpen = Object.keys(initialExtended).length > 0;
                fromFileName = res.fromFileName;
            } catch (e) {
                toasts.error(e instanceof ApiError ? e.message : "Не удалось прочитать теги");
                onClose();
            } finally {
                loading = false;
            }
        })();
        return () => coverPreview && URL.revokeObjectURL(coverPreview);
    });

    async function lookup(): Promise<void> {
        busy = true;
        try {
            const q = new URLSearchParams({ title: form.title, artist: form.artist, album: form.album });
            const res = await api.get<{ fields?: TagFields | null; choices?: TagFields[] }>(`/api/tags/lookup?${q}`);
            if (res.fields) {
                apply(res.fields);
            } else {
                choices = res.choices ?? [];
            }
        } catch (e) {
            toasts.error(e instanceof ApiError && e.status === 404 ? "MusicBrainz ничего не нашёл" : "Поиск не удался");
        } finally {
            busy = false;
        }
    }

    function apply(found: TagFields): void {
        fill(found);
        if (found.musicBrainz && !sheetEdit) musicBrainz = found.musicBrainz;
        toasts.success("Теги подставлены из MusicBrainz");
    }

    function pick(choice: TagFields): void {
        choices = [];
        apply(choice);
    }

    function pickCover(e: Event): void {
        const file = (e.currentTarget as HTMLInputElement).files?.[0];
        if (!file) return;
        if (coverPreview) URL.revokeObjectURL(coverPreview);
        coverPreview = URL.createObjectURL(file);
        const reader = new FileReader();
        reader.onload = () => {
            const result = String(reader.result ?? "");
            coverData = result.slice(result.indexOf(",") + 1);
        };
        reader.readAsDataURL(file);
    }

    /** Blank clears the tag, so it is sent only for a field emptied here. */
    function clearable(key: "album" | "albumArtist" | "genre"): string | undefined {
        return form[key].trim() || (!batch && initial[key].trim() ? "" : undefined);
    }

    /** Null clears the tag; an invalid number changes nothing. */
    function year(): number | null | undefined {
        return num(form.year) ?? (!batch && !form.year.trim() && initial.year ? null : undefined);
    }

    function payload(): TagFields {
        return {
            title: form.title,
            artist: form.artist,
            album: clearable("album"),
            albumArtist: clearable("albumArtist"),
            year: year(),
            genre: clearable("genre"),
            trackNumber: num(form.trackNumber),
            discNumber: num(form.discNumber),
            extended: changedExtended(),
            musicBrainz: batch ? null : musicBrainz,
        };
    }

    /** One track: what differs from the file, emptied ones as blanks. Many: what was typed, blanks kept. */
    function changedExtended(): Record<string, string> {
        const changed: Record<string, string> = {};
        for (const { key } of extendedFields) {
            const value = (extended[key] ?? "").trim();
            if (batch ? value !== "" : value !== (initialExtended[key] ?? "").trim()) changed[key] = value;
        }
        return changed;
    }

    async function save(e?: SubmitEvent): Promise<void> {
        e?.preventDefault();
        if (busy) return;
        busy = true;
        try {
            if (batch) {
                const fields = payload();
                const res = await api.post<{ succeeded: number; total: number }>("/api/tags/batch", {
                    trackIds: tracks.map((t) => t.id),
                    fields: { ...fields, title: null, trackNumber: null, discNumber: null },
                });
                toasts.success(`Теги обновлены: ${res.succeeded} из ${res.total}`);
            } else {
                await api.post(`/api/tags/${single.id}`, { fields: payload(), cover: coverData });
                toasts.success("Теги сохранены");
            }
            onSaved();
            onClose();
        } catch (err) {
            toasts.error(err instanceof ApiError ? err.message : "Не удалось сохранить");
        } finally {
            busy = false;
        }
    }
</script>

<Modal title={batch ? `Теги: ${tracks.length} трек(ов)` : "Редактор тегов"} {onClose} width={batch ? 460 : 620}>
    {#if loading}
        <div class="loading"><LoaderCircle size={20} class="spin" /></div>
    {:else}
        <form id="tag-form" class="layout" class:batch onsubmit={save}>
            {#if !batch}
                <div class="cover">
                    {#if coverPreview}
                        <img src={coverPreview} alt="" />
                    {:else}
                        <Artwork id={single.id} hasArt={single.hasArt} size={148} radius={12} />
                    {/if}
                    {#if !single.cue}
                        <button type="button" class="soft" onclick={() => coverInput?.click()}><ImageUp size={15} /> Обложка</button>
                        <input bind:this={coverInput} type="file" accept="image/*" hidden onchange={pickCover} />
                    {/if}
                </div>
            {/if}
            <div class="fields">
                {#if sheetEdit}
                    <p class="hint">
                        Теги трека CUE пишутся в его лист. Альбом, исполнитель альбома, жанр, год и диск — общие для
                        всех треков листа.
                    </p>
                {/if}
                {#if batch}
                    <p class="hint">Пустые поля не меняются. Название и номера у каждого трека свои.</p>
                {:else}
                    <label class="wide">Название<input bind:value={form.title} /></label>
                {/if}
                <label class="wide">Исполнитель<input bind:value={form.artist} /></label>
                <label class="wide">Альбом<input bind:value={form.album} /></label>
                <label class="wide">Исполнитель альбома<input bind:value={form.albumArtist} /></label>
                <label>Жанр<input bind:value={form.genre} /></label>
                <label>Год<input bind:value={form.year} inputmode="numeric" /></label>
                {#if !batch}
                    <label>№ трека<input bind:value={form.trackNumber} inputmode="numeric" readonly={!!single.cue} /></label>
                    <label>№ диска<input bind:value={form.discNumber} inputmode="numeric" /></label>
                {/if}
                {#if choices.length}
                    <div class="choices">
                        <p class="hint">Точного совпадения нет — какая это запись?</p>
                        {#each choices as choice, i (i)}
                            <button type="button" class="choice" onclick={() => pick(choice)}>
                                <span>{[choice.title, choice.artist].filter(Boolean).join(" — ")}</span>
                                <small>{[choice.album, choice.year].filter(Boolean).join(" · ")}</small>
                            </button>
                        {/each}
                        <button type="button" class="plain" onclick={() => (choices = [])}>Отмена</button>
                    </div>
                {/if}
                {#if musicBrainz}
                    <p class="mbid">
                        <span>Будут записаны MusicBrainz ID: {musicBrainzParts.join(", ")}</span>
                        <button type="button" class="plain" title="Не записывать" onclick={() => (musicBrainz = null)}>✕</button>
                    </p>
                {/if}
                <details class="more" bind:open={moreOpen}>
                    <summary>Ещё теги{extendedFilled > 0 ? ` · ${extendedFilled}` : ""}</summary>
                    <div class="more-fields">
                        {#each extendedFields as field (field.key)}
                            <label class:wide={!field.numeric}>
                                {field.label}
                                <input
                                    value={extended[field.key] ?? ""}
                                    oninput={(e) => (extended[field.key] = (e.currentTarget as HTMLInputElement).value)}
                                    inputmode={field.numeric ? "numeric" : undefined}
                                />
                            </label>
                        {/each}
                    </div>
                </details>
            </div>
        </form>
    {/if}
    {#snippet footer()}
        {#if !batch}
            <button class="plain" type="button" disabled={busy || !fromFileName || !!single.cue} onclick={() => fromFileName && fill(fromFileName)}>
                <FileText size={15} /> Из имени файла
            </button>
            <button class="plain" type="button" disabled={busy} onclick={lookup}><Globe size={15} /> MusicBrainz</button>
            <span class="grow"></span>
        {/if}
        <button class="plain" type="button" onclick={onClose}>Отмена</button>
        <button class="primary" type="submit" form="tag-form" disabled={busy || loading}>
            {#if busy}<LoaderCircle size={15} class="spin" />{/if} Сохранить
        </button>
    {/snippet}
</Modal>

<style>
    .loading {
        display: grid;
        place-items: center;
        padding: 40px;
        color: var(--fg-muted);
    }
    .layout {
        display: grid;
        grid-template-columns: 148px 1fr;
        gap: 18px;
        align-items: start;
    }
    .layout.batch {
        grid-template-columns: 1fr;
    }
    .cover {
        display: flex;
        flex-direction: column;
        gap: 10px;
    }
    .cover img {
        width: 148px;
        height: 148px;
        object-fit: cover;
        border-radius: 12px;
    }
    .soft {
        border: none;
        background: var(--bg-elev-3);
        color: var(--fg-soft);
        border-radius: 999px;
        padding: 7px 12px;
        font-size: 0.8rem;
    }
    .fields {
        display: grid;
        grid-template-columns: 1fr 1fr;
        gap: 10px 12px;
    }
    label {
        display: flex;
        flex-direction: column;
        gap: 4px;
        font-size: 0.72rem;
        color: var(--fg-muted);
    }
    label.wide,
    .hint {
        grid-column: 1 / -1;
    }
    .hint {
        margin: 0 0 4px;
        font-size: 0.8rem;
        color: var(--fg-muted);
    }
    input {
        border: none;
        background: var(--bg-elev-3);
        padding: 9px 11px;
        font-size: 0.88rem;
    }
    input:focus {
        box-shadow: 0 0 0 2px var(--accent-soft);
    }
    .grow {
        flex: 1;
    }
    .choices {
        grid-column: 1 / -1;
        display: flex;
        flex-direction: column;
        gap: 6px;
    }
    .choice {
        display: flex;
        flex-direction: column;
        align-items: flex-start;
        gap: 2px;
        border: none;
        border-radius: 10px;
        background: var(--bg-elev-3);
        padding: 8px 12px;
        text-align: left;
        color: inherit;
        cursor: pointer;
    }
    .choice small {
        color: var(--fg-muted);
    }
    .mbid {
        grid-column: 1 / -1;
        display: flex;
        align-items: center;
        gap: 8px;
        margin: 0;
        padding: 6px 6px 6px 12px;
        border-radius: 10px;
        background: var(--bg-elev-3);
        font-size: 0.8rem;
        color: var(--fg-muted);
    }
    .mbid span {
        flex: 1;
    }
    .more {
        grid-column: 1 / -1;
        margin-top: 4px;
    }
    .more summary {
        cursor: pointer;
        font-size: 0.8rem;
        color: var(--fg-soft);
        padding: 4px 0;
    }
    .more-fields {
        display: grid;
        grid-template-columns: 1fr 1fr 1fr;
        gap: 10px 12px;
        margin-top: 8px;
    }
    .more-fields label.wide {
        grid-column: 1 / -1;
    }
    @media (max-width: 620px) {
        .layout {
            grid-template-columns: 1fr;
        }
        .cover {
            flex-direction: row;
            align-items: end;
        }
    }
</style>
