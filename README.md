<div align="center">

<img src="./.github/assets/logo.png" alt="Komado logo" width="104"/>

# Komado

**Manga and books in one calm reader for Android.**

Komado is a free, open source manga reader and EPUB reader. It keeps both in one library, loads chapters before you reach them, and stays out of the way while you read.

[![Android 8.0+](https://img.shields.io/badge/Android-8.0+-E2577F?logo=android&logoColor=white)](#build-it)
[![Kotlin 2.5](https://img.shields.io/badge/Kotlin-2.5-E2577F?logo=kotlin&logoColor=white)](#how-its-put-together)
[![License: Apache 2.0](https://img.shields.io/badge/License-Apache_2.0-E2577F)](./LICENSE)
[![Build & Test](https://github.com/AtharvaMaik/komado/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/AtharvaMaik/komado/actions/workflows/build.yml)

<a href="https://github.com/AtharvaMaik/komado/releases/latest"><img src="https://img.shields.io/badge/Download_the_APK-E2577F?style=for-the-badge&logo=android&logoColor=white" alt="Download the APK" height="40"/></a>

[Install](#install) | [Manga](#read-manga) | [Books](#read-books) | [Library](#keep-it-tidy) | [Build it](#build-it) | [Move from Mihon](#move-from-mihon) | [Contribute](./CONTRIBUTING.md)

<img src="./.github/assets/demo.webp" alt="A tour of Komado: folders in the library, an entry in the colors of its cover, a comic opened with the Zenless reader, and a book with its progress card, fonts, page colors and reading aloud" width="100%"/>

<sub>Drawn from the app's own screens. The comic is <a href="https://www.peppercarrot.com">Pepper&amp;Carrot</a> by David Revoy, <a href="https://creativecommons.org/licenses/by/4.0/">CC BY 4.0</a>. Komado (小窓) is Japanese for "small window".</sub>

</div>

## Install

Get the APK from [the latest release](https://github.com/AtharvaMaik/komado/releases/latest) and open it on your phone. Take the `arm64-v8a` one for a recent phone, or the one without a type in its name if you're not sure. Android asks you to allow installs from your browser or file manager the first time.

Komado tells you when a new version is out. If you have v0.21.3, make a backup and uninstall it first, since later versions are signed with a different key.

## Read manga

The **Zenless reader** loads the chapter you open and the next one in full, so there's nothing to wait for between them. It hides the page number and the screen between chapters, and clears up behind you.

<img src="./.github/assets/zenless.webp" alt="How the Zenless reader works: this chapter and the next are loaded, and pages are deleted once you're 3 pages past them" width="100%"/>

Turn it on at the top of the **More** tab. It works with every reading mode.

> [!IMPORTANT]
> With the Zenless reader on, chapters you downloaded are deleted too once you've read past them.

- Right to left, left to right, vertical and long strip
- Auto scroll, with its speed in the reader's menu
- Extensions made for Mihon, old and new, from the stores you add
- Chapters to download, or your own files
- Progress kept in step with your tracker

<details>
<summary>Supported trackers</summary>

<br>

MyAnimeList, AniList, MangaBaka, Kitsu, MangaUpdates, Shikimori, Bangumi, Hikka and ComicK. Komga, Kavita and Suwayomi keep their own progress for what you read from your server.

</details>

## Read books

<img src="./.github/assets/books.webp" alt="The book reader: the progress card, the font menu, a rose page, and a sentence highlighted while it's read aloud" width="100%"/>

Your progress is one small number in the corner. Tap it for the pages and time left, or tap **Aa** to change how the book looks.

| | |
|---|---|
| **Text** | 10 fonts and your own TTF or OTF files, with size, weight, line height and spacing |
| **Page** | Pages or scrolling, 7 color themes, or any text and page color you pick |
| **Listening** | Read aloud with a choice of voice, speed and sleep timer, also with the screen off |
| **Notes** | Highlights in 4 colors, notes, bookmarks, search in the book, and export |
| **Books** | Inbuilt EPUB downloader |
| **Hands-free** | Pages that turn or scroll by themselves, and a reading ruler |

Open an EPUB from any file manager, import a whole folder, or find something new under **Browse > Books**. [Project Gutenberg](https://www.gutenberg.org) and [Standard Ebooks](https://standardebooks.org) are built in, and you can add any OPDS catalog, such as one from Calibre-Web, Kavita or Komga.

<img src="./.github/assets/finds.webp" alt="Book catalogs, the page of a free book, notes and highlights, and reading statistics" width="100%"/>

## Keep it tidy

<img src="./.github/assets/library.webp" alt="The library, a folder inside a folder, an entry in the colors of its cover, and the library in dark mode" width="100%"/>

Categories can hold folders, and those can hold more folders. What you set for one, such as automatic updates and downloads, also covers everything inside it. Backups hold your library, progress, highlights and notes.

Komado sends no usage data or crash reports.

## Build it

You need JDK 21 and the Android SDK.

```shell
git clone --filter=blob:none https://github.com/AtharvaMaik/komado.git
cd komado
./gradlew assembleRelease
```

An APK you build is signed with another key, so it won't install over a downloaded one. Make a backup before you switch.

The APKs land in `app/build/outputs/apk/release`. Take the `arm64-v8a` one for a recent phone, or the `universal` one if you're not sure.

<details>
<summary>Sign it, and check for updates</summary>

<br>

Without a key of your own, the APK is signed with your debug key. To use your own, add a `keystore.properties` file next to this README. Git ignores it.

```properties
storeFile=/path/to/your.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

Komado only looks for updates when it's built with the GitHub repository to check:

```shell
./gradlew assembleRelease -Pupdate-repo=<owner>/<name>
```

</details>

## Move from Mihon

Komado is a separate app and starts empty. To bring your library over:

1. In Mihon, go to **More > Data and storage > Create backup**. Tick **Include sensitive settings** to keep your tracker logins, and keep that file to yourself.
2. In Komado, choose the same storage folder as before to keep your downloads.
3. Restore the backup, then check your library before you remove the old app.

Fonts you added and passwords of book catalogs aren't in the backup, so add those again.

## How it's put together

Komado is written in Kotlin with Jetpack Compose and Material 3.

| Module | What's in it |
|---|---|
| `app` | Screens, both readers, downloads and trackers |
| `domain` | Models and what the app can do with them |
| `data` | The SQLDelight database behind `domain` |
| `source-api` | What extensions are built against |
| `source-local` | Manga and EPUB files on your phone |
| `presentation-core`, `presentation-widget` | Shared Compose parts and the home screen widget |
| `i18n` | Every text in the app, with its translations |

Bugs and ideas are welcome in [the issues](https://github.com/AtharvaMaik/komado/issues). Read the [contributing guide](./CONTRIBUTING.md) before you change the code, and see [the changelog](./CHANGELOG.md) for what's new.

## Credits

Komado is a modified version of [Mihon](https://github.com/mihonapp/mihon), which continues Tachiyomi. Most of what makes it work was written by their contributors. Komado isn't affiliated with or supported by Mihon, so please don't take questions about Komado to them.

Books are shown with [Readium](https://github.com/readium/kotlin-toolkit).

The pictures on this page show real works that may be shared:

- Comic covers and pages are from [Pepper&Carrot](https://www.peppercarrot.com) by David Revoy, licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). They're cropped and resized to fit, and some episodes are shown as titles of their own.
- Book covers are from [Standard Ebooks](https://standardebooks.org), which dedicates its work to the public domain.

Neither is affiliated with Komado or endorses it.

## Disclaimer

Komado has no affiliation with the content providers available, and hosts no content.

## License

```
Copyright © 2015 Javier Tomás
Copyright © 2024 Mihon Open Source Project

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
```
