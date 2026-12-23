# Changelog

All notable changes to Komado are listed here.

Komado starts from Mihon v0.21.3 and the unreleased work that followed it. For what came before, see [Mihon's changelog](https://github.com/mihonapp/mihon/blob/main/CHANGELOG.md).

The format is a modified version of [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

## [v0.21.7] - 2026-12-23
### Added
- Pick how the pages of a book turn: slide, cover, a curling page, fade or none. With cover, curl and fade the page follows your finger until you let go
- Scroll through a whole book without stopping: at the end of a chapter keep going and the next one follows, and pressing a page key moves on by a screen
- See how to read the first time you open a manga, a manhwa or a book. Settings → Reader shows it again
- Get a reminder of what you read last when you come back to a book after two days or more
- Share a highlight as a picture, set in the font and colors of the book
- Have the page of a book warm up by itself in the evening, from the colors in its Aa menu

### Changed
- Books start with smaller text. If you picked a size yourself, it stays

### Fixed
- Books: scrolling hands-free saves the right place
- Books: the first key pressed after touching the page no longer jumps to a link

## [v0.21.6] - 2026-12-23
### Added
- Search Ocean of PDF in Browse → Books, see covers and download EPUBs straight into your library.

## [v0.21.5] - 2026-12-22
### Added
- Run older extensions, which v0.21.3 and v0.21.4 refused

## [v0.21.4] - 2026-12-22
### Changed
- Tell you when a new version of Komado is out
- Sign the app with Komado's own key. To move from v0.21.3, make a backup, uninstall it, install this version and restore the backup. Later versions install over this one

## [v0.21.3] - 2026-12-22
### Added
- Books: reading statistics, a "Notes and highlights" screen with export, book places, notes and reading time in backups, and more fonts in the book reader: Roboto, Carlito, Gelasio, Garamond and your own TTF or OTF files. Books with notes stay in the app when their file goes missing
- Open EPUB files from your phone: tap one in a file manager or share it to Komado to start reading, or import several files or a whole folder at once from the library menu, an empty library or Browse → Books
- Have books read aloud while the sentence is highlighted and the pages turn, also with the screen off, with speed, voice and a sleep timer, and scroll or turn pages hands-free, set the brightness and warmth of the page, follow along with a reading ruler, and look up selected text on Wikipedia
- Rework the book reader: a single quiet progress number that opens into a card, menus in the colors of the page, an "Aa" sheet with fonts, spacing, layout and freely picked text and page colors, search in the book, bookmarks, highlights and notes, and moving to the next book of an entry
- Add the "Calm" look, the default theme for new installs: large titles that shrink as you scroll, a floating tab bar, settings in rounded groups, segmented tabs, rounder sheets and gentler animations, with "Show tab labels" and "Start screen" options under Settings → Appearance
- Add nested folders to the library: categories can hold sub-folders, and with "Show categories as folders" in the library's display settings the library opens as folder tiles you tap into, with a path bar to go back up and "Move to folder" for selected entries. Global update, auto-download and delete settings on a category also cover the folders inside it
- Read EPUB books with text in a new book reader with a table of contents, font, spacing, theme and page or scroll settings, show the cover the book declares, and add EPUB files to the library from the library menu with "Import EPUB"
- Find and download free books from a new "Books" section in Browse, with Project Gutenberg and Standard Ebooks included and room to add your own OPDS catalogs
- Add customization: colors from the cover on the entry page and in the reader's menus, wide covers shown whole on the entry page (Settings → Appearance), cover corners, grid spacing and a left or right continue reading button in the library's display settings, "Hide from library" for categories in category management, and a "Match page" reader background that takes its color from the page's edges
- Add a "Zenless reader" switch at the top of the More tab that works with any reading mode: it loads the chapter you open and the next one in full, goes between chapters without the transition screen, reads full screen without the page number, and deletes pages once you're past them and when you leave the reader

### Changed
- Rename the app to Komado, with a new logo and its own app ID. It installs next to Mihonz as a separate app, so bring your library over with a backup
- Send no usage data or crash reports, and only look for app updates when built with a repository to check

### Removed
- Remove "Support Us", the donation message and the links to Mihon's website, help pages and social media

### Fixed
- Keep reader settings the same everywhere: the default reading mode and rotation can be changed while reading, books follow the same page animation, volume key and screen on switches, and Settings → Reader → Book pages holds everything from a book's Aa menu
- Keep the page when the reading mode or rotation is changed in incognito mode
- Keep the progress of a local entry when its folder can't be opened during a refresh, and of a renamed EPUB with the same title inside
