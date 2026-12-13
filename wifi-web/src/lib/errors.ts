// The server answers failures with a stable code and no prose, so the wording lives here, the
// only place that knows what language the page is written in.
const MESSAGES: Record<string, string> = {
    too_many_attempts: "Слишком много попыток, подождите",
    invalid_pin: "Неверный PIN",
    needs_all_files_access: "Нужен доступ ко всем файлам",
    bad_request: "Некорректный запрос",
    bad_name: "Некорректное имя",
    mkdir_failed: "Не удалось создать папку",
    rename_failed: "Не удалось переименовать",
    upload_rejected: "Отклонён",
    upload_too_large: "Файл больше 2 ГБ",
    folder_edit_failed: "Не удалось изменить папку",
    scan_running: "Идёт сканирование библиотеки — попробуйте, когда оно закончится",
    app_folder: "Папку Kitsu переименовать нельзя: в неё идут загрузки",
    folder_leaves_library:
        "С таким именем папка пропадёт из библиотеки: его скрывают настройки сканирования на телефоне. Выберите другое",
    needs_consent: "Файл защищён: дайте Kitsu доступ ко всем файлам на телефоне",
    not_found: "Трек не найден",
    invalid_image: "Не удалось прочитать картинку",
    write_failed: "Не удалось записать файл",
    trim_nothing_left: "После обрезки ничего не остаётся",
    trim_unsupported: "Этот формат нельзя обрезать",
    trim_tags_not_copied: "Теги не удалось перенести, поэтому файл не заменён. Сохраните копию",
};

/** Falls back to the HTTP status when the server sends a code this build does not know. */
export function errorMessage(code: string | undefined, status: number): string {
    return (code && MESSAGES[code]) || `Ошибка ${status}`;
}
