# HolyArrs support: plan

Status: approved. Feature 0 is built. On the TV, sign-in, every Discover row, title pages, cast pages and opening library titles work through HolyArrs. Not tried there: search, genre pages, sending or cancelling a request. Feature 1 is built: the offer, its size and warning, Keep, Delete, Undo and the return of the focus work on the TV for a movie (X-Men: The Last Stand, deleted and restored). Not tried there: a season or a show. Feature 2 is built: on the TV, a file HolyArrs didn't save is recognised and explained. Saving and undoing worked for real on Limitless: 100 ms moved all 1,214 lines by exactly that, and Undo gave back the identical file. Not tried for real: a drift fix, or an episode. Feature 3 is built: the report panel, its note and Back were checked on the TV (player and details page). Reporting, searching, stopping and replacing were done for real on Limitless. Not tried: an episode or a show.

Based on the HolyArrs 1.4.15 source (`openapi.json` and the Go handlers) and a read-only look at the server. No signed-in HolyArrs call has been made yet. Points marked **to test** come from reading code only.

## What the source says that changes the brief

1. **App tokens can't do library work.** `/auth/app-tokens` is made for TV apps, but it only reaches everyday routes: browse, request, follow, report. Deleting, searching, turning down releases and fixing subtitles are refused, even for the owner (`accounts/app_tokens.go`).
2. **Turning a release down and searching again often replaces nothing.** If the current file already counts as good enough, HolyArrs rejects same-quality releases with `good_enough_already`. Replacing needs a different order of calls (feature 3).
3. **HolyArrs only retimes subtitles it saved itself.** Files it merely found next to the video answer 409 (`ErrNotOurs`).
4. **Deleting doesn't free space at once.** Files wait in the holding folder (7 days by default). If the torrent is still seeding from a hard link, the space stays used until the torrent goes too.
5. **The delete preview has no sizes.** Finmax adds up the file sizes Jellyfin reports.
6. **Matching is easy.** `GET /metadata/{movie|show}/{tmdb_id}` returns `in_library` and `title_id`, and any signed-in person may call it. Jellyfin already gives Finmax the TMDB id. Titles without one, or outside HolyArrs' folders, don't get the HolyArrs buttons.

## Structure

- A new Gradle module, `:core`, in plain Kotlin: the HolyArrs client, its models and all feature decisions. It may use only `kotlinx.serialization` and `kotlinx.coroutines`: no Android, no `java.*`, no OkHttp, no `org.json`. A test fails the build if a forbidden import appears.
- The module sees the outside world through two small interfaces: an HTTP call and a secret store. The app implements them with its existing OkHttp client and `SecureStore`. Phone, desktop and iOS versions would supply their own.
- It starts as a JVM module. Because of the import rule, turning it into a Kotlin Multiplatform module later should be a build-file change.
- `SeerrClient` and `BazarrClient` stay as they are. Discover talks to a small interface that both `SeerrClient` and HolyArrs implement, and Seerr stays the default.
- Every HolyArrs button is hidden unless HolyArrs is connected, the title matches, and the signed-in person has the permission.

## Feature 0: connection

**Recommended sign-in: one sign-in, two credentials.**

| Credential | Used for | Lasts |
|---|---|---|
| App token | Browsing, requests, following, reports | Until unused for 90 days |
| Session cookie | Library work, for people with `manage_library` | 7 days unused, 30 days at most |

The person signs in once on the TV with their HolyArrs or Jellyfin account. Finmax keeps the session, asks for an app token, and stores both in `SecureStore`. The password is never stored. When the session ends, everyday features keep working and Finmax asks for a new sign-in only when someone uses a manager action.

One catch: HolyArrs gives an app token only after a fresh HolyArrs password check. Someone who has a HolyArrs password must use that one; a Jellyfin sign-in is enough only for people without one. If no token is given, Finmax uses the session alone and says it lasts up to 30 days.

**Not recommended: API keys.** They don't expire, need the settings permission to create, and are long to type with a remote. A key also acts as one person for everyone using the TV.

**Discover and requests**

- Settings gets a HolyArrs section (address, sign in, test, sign out) and a "Discover uses: Seerr / HolyArrs" choice.
- Trending, popular, upcoming, genres, search, title pages, seasons and requests map to HolyArrs routes.
- Request states map to the badges already in Discover, and a running download can show its progress.
- Cancel request works for the asker while the request waits. After approval only a manager can undo it, by deleting the title.
- Known gap: HolyArrs lists only movies on a person's page, not shows.
- To test: paging through long genre lists. The plain `/discover` rows return 20 titles, so genre pages need the `/explore` routes.

**Done when:** sign-in, the test button and every Discover page work on the TV with HolyArrs, and Discover through Seerr behaves as before.

## Feature 1: watched and gone

- Shown after a movie ends, or after the last episode of a season or show, to managers only.
- The panel lists what would go, the size, and how long it can be restored. "Keep" has the focus. "Delete" is a separate press, and only then is `apply` sent.
- It also offers "Don't ask again", with a matching switch in Settings.
- Protected copies and titles marked Keep are never offered.
- After deleting, the panel says the files can be restored in HolyArrs, and until when.

**Other people on the server.** `/library/watched-cleanup` covers whole titles only, needs an owner or admin, and is empty unless watch history is turned on in HolyArrs (off by default). So:

1. If the Jellyfin account is an administrator, Finmax asks Jellyfin directly who hasn't finished it. That also works per season.
2. Otherwise it uses `watched-cleanup` when that is available.
3. Otherwise the panel says "Finmax can't tell whether others have watched this."

If someone hasn't finished it, the panel names them before the delete button.

## Feature 2: subtitle fixes that stick

- After a fix is applied in the player, managers are offered "Save for every device".
- **The sign is the same on both sides.** Finmax shows a cue at `t × scale + offset`, and HolyArrs writes `t × from_fps / to_fps + offset`. Positive means later in both. Drift is sent as `from_fps = scale × 100, to_fps = 100`.
- After saving, Finmax clears its own remembered delay for that subtitle, or the fix would apply twice. Another device that already has its own saved delay needs that cleared by hand.
- "Undo" uses `/sync/undo`.
- Offered only for subtitle files HolyArrs saved. For others Finmax explains why, and the fix stays on this device.
- Tests: the same subtitle corrected by Finmax and by HolyArrs' formula lands within 1 ms, for early, late and drifting files.

## Feature 3: bad copy reporting

**Report a problem**, for everyone, in the player and on the details page: pick a kind, then send. The note is filled with the playback time, episode and file name, and can be edited. HolyArrs keeps one open report per person and problem, so a repeat shows "You already reported this".

**Replace this copy**, for managers:

1. Find the file's slot by its name. Its stored release name tells which search result is the current copy.
2. Search without choosing (`choose: false`) and show up to five other releases with size, seeders and source.
3. After confirmation, send the chosen release. `force` is used only when the sole objection is that the current file is good enough.
4. Then turn the old release down, if the search listed it. (The other way round, a refusal would leave the old release blocked for nothing.)

The current file stays until the new one is imported. If the search finds nothing, nothing changes. **To test** on one title, with approval.

**Tested for real on Limitless (2026-12-26 session, TV and server):** report sent, copies listed, a stalled replacement stopped, another picked, downloaded, swapped in, found by Jellyfin within about a minute and played on the TV. The old file waits in `.holyarrs-replaced`. finmax can't mark a report as fixed. Not tested: episodes and shows.

## Feature 4: play while downloading

**Parked on 2026-12-27 (owner's decision).** It works with TorrServer, but a well-seeded movie downloads in minutes anyway, a badly seeded one can't be streamed either, and it needs a second torrent program and a second download. To pick it up: stream what HolyArrs is already downloading, using `hash` from `downloads/view`.

Prototype on the server first. No app work until it proves itself.

**Helper:** a small container with read-only access to the downloads folder and to qBittorrent's API. It serves one file over HTTP with range requests. For each range it checks the piece states and waits until those pieces have arrived, so it never sends the empty parts of an unfinished file.

**Test:** Sintel or Big Buck Bunny, played on the TV with mpv. Measured: time to first frame, a seek inside the downloaded part, a seek 10 minutes ahead, stalls during 10 minutes of playback, and whether the file imports normally.

**Expected limits**

- qBittorrent's API has no way to ask for one piece urgently, so a seek ahead waits for the download to get there. TorrServer is built for streaming and should seek better, but it is a second torrent client and its copy doesn't become a library file.
- In-order downloading can also be slower from a poor swarm.
- Torrents only, and every user has to run the helper.

**I recommend stopping** if the first frame regularly takes longer than about 30 seconds or a well-seeded file stalls. TorrServer gets the same test for comparison.

**Results (2026-12-26, on the server, Big Buck Bunny 1080p, 276 MB, 3.5 Mbps, outside the VPN, played with ffmpeg)**

| Speed cap | qBittorrent + helper: first frame / jump to 7:00 / 40 s of play | TorrServer: the same |
|---|---|---|
| none | 36-44 s / 0.3 s (whole film already in) / no stall | 7.8 s / 3.8 s / no stall |
| 1 MB/s | 9.4 s / failed after 120 s / failed | 12.0 s / 4.0 s / no stall |
| 600 KB/s | 17.0 s / failed after 120 s / failed | 3.3 s / 4.1 s / 2.7 s late |

- qBittorrent fails the test: "sequential" is only a preference, so one slow peer can hold the piece the player needs, and a jump waits for everything before it.
- TorrServer works. Repeated jumps took 1.8-5.2 s. A dead torrent hangs with no answer (still waiting after 45 s), and restarting TorrServer ends playback, so the app would need its own time limit and message.
- TorrServer keeps the film in memory only. Keeping it in the library means downloading it a second time through HolyArrs.
- **On the TV** (ExoPlayer in a throwaway player, TorrServer inside the VPN container's network, tunnelled through the PC): Big Buck Bunny 7.9 s to the first frame, jumps 0.4-3.4 s; Tears of Steel (1080p, 6.2 Mbps) 7.7 s, jumps 1.3-2.8 s, 24 MB/s from 17 seeders. No stalls in about 80 s of play each. One run per film; no real movie, 4K or mpv yet.
- HolyArrs' release list carries no hash or magnet, so finmax can't stream a release before it is chosen.
- Swarms decide everything: the first real test release listed 34 seeders, had 3, and ran at 4-80 KB/s.

## Fire TV

- **Fire OS 7, 8, 14 and later:** the app should run. It needs Android 8 or later, ships both ARM builds, uses no Google services, and already has the TV launcher entry and banner. Fire OS 6 (Android 7.1) is too old. Not tested on a Fire TV.
- **Vega OS** (reported on the Fire TV Stick 4K Select and the 2026 sticks): not Android, so the APK can't run or be sideloaded there. That would be a separate app.
- **Updater:** I found no written Amazon rule that allows or forbids self-updating. Apps with the install permission are listed in the Appstore. The safe route is an Appstore build without the updater and its permission; the GitHub build keeps both. Amazon's developer support can confirm.
- **Before any store release:** the app is signed with the debug key and needs a real one. Switching keys means everyone reinstalls once.
- **Feature 4 is a risk in the Appstore.** Amazon's content policy bans "illegal torrents, emulators, and downloaders", so I would leave it out of that build.

## Order and approvals

Features 0 to 4 in order, each checked on the TV before the next. These need a yes each time, on one agreed test title: sending a request, deleting, turning a release down, starting a download, changing a subtitle file.

## "Subtitles are bad" while watching (built)

Player's gear > "Subtitles are bad": get other subtitles, fix the timing, report them, or switch to another file that is already there. Rules in `core/.../SubtitleChoices.kt`, the app side in `subtitles/SubtitlePicker.kt`, the panel in `ui/player/BadSubtitlesPanel.kt`.

- It lists `subtitles/choices` (without the subtitle in use) and saves one with `choose`, after a confirm step. The player then loads the new text.
- `choose` answers 409 when a file HolyArrs did not save has that name, and no API route sets such a file aside (same in 1.4.16). The text asking for "replace and keep the old one" is in `docs/holyarrs-subtitle-request.md`.
- The panel warns about a file that only covers foreign-language parts, judged by its line count: 1 of the 181 movie subtitles here had under 350 lines, X-Men: First Class's English one (143; since renamed to `.en.forced.srt`).
- The owner's server has one subtitle site with 60 requests an hour. When they are used up, choices come back empty with `rate_limited`, and the panel says so.
