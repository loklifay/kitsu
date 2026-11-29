<div align="center">

<img src=".github/logo-light.png" width="128" height="128" alt="Kitsu">

# Kitsu

**Музыкальный плеер для файлов, которые действительно ваши.**<br>
Локальная библиотека, бережный звук, без аккаунта и облака посередине.

[![Latest release](https://img.shields.io/github/v/release/loklifay/kitsu?style=for-the-badge&labelColor=2f2f36&include_prereleases&label=release&color=8b5cf6)](https://github.com/loklifay/kitsu/releases/latest)
[![License: GPL-3.0-or-later](https://img.shields.io/badge/license-GPL--3.0--or--later-f97316?style=for-the-badge&labelColor=2f2f36)](LICENSE)
![Android 8+](https://img.shields.io/badge/Android-8%2B-3DDC84?style=for-the-badge&labelColor=2f2f36&logo=android&logoColor=white)
<br>
[![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Media3](https://img.shields.io/badge/Media3-34A853?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com/media/media3)

[**Скачать**](#скачать) · [Возможности](#что-умеет) · [Форматы](#форматы) · [Приватность](#приватность)

[English](README.md) · **Русский**

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/preview-dark.webp">
  <img src=".github/preview-light.webp" width="100%" alt="Kitsu: главная, альбомы, альбом и плеер">
</picture>

</div>

---

## <picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/sparkles.svg"><img src=".github/icons/light/sparkles.svg" width="24" height="24" align="absmiddle" alt=""></picture>&nbsp;Что умеет

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/sliders-horizontal.svg"><img src=".github/icons/light/sliders-horizontal.svg" width="18" height="18" align="top" alt=""></picture> **Звук под себя**<br>
Параметрический эквалайзер с любым числом полос, профили наушников AutoEQ и три профиля вывода: полная обработка в 32-битном float, чистый путь, где звук декодера не трогается, или аппаратное декодирование ради экономии батареи.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/gauge.svg"><img src=".github/icons/light/gauge.svg" width="18" height="18" align="top" alt=""></picture> **Ровная громкость**<br>
Читает теги ReplayGain и R128, файлы без них измеряет сам (EBU R128) и может записать результат обратно в теги.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/blend.svg"><img src=".github/icons/light/blend.svg" width="18" height="18" align="top" alt=""></picture> **Переходы без швов**<br>
Gapless и кроссфейд, а умный режим оставляет альбом, играющий по порядку, бесшовным и не тратит переход на тишину в конце трека.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/library.svg"><img src=".github/icons/light/library.svg" width="18" height="18" align="top" alt=""></picture> **Большая библиотека — не проблема**<br>
Десятки тысяч треков по альбомам, артистам, жанрам, композиторам или дереву папок. CUE-листы делят образ диска на настоящие треки, а у трека может быть несколько артистов.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/mic-vocal.svg"><img src=".github/icons/light/mic-vocal.svg" width="18" height="18" align="top" alt=""></picture> **Синхронные тексты**<br>
Из файла, из `.lrc` рядом с ним или из LRCLIB — прямо в плеере. Можно написать свой текст, сдвинуть тайминг для трека и опубликовать в LRCLIB.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/tag.svg"><img src=".github/icons/light/tag.svg" width="18" height="18" align="top" alt=""></picture> **Редактирует теги**<br>
Редактор тегов для одного трека и для целого выделения, с обложками. Недостающее дозаполняется из MusicBrainz.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/scissors.svg"><img src=".github/icons/light/scissors.svg" width="18" height="18" align="top" alt=""></picture> **Обрезает треки**<br>
Отрежьте длинное вступление или скрытый трек, теги останутся на месте.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/list-music.svg"><img src=".github/icons/light/list-music.svg" width="18" height="18" align="top" alt=""></picture> **Плейлисты, которые собираются сами**<br>
Умные плейлисты по правилам, импорт и экспорт M3U, M3U8 и PLS.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/wifi.svg"><img src=".github/icons/light/wifi.svg" width="18" height="18" align="top" alt=""></picture> **Передача по Wi-Fi**<br>
Загружайте музыку и управляйте ею из браузера в той же сети, вход по PIN-коду.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/cast.svg"><img src=".github/icons/light/cast.svg" width="18" height="18" align="top" alt=""></picture> **Играет и не только на телефоне**<br>
Chromecast, Android Auto, виджеты, плитки быстрых настроек и Always-on Display.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/headphones.svg"><img src=".github/icons/light/headphones.svg" width="18" height="18" align="top" alt=""></picture> **Помнит ваши наушники**<br>
Настройки для каждого устройства вывода, переназначаемые кнопки гарнитуры и жесты, когда телефон в кармане.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/radio.svg"><img src=".github/icons/light/radio.svg" width="18" height="18" align="top" alt=""></picture> **Радио и потоки**<br>
Интернет-радио и прямые ссылки на аудио — рядом с библиотекой.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/chart-column.svg"><img src=".github/icons/light/chart-column.svg" width="18" height="18" align="top" alt=""></picture> **Статистика прослушиваний**<br>
Что вы слушаете чаще всего — на самом устройстве, и по желанию скробблинг в ListenBrainz.

Интерфейс — на русском и английском.

## <picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/file-music.svg"><img src=".github/icons/light/file-music.svg" width="24" height="24" align="absmiddle" alt=""></picture>&nbsp;Форматы

| Вид | Форматы |
| --- | --- |
| Lossy | MP3, AAC (`.m4a`, `.aac`), Ogg Vorbis, Opus |
| Lossless | FLAC, WAV, до 32 бит / 384 кГц |
| Плейлисты | M3U, M3U8, PLS |
| Тексты | LRC, Enhanced LRC |
| Образы дисков | CUE рядом с образом или встроенный во FLAC |

AIFF, WMA, APE и ALAC не поддерживаются: у Media3 нет для них экстрактора.

## <picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/download.svg"><img src=".github/icons/light/download.svg" width="24" height="24" align="absmiddle" alt=""></picture>&nbsp;Скачать

Сборки — на странице [Releases](https://github.com/loklifay/kitsu/releases/latest). Нужен Android 8.0 или
новее на телефоне или планшете с ARM. Каждый релиз собирает и подписывает GitHub Actions из его тега,
рядом с APK лежат `SHA256SUMS.txt` и R8 mapping.

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/hammer.svg"><img src=".github/icons/light/hammer.svg" width="18" height="18" align="absmiddle" alt=""></picture>&nbsp;<b>Сборка из исходников</b></summary>

<br>

Нужен Android SDK. JDK, на котором работает Gradle (21), он скачивает сам.

```sh
git clone https://github.com/loklifay/kitsu
cd kitsu
./gradlew :app:assembleDebug
```

Release-сборка подписывается из Gradle-свойств `KITSU_RELEASE_*` (или локального `.env`) и без них не
собирается.

Каждое изменение должно проходить `./gradlew :app:compileDebugKotlin :app:ktlintCheck :app:detekt :app:testDebugUnitTest`.
Страница передачи по Wi-Fi лежит в `wifi-web/` и собирается [Bun](https://bun.sh):
`bun install`, затем `bun run embed` кладёт её в ресурсы приложения.

</details>

## <picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/shield-check.svg"><img src=".github/icons/light/shield-check.svg" width="24" height="24" align="absmiddle" alt=""></picture>&nbsp;Приватность

В Kitsu нет учётных записей, аналитики и рекламы. Библиотека, история прослушиваний, статистика и
настройки остаются на устройстве. В сеть приложение выходит только чтобы:

- искать обложки в iTunes, Deezer и MusicBrainz и дозаполнять теги из MusicBrainz, если вы это
  включили, — уходят имя исполнителя, название альбома или трека
- искать тексты в LRCLIB по названию, исполнителю, альбому и длительности, если у трека нет своего,
  а синхронизированный вами текст публиковать, только когда вы об этом попросите
- скробблить в ListenBrainz, если вы это включили и ввели токен
- играть добавленные вами радиостанции и ссылки.

Передача по Wi-Fi и Chromecast раздают ваши файлы только в вашей локальной сети и только пока работают.
Резервная копия настроек никогда не содержит токен ListenBrainz и PIN Wi-Fi.

## <picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/activity.svg"><img src=".github/icons/light/activity.svg" width="24" height="24" align="absmiddle" alt=""></picture>&nbsp;Статус

Kitsu разрабатывает один человек, и проверен он на небольшом числе устройств. Шероховатости будут —
пожалуйста, [сообщайте о них](https://github.com/loklifay/kitsu/issues/new/choose). Журнал, который
просит форма, — в Настройки › Расширенные › Логи. Pull request'ы принимаются редко, поэтому сначала
откройте issue, см. [CONTRIBUTING.md](CONTRIBUTING.md). Уязвимости — через [SECURITY.md](SECURITY.md),
не в трекер. Что изменилось в каждом релизе, написано в его заметках на странице
[Releases](https://github.com/loklifay/kitsu/releases).

## <picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/scale.svg"><img src=".github/icons/light/scale.svg" width="24" height="24" align="absmiddle" alt=""></picture>&nbsp;Лицензия

Copyright © 2026 loklifay. Kitsu — свободная программа под
[GNU General Public License v3.0 или более поздней](LICENSE), с дополнительным разрешением на связывание
с Google Play services ради Chromecast, см. [NOTICE](NOTICE). Вклад принимается на условиях
[Contributor License Agreement](CLA.md), см. [CONTRIBUTING.md](CONTRIBUTING.md).

---

<div align="center">
<sub>Сделано на Kotlin, Compose и Media3 — для тех, кто всё ещё хранит музыку в файлах.<br>
Если Kitsu хорошо играет вашу библиотеку, ⭐ поможет другим его найти.</sub>
</div>
