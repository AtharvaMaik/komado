<div align="center">

<img src="./.github/assets/logo.png" alt="Komado logo" width="112"/>

# Komado

**Manga and books in one calm reader for Android.**

<img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" alt="The library" width="23%"/>
<img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" alt="The library as folders" width="23%"/>
<img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" alt="The page of an entry, in the colors of its cover" width="23%"/>
<img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" alt="A book being read aloud" width="23%"/>

</div>

Komado (小窓) means "small window" in Japanese. It needs Android 8.0 or higher.

## Read manga

- **Zenless reader**: loads the chapter you open and the next one in full, moves between them without a break, and deletes pages once you're past them. Turn it on at the top of the More tab; it works with every reading mode.
- Right to left, left to right, vertical and long strip reading, with auto scroll.
- Sources come as extensions, which you add yourself.
- Download chapters, or read your own files.
- Keep your progress in step with MangaBaka, MyAnimeList, AniList, Kitsu, MangaUpdates, Shikimori, Bangumi and Hikka.

## Read books

- Open EPUB files from your phone, or import a whole folder of them.
- Find free books from Project Gutenberg and Standard Ebooks, or add your own OPDS catalog.
- Choose the font, spacing, layout, and any text and page color. Add your own TTF or OTF fonts.
- Highlight, take notes, bookmark, and search in the book.
- Have a book read aloud, with the sentence highlighted and a sleep timer.
- Progress is one small number in the corner. Tap it for pages and time left.

## Keep it tidy

- Folders inside folders for your library.
- The Calm look, with light, dark and cover-colored pages.
- Backups that hold your library, progress, highlights and notes.

## Move from Mihon

Komado is a separate app and starts empty. To bring your library over:

1. In Mihon, go to **More → Data and storage → Create backup**. Tick **Include sensitive settings** to keep your tracker logins, and keep that file to yourself.
2. In Komado, choose the same storage folder as before to keep your downloads.
3. Restore the backup, then check your library before you remove the old app.

Fonts you added and passwords of book catalogs aren't in the backup, so add those again.

## Build it

You need a JDK and the Android SDK.

```shell
./gradlew assembleRelease
```

The APKs land in `app/build/outputs/apk/release`. Komado only checks for updates when it's built with `-Pupdate-repo=<owner>/<name>`, the GitHub repository to look for releases in.

See the [contributing guide](./CONTRIBUTING.md) to work on the code.

## Credits

Komado is a modified version of [Mihon](https://github.com/mihonapp/mihon), which continues Tachiyomi. Most of what makes it work was written by their contributors. Komado isn't affiliated with or supported by Mihon, so please don't take questions about Komado to them.

Books are shown with [Readium](https://github.com/readium/kotlin-toolkit).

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
