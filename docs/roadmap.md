# finmax after 0.5.0: plan

Status: 0.6.0 and the hotfix 0.6.1 were released on 2026-12-29; 0.7.0 is next. Planned on 2026-12-27. The owner said to start 0.6.0 the same day: round one is the fixes, then the owner tries them on the TV before anything else is built. Test film: Limitless.
Checked: finmax's code and the calls in Jellyfin SDK 1.7.1. No call below has been tried on the server yet. **To test** marks what the first step must prove.

## Rules for every release

- Phone, tablet and TV each get the feature in finmax's own look, or a stated reason why not.
- New rules and decisions go in `core/` as plain Kotlin with tests. Screens and Android parts stay in `app/`.
- Everything new that changes habits gets a switch in Settings.
- Hide what the signed-in account may not do.
- Before release: unit tests, screenshot tests, a run on the real TV and phone, README and notes.
- Tests that change watched state or ratings use one title the owner picks, and put it back.

## 0.6.0, first: fixes the owner asked for (2026-12-27)

Status: A to E are built. The owner approved the carousel, left/right and Home's up/down on the TV. Discover's up/down and the grids that shook sideways were reworked after that and approved on 2026-12-27 ("very good now"). The installer's new compile-profile step hasn't been tried on a device, and the phone hasn't had any of it yet.

These come before every new feature. Causes were found in the code; B, C and D were also seen on the owner's TV with 0.5.0.

### A. Updates
- **Dot on the section.** `BarActions` (TopBar.kt) draws the dot on the Settings icon only. Draw the same dot on "About & updates" in `NavItem`, on the TV and the phone, and on the Install row, all from `Updater.available`.
- **Readable notes.** `UpdateRows` puts the release's raw Markdown into the row's one-line description. Give the notes a block of their own under Install: headings, bold, bullets and links as plain text, in finmax's type. A small parser in `core/` with tests (no library); anything it doesn't know shows as plain text, never as symbols. Long notes must scroll with the remote.

### B. Facts under a film appear at once
- Cause: `FocusSwap` fades the old text out over 300 ms, waits 220 ms, then fades in over 450 ms, and starts again on every press.
- Measured: skimming six films left the space empty for about 1.5 s, and the text was readable only about 0.3 s after the last film had settled.
- Fix: swap the words immediately, with at most a short fade-in (about 120 ms) that never goes back to empty. While skimming, every film shows its text. Same for `RowInfo` when a row is entered (now 510 ms).
- The slow fade was added in 0.4.0 at the owner's request ("smooth fade"), so keep a soft fade only when focus rests, and let the owner judge it on the TV.

### C. Moving around on the TV: quick and fluid
- Causes:
  - Cards (240 ms) and rows (460 ms) run on fixed timings that start slowly, and every press starts again from standstill. The phone uses springs that carry their speed on.
  - Holding Left or Right doesn't glide at all: `RowMotion.moveTo` jumps card by card.
  - Holding Up or Down ignores presses until the running glide ends, one row per 300 ms.
  - The start of a move drops frames: half took over 36 ms, one in ten over 150 ms. The graphics chip needed only 14 to 25 ms, so the time goes into work on the main thread when focus changes.
- Fix, in this order, measuring after each step:
  1. Find that main-thread work with a trace and take it out of the key press (building cards, info text, art requests, saving the focus).
  2. One spring per direction that keeps its speed when the target changes, for cards, rows and the hero. Little or no bounce on the TV.
  3. Held keys: a steady glide that speeds up a little; presses are never swallowed.
  4. The focus ring lands on the new card in the first frame after the press, whatever is still moving.
  5. The same for Movies, Shows, Discover, Search, details pages and Settings.
- Known traps are in CLAUDE.md: cards that resize while scrolling overshoot, skipping rows once crashed Compose.
- Goal: most frames under 33 ms and none over 100 ms in the same skim as before. Compare a recording from before and after, and the owner tries it with the real remote.

### D. Home no longer jumps while it loads
- Cause: `browsing = state.inRows || slide == null`. Until the featured films arrive, Home counts as "in the rows", so the rows fill in on screen, then everything flips to the featured film.
- Measured on a cold start: rows on screen for about 2.5 s, then the jump.
- Fix: while loading, show the featured film's place with a calm placeholder and keep the rows out of sight; fall back to the rows only when there really are no featured films. Keep focus on the top bar or Play, never in a row. Then try showing the last featured film from the cache straight away.
- Check Discover and the phone for the same flip.

### E. Everything updates live (added by the owner on 2026-12-27)
- Seen by the owner: watched marks in Movies stay wrong after changing them on the title page; after leaving a film, its page has no progress bar and Continue Watching doesn't list it until finmax restarts.
- Cause: each page loads its titles once and keeps that copy.
- Fix: one place holds the newest watched state, position and My List mark per title. Every change (buttons, the player closing) goes in there, and every card and page reads from it. Rows whose contents change (Continue Watching, Next Up, My List, Watched Recently, filtered lists) reload quietly when you come back. Changes made on other devices follow with the live connection (10).

## 0.6.0: everyday things

Build in this order, after the fixes above.

Status on 2026-12-28: 1 to 4 and 6 to 10 are built. 5 is dropped (see there). All of it was tried on the owner's phone and TV on 2026-12-28.

Also built on 2026-12-28, asked for by the owner: even space under every section title with a bolder arrow, tags on their own line on a phone's title page, the lesser actions under a More button, and the same three tab bar styles (finmax, solid, floating pill) on phone and tablet; the TV has finmax and the pill, without solid.

Added after the full test round on 2026-12-28, also asked for by the owner: a fuller person page with everything else they were in, "More like this on Discover" on a title's page, live progress of HolyArrs requests and replacement copies with a message or notification when they arrive, Pick for me and the other grids only scroll when they must, and seek bars that no longer change width with the time.

Then, the same evening: skeletons on every page that loads (person, title pages, Discover grids, search, the carousels, the rows below a title), descriptions and ratings for titles opened from a person's page, no gap where a title has no description, and rows below the episodes that stay put however long an episode's description is.

After that: the Requests page (posters that fill with colour while they download, what is being looked for, arrived lately or still to come out, also failed replacements), page headings in Discover without capitals, and no loose line before a tag that wraps.

### 1. Menu on a card (needed by 2 and 3)
- Hold OK on the TV, or hold a finger on the phone, on any library card.
- Opens the existing `Popover`: Play, Details, My List, Mark watched, and what 2 and 3 add.
- `Surface` already takes `onLongClick`; no card uses it yet.
- Risk: holding OK must not also open the card, and focus must return to it.

### 2. Remove from Continue Watching
- Sets the saved position to 0 with `itemsApi.updateItemUserData`. Watched state stays as it is.
- The card leaves the row at once, with Undo for a few seconds (puts the old position back).
- It starts from the beginning next time; the menu says so.
- To test: sending only the position leaves the other fields alone, and whether a removed episode reappears in Next Up. If it does, finmax hides that show there until it is played again.

### 3. Watched history and your rating
- A History page: everything watched, newest first, grouped by day, with filters for movies and shows. Opened from the "Watched Recently" row and from My List.
- Builds on `MediaRepository.recentlyWatched`. Jellyfin keeps only the last time per title, so a rewatch moves it up instead of adding a line.
- Your rating: thumbs down, thumbs up, on the title page and in the card menu, through `userLibraryApi.updateUserItemRating`.

### 4. Sleep timer
- In the player's gear: Off, 15, 30, 45, 60, 90 minutes, End of this episode or film.
- In the last minute: a small line with "Keep watching". Sound fades over 10 s, then the film pauses, saves its place and lets the screen sleep.
- Lives in `PlayerController`, survives moving to the next episode and a switch between ExoPlayer and mpv.

### 5. Continue Watching on the Google TV home screen (dropped on 2026-12-28)
- Built and tried, then taken out. The owner's TV runs another launcher that covers Google's home screen at once, so the row can't be seen there and nothing could be confirmed. It needs a TV that uses Google's own home screen.
- **Start with a small test on the owner's TV.** Google's guide asks apps to be certified before this row shows them. finmax is installed outside the Play Store, so its entries may simply not appear.
- If it works: add `androidx.tvprovider`, publish resume and next-up titles when the player closes, open the right title from the entry, and remove entries when finished or removed (2).
- If not: try finmax's own channel on the home screen, or drop it and say so.
- Off for profiles with a PIN: the home screen is visible to everyone.

### 6. Picture-in-picture (phone and tablet)
- Leaving the app while a film plays shrinks it to a small window with play/pause. Switch in Settings.
- To test: with mpv as well as ExoPlayer, and that Back still closes the player.

### 7. Pick for me
- On Home: choose how much time you have and a mood (light, exciting, scary, moving, surprise me). Get three unwatched titles, with "Show others".
- Moods map to genres; no online service. Rules in `core/`.

### 8. Quietly start counting for the year in review
- See 0.9.0. A small local list of what was played, when and for how long. Never leaves the device; can be switched off and cleared.

### 9. See a whole section (asked for by the owner on 2026-12-27; build right after 1)
- Any row with more than fits on screen opens as a full page: the same title, a poster grid, more loading as you go down. Back returns to the same card in the same row.
- **Phone and tablet:** the row's title gets a small arrow and the whole title line is tappable (at least 48 dp tall).
- **TV:** a "See all" card at the end of the row, and "See all" in the hold-OK menu so nobody has to scroll there. The title itself takes no focus: that would cost an extra press between every two rows. Discover's rows load on without end today, so there the card comes after about 20 titles.
- **Discover:** Trending today, Popular movies, Popular shows, Coming soon and Your requests. Reuse the genre page's grid (`PagedGrid` and `Grid` in SeerrBrowse.kt) with the row's own loader. HolyArrs gives only 20 trending titles: hide "See all" when there is nothing more.
- **Discover's genre rows:** all genres as a grid of tiles.
- **Home:** Genres, Your Next Watch, Continue Watching, Next Up, New in…, My List, Collections, Playlists, genre picks, Watched Recently (opens the History page from 3). Home loads only 20 to 30 titles per row, so the page asks the server for the rest with the row's own sort and filter. Random rows keep the titles they show and add to them, so nothing the owner just saw disappears.
- **Title pages:** Cast and More like this, when they have more than one screenful.
- The page opens out of the tapped title on the phone; on the TV it follows the page change used everywhere else.
- Tests: a row with few titles shows no arrow, paging adds no duplicates, Back returns to the right card.

### 10. Phone and TV together (moved here from 0.8.0 by the owner)
Needs a lasting live connection to the server (the SDK's web socket); watch together will use the same one later.
- **Continue on TV.** While a film plays on the phone, or from a title's page: pick a device running finmax and it plays there from the same second. The phone stops only once the TV has started. The other way round: "Continue on this phone" when the TV is playing.
- **Phone as remote.** While the TV plays, the phone shows a small bar above the tabs; tapping it opens the remote: art, timeline, play/pause, 10 s back and forward, next episode, audio, subtitles and volume where the TV allows it. On other pages of the TV app: a D-pad with OK and Back, and the phone's keyboard for text fields.
- finmax on the TV reports itself as controllable (`sessionApi.postFullCapabilities`) and obeys `play`, `sendPlaystateCommand` and `sendGeneralCommand`. Only the signed-in person's own sessions are listed; a switch in Settings turns it off.
- To test first: the server delivers these commands to finmax's session, and that finmax must be open on the TV. Waking a closed app is not possible this way; say so in the device list.
- **Turning the TV on (asked for on 2026-12-28).** The phone pairs with a TV once, by a code on its screen, and can then wake it and open finmax there, like Netflix does through Google Cast. Works with Google TV and Android TV on the same Wi-Fi, not with Fire TV.
- Tested on the owner's TV and phone on 2026-12-28 with Limitless: play on TV from a title and from the player, continue on the phone, the D-pad, Back, typing, and starting it with the TV asleep and finmax closed (screen on after 3 s, film playing after about 12 s), pause, ±10, the timeline, Stop, subtitles, holding OK. Volume cannot work on that TV box, so its buttons are hidden there. Not tried: the screensaver, a TV unplugged from power, the living-room TV.

## 0.7.0: downloads (phone and tablet)

1. **Original file.** Download from the title page, a season, or the next unwatched episodes. Uses `libraryApi.getDownloadUrl`; continues after a lost connection; runs as a foreground service with a notification. Wi-Fi only by default. Hidden when the account lacks Jellyfin's download permission.
2. **Subtitles, art and facts** saved beside it, so the whole page works offline.
3. **Offline start.** finmax opens without the server and shows Downloads. Today it expects the server, so this touches `SessionManager`, `Root` and the player's start: the largest part.
4. **Progress that is never lost.** Each stop is saved with its time and sent when the server is back. If both sides moved, the newer one wins. Rules and tests in `core/`.
5. **Smaller copies.** The server converts to a chosen quality. To test: a converted download can't be resumed the way a file can, and it loads the server.
6. **Tidying up.** Space used, delete, "remove after watching" (off by default).
7. **Notifications**, sharing the background work: request ready, new episode of a show you follow, download finished. finmax has no push server, so it checks now and then and news can be late.

Security: files stay in finmax's private storage, and tokens never go into file names, logs or notes.

## 0.8.0: together

Uses the live connection built for 0.6.0 (10).

1. **Read jellyfin-web's SyncPlay code first** and write down the Ready/Buffering steps and the clock sync. Our search didn't settle them; don't guess.
2. **Watch together.** Create or join a group; play, pause and jump apply to all; small drifts are fixed by a slight speed change, large ones by a jump. Shows who is in and who is loading.
3. Needed from the owner: a second account and device, and for watching from two homes the server must be reachable from both. Accounts also need Jellyfin's SyncPlay permission.

## 0.9.0: the extras

- **Two subtitles at once.** A second text track above or below the first, in its own colour. finmax's own renderer draws both, so text subtitles only, not picture ones.
- **Kids profile.** Bigger, simpler Home, no Discover or Settings, PIN to leave. The age limit itself belongs on a separate Jellyfin account, where the server enforces it; finmax must not pretend to.
- **Who's that?** Pause and see the cast with their roles and what else you have with them. It is the film's cast, not who is in that scene: that needs a server plugin.
- **Year in review.** Hours, top genres, most rewatched, longest evening. Jellyfin keeps only a play count and the last date, so exact numbers come from the list started in 0.6.0, per device.
- **Dolby Vision fix.** Only if a file of the owner's shows the problem.

## Not planned

- **Letterboxd and Trakt inside finmax.** A Trakt plugin on the server would cover every app at once; check that first. Letterboxd access has to be requested from them.
- Votes on the web dashboard, music, audiobooks and server sign-on: outside what finmax is.

## Choices made unless the owner says otherwise

1. Ratings are thumbs, not stars.
2. The menu opens by holding OK or a finger; no extra button on cards.
3. Sleep timer pauses; it doesn't turn the TV off.
4. Watch history for the year in review is counted from 0.6.0, on the device only.
5. Downloads are for phones and tablets, not the TV (little storage).

## Starting 0.6.0

1. Fixes A to E, then let the owner try them on the TV.
2. Test the Google TV home row (5) and the position reset (2) with one title the owner names.
3. Build 1, 9, 2, 3 and 4, then 10, then 6 to 8, and 5 if the test passed.
4. Set 0.6.0 / versionCode 6, new pictures, release after the owner's OK.
