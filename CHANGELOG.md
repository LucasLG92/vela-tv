# Changelog

## Android TV 3.0.14 and Samsung TV 0.6.3-beta.1

- Preview the guide, HDMI, Apps and Settings from the sidebar. The remote stays in the menu until you enter.
- Browse recent films and series with a motion-aware carousel and larger artwork.
- [Android release notes](guide/releases/3.0.14.md) · [Samsung beta](tizen/BETA.md)

## Samsung TV · 0.6.2-beta.1

- Settings → System → Samsung startup adds per-profile launch and return options, a test action and Smart Hub instructions.
- The [Windows helper](tizen/README.md#samsung-startup) can request Vela once on demand or after a sustained loss of the TV development connection. This opt-in task is separate from application updates.
- Smart Hub remains the system launcher. Samsung's last-app behavior and the optional reconnection trigger still need validation on a physical Q80B.

## Samsung TV · 0.6.1-beta.1

- Settings → System → Updates checks for Samsung releases and shows recent notes in both Full and Lite.
- The optional [Windows helper](tizen/README.md#github-updates) checks at sign-in and every four hours. It verifies the widget and signs it with the local Samsung certificate profile before installing on the configured TV.
- An unavailable TV is retried later. Control the Windows task and TV notifications independently. Android stays on its own release channel.

## Samsung TV · 0.6.0-beta.1

- Arrange Home rows and sidebar sections with the remote. Preview changes and save separate sidebar layouts for Full and Lite.
- Find movies, shows, channels, apps and connected HDMI inputs in a paged search. The selection stays in place as results arrive.
- Choose Cards, Monitor or Cinema for inputs. Browse pinned apps in sidebar order. Use a dark clock, sample artwork or opt into loaded library artwork on the idle screen.
- Resume compatible library playback from Home, browse episodes and move between the guide, upcoming programmes and live channels.
- The sidebar reuses unchanged icons and buttons. Settings returns to the last source option. The [Samsung kit](tizen/README.md) ships separately from Android 3.0.13.

## Samsung TV · 0.3.0-beta.1

First public [Tizen beta](tizen/BETA.md), targeting Tizen 6.5. Full and Lite share one Samsung widget with a customizable home screen, a six-channel guide, remote playback controls and six interface languages. The [test kit](tizen/README.md) includes sample content and tooling for local signing. Android releases continue independently.

## 3.0.13

- Live TV puts current and upcoming programmes side by side. The channel list distinguishes what is playing from the row you are browsing. Playback controls skip unavailable options and keep focus through track updates.
- Section changes keep navigation in place. Opening the sidebar interrupts an entry immediately. Essential and reduced motion skip the movement.
- Home handles quick changes of direction. Movies and Series share a preview header, while Settings keeps the profile and navigation hints in a consistent place.
- Full and Lite reuse channel rows when possible. The guide no longer repeats matching times, and the English future-programme view labels the Back key.

## 3.0.12

- On Home, the selected poster shows the action for OK and keeps its original artwork visible. Hold OK for details.
- The Full sidebar previews the next episode and other unfinished series. Movies reuses posters already on screen.
- Full and Lite share a fixed-width guide with a programme header and a category drawer. The selected programme stays in its time slot when browsing ahead.

## 3.0.11

- Full keeps the focused card and loaded images when library data is unchanged. Missing posters and backdrops can recover on refresh.
- The sidebar skips repeated package checks on quick returns. The app picker reuses the app information Android has already supplied.
- Full and Lite use a smaller index for XMLTV programme times. Full can release the hidden channel selector without losing the current page.
- Includes the startup and guide work tested in the local 3.0.10 build. Both editions still use one signed APK.

[Release notes in English and Spanish](guide/releases/3.0.11.md)

## 3.0.9

- Full and Lite keep the guide labels of unchanged rows when the selection crosses a gap in the schedule.
- Full sizes Home title artwork for HD displays and keeps the service badge across titles from the same provider. A single animation coordinates poster focus, lift and shading.
- Full reuses the visible channel rows when paging in the live player and releases them when the panel closes.

[Release notes in English and Spanish](guide/releases/3.0.9.md)

## 3.0.8

- Full retries missing HLS segments before skipping repeated 404 or 410 responses with a later segment available. The local pause buffer marks the break in the stream.
- Full and Lite resume live guide tracking on returning to the current gap, including channels without programme data.
- Home keeps small backdrops out of the poster cache, samples their brightness and releases cancelled images before delivery.
- Both modes read GitHub releases incrementally and reject trailing data before replacing a pending update.

[Release notes in English and Spanish](guide/releases/3.0.8.md)

## 3.0.7

- Keep the selected search page and column through a refresh, leaving the cursor and filter focus in place.
- Full keeps the active control in Television and Accounts when returning from Android. Only refresh the source status when TV controls are unchanged.
- Lite antenna browsing crosses page boundaries with the remote and keeps the selected channel through a tuner refresh. Channel and page keys also work in the player list.
- Full skips HLS segments marked with `EXT-X-GAP` in the local pause buffer. A minute of cumulative playback restores live recovery after a previous jump.

[Release notes in English and Spanish](guide/releases/3.0.7.md)

## 3.0.6

- Full and Lite keep the live guide selection in sync across delayed responses and let the remote reach short gaps in the schedule. Manual selections stay put.
- In Full, use CH+/CH− on the open channel list to browse pages without switching the stream. Programme titles, countdowns and the next show update in place.
- Use Xtream station IDs for XMLTV lookups. Preserve guide IDs and replay duration in newly saved favourites.
- Resolve a page of favourite or recent channels through one database connection. Reuse channel names and grouping data during M3U and Xtream imports.
- Reuse shared episode artwork on Home and recover missing posters and title logos after a short interruption.

## 3.0.5

- In Full, go back from the first channel on a page to the last on the previous page. Jump between pages with CH+/CH− or Page Up/Down in Channels.
- Clear the upcoming label when that programme starts. Skip unchanged channel text and hidden card updates.
- Read M3U attributes in one pass with reusable buffers. Support unquoted single-token fields and preserve quoted names with commas.
- Ignore duplicate M3U stream URLs when choosing between a retry and an alternative quality.
- In Lite, update antenna cards in place and advance the schedule window every half-hour without rebuilding the channel grid.

## 3.0.4

- Restore live stream retries after a minute of measured playback progress, even with brief stalls. Paused time does not count.
- Share channel logos already on screen after Android trims the image cache. Changing pages still invalidates the old bindings.
- Load Plex seasons as their parent series without copying entire metadata records. Read external IDs directly when restoring Plex and Jellyfin rows.
- In Lite, ignore duplicate input notifications. Reuse app shortcuts and keep remote focus on the right HDMI input when ports change.

## 3.0.3

- During rapid channel changes, show the selected name immediately and defer logo loading and stream selection until the last press. Clear the previous channel’s error when switching.
- Reuse the current guide when tuning from the same channel page. Changes to the source, group, page or programme still trigger fresh lookups.
- Keep the latest Continue Watching data when returning to Home after a background refresh. Reduce temporary allocations when reading Jellyfin identifiers and artwork.
- In Lite, Left and Back can leave Apps even when it is hidden on the sidebar. Profile and section navigation now follow the visible order.

## 3.0.2

- Recover live HLS after a stream restarts its sequence while local pause is active. Reject empty or truncated media and bound retries.
- Reuse unchanged guide rows within the current page and time window. Handle ordered schedules without sorting them again.
- Focus the active language and HDMI layout in Settings and expose the selection to accessibility services.
- Keep visible app icons in place when Android rebinds a grid. Use smaller bitmaps on HD displays and stop loading off-screen icons.
- Cache up to 24 Home entries per Plex or Jellyfin provider and reduce temporary allocations when reading XMLTV timestamps.
- Return to the last poster on the previous search page. Clear the active category when the query is cleared.
- Share the preview release preference between Full and Lite, including when using the backup feed.

## 3.0.1

- Fixed invisible programme photos in the live TV guide on affected TVs, verified on a TCL with Android 11. The compatibility path draws the gradients separately without duplicating the photo.
- Added a screenshot check for the rendered artwork in Full and Lite and six [captures from the TCL](gallery/README.md).

## 3.0.0

- Stable unified APK with a more legible programme guide, responsive now/next overlay and on-demand channel drawer.
- Preview guide layouts, text size, margins, contrast and density. More consistent remote focus across Home, apps, library and settings.
- Reduced artwork allocations in the guide and kept tuner messages visible beside the channel list.
- [Release notes and controls](guide/releases/3.0.0.md)

## 2.7.58-preview

- Highlight the selected channel and programme together in Full and Lite. A shared header shows the schedule, progress and next listing.
- Use available guide text when artwork is absent. Show the start date for programmes outside the current day.
- Restore the active category after What to watch, follow the clock again on returning to the live programme and distinguish loading from gaps in the schedule.

## 2.7.57-preview

- Reuse working M3U and Xtream variants for up to ten minutes, recover after network outages and respect provider backoff.
- Support dedicated transport keys, smoother antenna changes, brief reception dips and accurate programme transitions.
- Reduce inactive logo caches, trim unused playback pages and reuse valid Lite listings.

## 2.7.56-preview

- Adapt direct live buffering to interruptions and transfer rates within the existing byte targets. Prefer device-appropriate signals and collapse rapid channel changes.
- Detect video freezes independently of the playback clock. Support HLS query hints, bounded failover and half-rate sports timing metadata.
- Show stream and tuner diagnostics in the player. Recover from antenna service interruptions without retrying weak or blocked signals.

## 2.7.55-preview

- Preview recent channels, library picks, apps and device status in the Full Home sidebar.
- Add optional clean poster framing, smoother backdrops and named options on focus.
- Expand the guide for upcoming programmes, highlight the last five minutes and group Lite antenna actions.
- Offer Essential, Balanced and Cinematic profiles alongside adaptive performance.
- Reduce focus work and decoded guide image memory. [Benchmark results and limits](guide/RENDIMIENTO.es.md).

## 2.7.54-preview

- Let Night Home settle into Cinema mode after eight seconds. Comfortable reading and Cinema mode are separate options.
- Reduce duplicate progress labels, adapt contrast to artwork and show extra library context on focus.
- Preview sidebar destinations and accelerate longer remote presses in the library and TV guide.
- Highlight the selected channel and include guide loading time in diagnostics.
- Adapt image quality and motion to memory pressure. Scale cards to the display, bound guide image reads and trim disk caches in batches.

## 2.7.53-preview

- Compact the Night Home header while browsing rows. Show available video, audio and rating details from Plex and Jellyfin.
- Size backdrops for the display and reserve the in-memory artwork cache for smaller images.
- Improve programme titles, countdowns and upcoming listings in both TV guides.
- Show the source and guide status in Full settings, group playback controls and separate maintenance.
- Add a manual HDMI rescan and a direct route to Apps in Lite when the TV reports no inputs.

[Release notes](guide/releases/2.7.53-preview.md)

## 2.7.52-preview

- Stream Plex, Jellyfin and Android TV artwork into the disk cache in small blocks. Avoid holding multiple full-size copies of downloads in memory.
- Reuse visible programme timings on guide redraws in both modes. Update the countdown when the minute or programme changes.
- Add a repeatable large-image allocation test alongside the existing navigation and guide checks.

[Release notes](guide/releases/2.7.52-preview.md)

## 2.7.51-preview

- Schedule and cancel a channel switch directly from What to watch. Pick a station for a shared broadcast. Live details show the end time, remaining minutes and progress.
- Keep the selected programme when the schedule refreshes. The remote can reach the last result in short rows, and an empty next batch keeps the current page visible.
- Find titles across different word separators in the guide. Search retains the partial results notice when filtering.
- Keep the last usable schedule if an XMLTV download only contains past programmes. Read guide corrections once per batch.
- Build the initial Home rows once and skip redundant updates to the clock and programme widget.

[Release notes](guide/releases/2.7.51-preview.md)

## 2.7.50-preview

- Full and Lite settings use a clearer category selection, aligned values and consistent focus states. Reading options stay reachable with the remote.
- Home keeps the selected title, playback action and shelf progress together. Movies, Series, title details, search, apps and inputs use more consistent spacing.
- The guide separates the future programme prompt from its action. Channel cards and the guide now show their own headings when switching views.
- What to watch pairs programme artwork with channel logos, schedules and progress. When the provider omits a poster, Vela can use a tuner thumbnail.
- The guide keeps its last complete schedule during refreshes. The Full player limits recovery attempts on stalled streams and can show recently cached channels while the provider responds.
- [Explore the updated interface](gallery/README.md) · [Remote controls](guide/INTERFACE.md) · [Release notes](guide/releases/2.7.50-preview.md)

## 2.7.49-preview

- Xtream Multiview can prefer MPEG-TS or HLS when the account offers those formats.
- Multiview keeps loading when a window reaches its byte target before enough playback time is buffered.
- Multiview bases playback on the streams the provider serves. An error is isolated to its own window.
- [Release notes](guide/releases/2.7.49-preview.md).

## 2.7.48-preview

- Failed IPTV tiles can be retried from the Multiview menu while the other tiles continue playing.
- Xtream Multiview respects the simultaneous stream limit reported by the provider.
- IPTV playback and Multiview follow redirects between HTTP and HTTPS for the stream and its media resources. This fixes channels that stopped at an HTTP 302 response.
- [Release notes](guide/releases/2.7.48-preview.md).

## 2.7.47-preview

- Antenna Multiview is available in Full and Lite when the TV reports at least two tuners for the current input. Choose channels from that input. If the tuner interrupts the first channel, Vela returns to it in the regular player.
- Multiview opens one new decoder at a time. A failed tile releases its resources and the remaining windows continue to play. Changing the selected window updates the audio and focus without rebuilding the tile borders.
- [Release notes](guide/releases/2.7.47-preview.md).

## 2.7.46-preview

- Full adds IPTV Multiview for two, three or four live channels. The remote arrows select which picture plays audio. Open the selected tile's options to add a channel, remove it or return to full screen.
- Each tile can report a stream failure while other channels continue. Leaving Multiview releases its connections and decoders.
- [Release notes](guide/releases/2.7.46-preview.md).

## 2.7.45-preview

- Back from a saved broadcast returns to the same entry in Watch later. After removing an entry, the remote moves to the next available one or the previous one at the end of the list.
- Watch later displays the hold-OK shortcut for removal and confirms when an item has been removed. Back from an empty list returns to its row in Programmes.
- [Release notes](guide/releases/2.7.45-preview.md).

## 2.7.44-preview

- Resetting remote shortcuts starts on Cancel. Back returns to the reset row, and the reset action only appears when the profile has shortcuts to clear.
- The shortcut editor highlights the current action for each press. Saving or going back returns to the press you were editing, and leaving a button returns to its row.
- [Release notes](guide/releases/2.7.44-preview.md).

## 2.7.43-preview

- The device report keeps the Vela and Android versions at the top. Expand system and memory, Home and permissions, or connections and guide with the remote. Back returns to the action that opened the report.
- The compatibility assistant identifies an unavailable or hidden HDMI list and shows the available next step. Back returns to the selected check.
- While moving a Home section, Back restores its original position and keeps it selected. Earlier edits in the same draft stay in place.

- [Release notes](guide/releases/2.7.43-preview.md).

## 2.7.42-preview

- Profiles keeps the remote on the new profile after creation. If a name is taken, the field keeps the typed name and receives focus for correction. The active profile is identified for accessibility.
- Deleting a profile or removing the settings PIN opens with Cancel selected. Back returns to the original action. If the second PIN differs, repeat only that field.
- In Recent apps, pressing Down from the last app takes you to Close. The dialog also explains when none of the previously opened apps are available on this TV. Full keeps focus on a header action selected while the app grid loads.
- [Release notes](guide/releases/2.7.42-preview.md).

## 2.7.41-preview

- In Reading, changing an option keeps the remote on that row. The heading, labels and screen margins reflect the new settings while the panel is open.
- In Backups, the local copy shows when it was saved. Before restoring, review the destination profile and the creation date when available. The remote starts on Cancel and returns to the action you opened.
- Audio and subtitle track names can use two lines. Larger text gets wider choices, and the position indicator follows the remote as you move between tracks.
- [Release notes](guide/releases/2.7.41-preview.md).

## 2.7.40-preview

- When organising apps in a folder, the remote stays on the shortcut you add or remove. Back returns to the folder and then to its row in Home design. Empty folders explain the next step, and cancelling a deletion keeps the folder selected.
- During first-time setup, going back from HDMI styles returns to the HDMI layout. Going back again highlights the edition you were setting up.
- The guide shows the selected time in a gap in the listings, including in its accessibility description. Full also distinguishes an empty category from a channel without programme data and keeps the remote on the header when channels finish loading.
- [Release notes](guide/releases/2.7.40-preview.md).

## 2.7.39-preview

- When a weather update fails, Home shows how old the saved forecast is. Select **Try again** to refresh in place. If no temperature is available, the card identifies the missing data. The screensaver also shows the age of saved conditions.
- In Search, choosing a category before typing keeps the instructions visible and applies the filter to the first results. An unavailable source retains its error message. The remote can move from an empty results area to its actions and back to the selected filter.
- When the TV shares no HDMI ports, both editions point to the Input or Source button on the TV remote.
- [Release notes](guide/releases/2.7.39-preview.md).

## 2.7.38-preview

- Read current conditions and compare the next three days in the Home weather detail in Full and Lite. Temperature units, saved data and days with missing values remain explicit. City searches keep what you typed when you retry.
- Vela's native dialogs use the launcher's graphite surface and a visible focus for actions. In Full, Back returns to the option you opened from Accounts, including Home library and Live TV.
- [Release notes](guide/releases/2.7.38-preview.md).

## 2.7.37-preview

- Open **Bluetooth accessories** or **Wi-Fi settings** in Full and Lite. Find both under **Settings → System**, assign either to the **Quick access** Home widget or map them to short and long presses on the remote. Vela opens the TV’s own controls.
- [Release notes](guide/releases/2.7.37-preview.md).

## 2.7.36-preview

- The optional **Now playing** Home widget identifies the app that is playing media, shows its title and lets you pause or resume supported sessions with the remote. When several sessions are available you can choose one. Full and Lite use the same controls.
- [Release notes](guide/releases/2.7.36-preview.md).

## 2.7.35-preview

- Choose which installed apps appear in each profile from **Apps → Visible apps** in Full and Lite. Restore them from the same list, even after hiding every app. App search, recent lists and automatic app suggestions respect this choice.
- [Release notes](guide/releases/2.7.35-preview.md).

## 2.7.34-preview

- When Vela is the default Home, compatible apps can pin a folder or another destination to Quick access in Full and Lite. Each Vela profile keeps its own shortcut on this TV.
- [Release notes](guide/releases/2.7.34-preview.md).

## 2.7.33-preview

- Set a favourite app as the Home quick access widget in Full and Lite. The picker includes launchable sideloaded apps, distinguishes matching names by package and lets you choose a replacement directly from the card if the app disappears.
- [Release notes](guide/releases/2.7.33-preview.md).

## 2.7.32-preview

- Open the weather widget in Full or Lite for a three-day forecast in the city's local time, including highs, lows and precipitation probability when supplied.
- Choose °C or °F from the forecast or the Home widget settings. The current temperature and forecast use the same unit, including the Full screensaver.
- [Release notes](guide/releases/2.7.32-preview.md).

## 2.7.31-preview

- Open **Apps → Recently installed** in Full or Lite to find the last 12 launchable apps you installed on this TV, with their original installation dates. Updating an app keeps its place. Hold OK on a result to open its Android App info screen.
- [Release notes](guide/releases/2.7.31-preview.md).

## 2.7.30-preview

- Hold OK on an HDMI port in Full or Lite to rename it or hide it for the current profile. Restore hidden ports from the HDMI layout settings or directly from Inputs if all ports are hidden.
- A port keeps its chosen name in standby and after a device is replaced. Search and recent HDMI shortcuts respect port visibility.
- [Release notes](guide/releases/2.7.30-preview.md).

## 2.7.29-preview

- Both editions show mounted USB drives and SD cards in Inputs. Select a drive with the remote to browse or open a file with the apps on the TV.
- [Release notes](guide/releases/2.7.29-preview.md).

## 2.7.28-preview

- In Full and Lite, open **Apps → Recent apps** to return to any of the last 12 apps opened from Vela. Each profile has its own history and can clear it from the list.
- Hold OK on an installed app in the grid to open its Android App info screen.
- [Release notes](guide/releases/2.7.28-preview.md).

## 2.7.27-preview

- Full displays bitmap subtitles from Media3, including PGS tracks. Captions follow the video when changing between Fit, Crop and Stretch, and clear at the end of a cue or when switched off.
- Full accounts for non-square pixels when fitting or cropping anamorphic video. Text subtitles keep embedded formatting such as italics.
- [Release notes](guide/releases/2.7.27-preview.md).

## 2.7.26-preview

- IPTV audio, subtitle and picture choices now belong to the channel in its playlist or Xtream account. A change to the channel's display name keeps those choices when its ID stays the same.
- Antenna zoom is saved per tuner service. Previously saved display-name preferences are imported when that channel is used.
- Subtitles stay behind the player controls and channel picker, even when the first cue arrives with a menu open. Turning subtitles off clears the current cue while a recording is paused.
- [Release notes](guide/releases/2.7.26-preview.md).

## 2.7.25-preview

- Full remembers which IPTV audio or subtitle track you chose when a channel offers multiple distinguishable tracks in one language. Switching playback engines recognizes equivalent language codes.
- Antenna services with the same name now keep separate audio and subtitle choices. A tuner can change a track ID and Vela can recover it when its language and description identify it uniquely.
- When the broadcaster reorders tracks while the playback controls are open, the remote keeps its focus on the same identifiable track.
- [Release notes](guide/releases/2.7.25-preview.md).

## 2.7.24-preview

- Lite can check for a newer release even when a previous download is available or has failed.
- If the GitHub API is unavailable, Full and Lite recover an unfinished download when the published catalog corrects the APK for the same version.
- Lite removes abandoned partial downloads on the next app start and can retry after the TV clock moves backward.
- In Full, the remote returns to Check now after a failed check or to the available update after a successful check. Returning to Settings only continues an installation requested for that exact release.
- [Release notes](guide/releases/2.7.24-preview.md).

## 2.7.23-preview

- In Full, returning from a channel shortcut restores the guide category and page. Previous channel and Recent use the actual viewing history.
- Switching player tabs clears the previous list. If the new list fails to load, press OK on the tab to retry while the current channel keeps playing.
- In the standalone Live TV screen, CH− from the first channel reaches the last page. Confirming the running channel in another list keeps playback going and updates the guide selection.
- Lite shows the empty state for the selected channel list and keeps that tab focused.
- [Release notes](guide/releases/2.7.23-preview.md).

## 2.7.22-preview

- Programmes lists the active profile’s pending channel switches. Use the remote to cancel a choice even if its guide listing disappears.
- A guide refresh can correct the start of a scheduled show when its channel, complete title and end time still identify a single interval. A replacement in the same slot is available as a new choice.
- Correcting the TV clock while Vela is open preserves future switches and schedules them against the new time.
- [Release notes](guide/releases/2.7.22-preview.md).

## 2.7.21-preview

- Full and Lite recover an XMLTV programme's missing end time from the next start on the same channel, including when listings arrive out of order.
- Moving across a guide gap with the remote now stops at short programmes. Coming up shows intervening broadcasts and the time an interrupted programme resumes.
- The guide aligns its half-hour markers to local time and updates its labels when the TV changes time zone.
- [Release notes](guide/releases/2.7.21-preview.md).

## 2.7.20-preview

- A guide refresh can add a followed broadcast even when a previously notified programme starts at the same time or later. Full and Lite keep visible reminders together and respect dismissed ones.
- The programme-end sleep timer follows guide corrections to the same broadcast while it is playing. Changing channels preserves the last chosen deadline.
- [Release notes](guide/releases/2.7.20-preview.md).

## 2.7.19-preview

- Returning to a channel category with the remote restores the last page and channel you visited. If a list has become shorter, focus lands on an available channel.
- Television Home now lets you browse Recent and other categories after opening Favorites. Holding Right at a page boundary lets the next page finish loading.
- [Release notes](guide/releases/2.7.19-preview.md).

## 2.7.18-preview

- The Full channel browser keeps remote focus inside an empty category. Pressing Up or Down moves through the categories, and returning across an empty list restores the previous channel position.
- Switching between Channels and Guide in Settings keeps the remote in the content pane when you return.
- [Release notes](guide/releases/2.7.18-preview.md).

## 2.7.17-preview

- Full keeps both the current and the upcoming programme when the primary and provider guides each supply part of the schedule. Home, the channel picker and Live TV share this behaviour.
- M3U and public JSON listings respect each local channel's time correction, including channels with a shared provider ID and different offsets.
- [Release notes](guide/releases/2.7.17-preview.md).

## 2.7.16-preview

- Channel time corrections now apply throughout the advertised guide window, including the end of the next 48 hours. Changing a correction updates an otherwise fresh XMLTV cache.
- The TV guide displays interruptions inside longer programmes and lets the remote move between the original broadcast, the interruption and the resumed broadcast. Playback uses the updated title during the interruption.
- [Release notes](guide/releases/2.7.16-preview.md).

## 2.7.15-preview

- Restoring a backup with the remote keeps focus inside the confirmation. Selecting OK, cancelling and returning from a restore now keep the TV remote in the tools panel. An asynchronous refresh respects focus moved to the header.
- [Release notes](guide/releases/2.7.15-preview.md).

## 2.7.14-preview

- Your first local settings backup can be restored from the same screen. Large IPTV group selections now survive a backup and restore. An export that exceeds the backup size limit keeps the previous document intact.
- Switching from an unsuccessful voice search to the keyboard keeps the draft, cursor and current search results in both editions.
- [Release notes](guide/releases/2.7.14-preview.md).

## 2.7.13-preview

- On some Android TVs, returning from install permissions could leave an update stuck before Android showed the confirmation. Full and Lite keep the system installer’s read access through that transition and withdraw it when it returns.
- [Release notes](guide/releases/2.7.13-preview.md).

## 2.7.12-preview

- Cancelling an update before the Android installer opens now keeps it closed in Full and Lite. Lite keeps an already verified APK for a later installation. An interrupted release check preserves the previously available update.
- Changing profiles or turning off programme alerts dismisses that profile's notifications on the TV. Following a programme retains its full guide title up to 240 characters, so long titles with a common prefix can be followed independently.
- [Release notes](guide/releases/2.7.12-preview.md).

## 2.7.11-preview

- Large IPTV catalogues use the space actually available in the channel cache. If an import fails, the previous channel lists remain available offline.
- [Release notes](guide/releases/2.7.11-preview.md).

## 2.7.10-preview

- Home, the screensaver and guide updates schedule the next minute before drawing so the clock and programmes advance when rendering spans a minute boundary.
- Opening the screensaver preview hides and stops Home widgets until the preview closes.
- An expired offline forecast keeps the manual city's time zone. Home and the screensaver identify a known automatic TV location while the forecast is unavailable.
- A damaged channel logo in the disk cache is fetched again. A failed or invalid refresh preserves the last usable logo.
- [Release notes](guide/releases/2.7.10-preview.md).

## 2.7.9-preview

- Full and Lite read guide times with abbreviated precision and offsets such as `-03:30`. Full keeps the next programme visible when several entries share the current time slot.
- Local HLS pause follows media redirects with fragments and preserves the buffer across temporary playlist outages. Streams with external audio or subtitles use the original master playlist to preserve the available tracks.
- When a playlist skips a segment, local pause preserves the identity and timing boundary of the media already buffered and removes failed partial downloads.
- Full and Lite refresh app shortcuts after a package update, including when the app changes its Android TV launch activity.
- [Release notes](guide/releases/2.7.9-preview.md).

## 2.7.8-preview

- Restoring or pairing settings between editions preserves local programme reminders. Antenna favourites and channel order match stations more accurately after a retune, and local Undo works when the tuner is unavailable.
- Recent additions in Plex and Jellyfin use the newest entry before grouping a series. Plex ranks recent additions across library sections before filling the home row.
- Library filters preserve long title searches, allow applying changes after leaving a loading option list, and page through server choices even when the total is unknown.
- Previous returns to the last page you visited in a library, filter, season or episode list, including when the server sends short pages.
- [Release notes](guide/releases/2.7.8-preview.md).

## 2.7.7-preview

- Full can find and download an official update from the repository catalog when the GitHub API is unavailable. A lagging catalog preserves a newer update that is already prepared.
- Lite shows the update channel for the installed package. M3U and XMLTV redirects now support URL fragments and preserve encoded characters in signed URLs.
- [Release notes](guide/releases/2.7.7-preview.md).

## 2.7.6-preview

- M3U playlists and their XMLTV guides follow redirects. Relative streams and logos resolve from the final playlist address, and HTTP redirects respect the source setting.
- Jellyfin shows the season’s own artwork in the season list and uses a matching poster when the series has no image.
- [Release notes](guide/releases/2.7.6-preview.md).

## 2.7.5-preview

- M3U playlists support relative channel, logo and guide URLs. Live TV keeps the last usable guide when an update fails.
- Plex resumes from the most recent playback position and clears empty recent additions. Jellyfin groups episodes before filling Continue watching.
- [Release notes](guide/releases/2.7.5-preview.md).

## 2.7.4-preview

- Full and Lite open Apps directly into a compact grid. In Full, a star beside an app name identifies a sidebar favorite.
- In Lite, pressing Up from the first row reaches Organize or Recent activity before the header widgets.
- [App drawer screenshots and release notes](guide/releases/2.7.4-preview.md).

## 2.7.3-preview

- Programme artwork now fades into the background behind the time ruler and first channel row in both Full and Lite.
- [Programme guide artwork](guide/releases/2.7.3-preview.md).

## 2.7.2-preview

- Fix the previous channel’s programme appearing over live TV after switching channels with Right on the remote. The current title, remaining time and upcoming programme now follow the channel being played across guide refreshes.
- [Live TV channel switching hotfix](guide/releases/2.7.2-preview.md).

## 2.7.1-preview

- Fix blank programme artwork on TVs configured with the public dobleM text guide. Vela fetches the artwork edition on the next guide refresh and keeps the previous listings available while it updates.
- [Guide artwork hotfix](guide/releases/2.7.1-preview.md).

## 2.7.0-preview

- Home decodes YouTube and Prime Video marks for the TV resolution and reuses validated layout and profile preferences while navigating.
- Full and Lite reuse measured guide labels. Full also keeps channel logo views when the same rows stay on screen and shares matching logo requests.
- Channel catalogues and guide databases migrate once. Programme pictures use a bounded input buffer, including on sources that omit the file size.
- [Measurements and test conditions](guide/releases/2.7.0-preview.md).

## 2.6.6-preview

- Remove the previous, Now and next controls from the programme guide. The channel rows use the extra height. Press Back when browsing the schedule to return to live on the selected channel.
- Lower the contrast of the vertical half-hour and programme dividers in Full and Lite.

## 2.6.5-preview

- Keep the entire programme photo in frame across landscape stills and posters. Blend its colours behind the time ruler down to the first channel in Full and Lite.
- Retry the selected photo once after a temporary network error. Switching listings cancels the retry.

## 2.6.4-preview

- Keep the selected programme's real photo when combining XMLTV and antenna listings. M3U and supported Xtream listings can also supply programme images.
- Choose the HDMI layout with the remote in Settings → Appearance in either mode. Remove the extra layout button from Inputs and fix focus cleanup when leaving the device cards.

## 2.6.3-preview

- Full and Lite give the programme guide a full-width artwork header. A gradient protects the programme information and the schedule stays clear below it.
- Full Home shows Continue watching above Recently added by default. The section editor can append optional shelves while keeping the profile’s saved order.

## 2.5.0-preview

- Full adds the Night cinema presentation to the Library Home editor. Recently added posters and landscape resume cards use existing library artwork and playback progress.
- Full and Lite share the new graphite navigation capsule. Opening it keeps the content stationary. Right and Back return focus to content, and OK opens a section. The YouTube shortcut retains its video shelf on Right.
- Navigation uses native vector icons and a short outline reveal. The menu honours the profile focus colour and reduced motion.

## 2.3.1-preview / Lite transition 0.18.6-preview

- Both modes: keep guide programme bounds, title baselines and schedule baselines unchanged when focus enters or leaves the current or next broadcast. Keep progress inside the same card.
- Both modes: wrap a selected long title only when its second line fits above the schedule at the chosen reading size.
- Both modes: retain the existing bounded guide during a same-record, same-window refresh; clear completed gaps, rebound channel records and new windows. Keep the selection details in sync even when guide focus is elsewhere.
- Verification: native Android 16 Full and Android 8 Lite regression, recorded before/after drawing coordinates, repeated minute ticks and redraws, current/next focus, 100/115/130% text, refresh completion and stale-data isolation. No new background work or image allocation in the guide.

## 2.3.0-preview / Lite transition 0.18.5-preview

- Full: automatic Media3/system selection, bounded per-channel successful-format/engine hints (32 entries, seven-day expiry), and explicit engine controls. Release the existing engine before creating another.
- Full: Fast/Balanced/Stable Media3 profiles with 2/4/8 MiB encoded-buffer targets; light mode and Android low-RAM devices clamp targets to 4 MiB. Decoder, graphics and total process memory are separate.
- Full: classify transient network, stalled playback, codec/format, missing-signal and access errors. Bound recovery to ten starts and 90 seconds per incident; preserve same-channel quality fallback and avoid probing all qualities after access refusal.
- Full: parse allow-listed per-signal M3U headers, retain them through encrypted catalogue merges and representative channels, and use them on HLS requests and the existing disk-backed pause path.
- Full: keep logo and text titles mutually exclusive in Home/Movies/Series, including same-title and relayout paths. Restore remote focus to frame-rate settings after Back.
- Both packages: portable engine/profile choices use strict validation and exclude learned connection hints and source headers. Lite does not initialise Full playback.
- Verification: real synthetic HLS/TS decoding, protected master/media/segments, local pause, Xtream HLS-to-TS learning, access/network recovery, one-engine teardown, title presentation, frame-rate controls, preference isolation and Android 8 Lite startup. A physical TCL check confirms picture and sound; network availability and device codecs still vary.

## 2.2.1-preview / Lite transition 0.18.4-preview

- Both modes: replace the detached voice outline with a compact microphone capsule when navigation is hidden or unavailable behind a modal. Track actual collapsed/expanded rail bounds, including reduced motion, and release window observers, animations and recognition on close.
- Search: display real channel logos and programme images. Full also shows Plex/Jellyfin posters through Home's existing authenticated artwork loader. Load only the displayed page; cancel subscriptions and release TV artwork on query/filter/page changes or pause.
- Full: fit decoded artwork to requested bounds, preserving aspect ratio and alpha. Remove abandoned requests from the bounded queue, retain surviving coalesced consumers and prevent old deliveries from replacing a new request.
- Full: recover corrupt disk artwork with one bounded download, validate before atomic replacement, and isolate concurrent writers with disposable temporary files.
- Both modes: clear stale programme art when rebinding cards, reuse unchanged bindings, coalesce visibility checks and fit localised 12-hour clock suffixes inside the existing widget.
- Verification: native Full search/artwork and voice-surface regressions on API 36, unified Lite on API 26, standalone Lite package isolation, six-language clock checks and synthetic before/after artwork allocation measurements. Physical remote-microphone validation remains device-dependent.

## 2.2.0-preview / Lite transition 0.18.3-preview

- Full: integrate poster selection with a restrained focus transition, single fine accent outline, short active-heading underline and graphite item counter. Lightly tint neighbouring pictures with a native paint and restore them when focus leaves the row. Respect reduced motion and high contrast without extra artwork, view-alpha layers, blur layers or a persistent animation clock.
- Full: cancel a pending backdrop when a quick direction change returns to the title whose artwork is already displayed, so a late image cannot replace the selected title's background.
- Both modes: replace the long Home layout form with an integrated draft editor, recycled section list and fixed Save/Cancel controls. Rename, reorder, hide and resize the available rows within each profile; preserve older layouts and credential-free backup/sync compatibility.
- Full: choose individual Continue watching services independently of Home's library, choose a library source per media row, and select cinema, compact or rows-only presentations. Fetch only enabled feeds in bounded pages using the existing workers. Other apps still depend on the Watch Next metadata they share with Android TV.

## 2.1.1-preview / Lite transition 0.18.2-preview

- Full: use item-specific Plex catalogue handoffs for current and legacy Android clients, separate series routes, retain a season’s parent series, preserve resume links and report launch failures instead of silently opening Plex Home. Native fixture tests cover the actual Home cards; physical Plex validation is pending.

- Both: restrict voice feedback to a feathered exterior sidebar contour, with no interior ribbons or microphone bloom. Keep actual collapsed/expanded bounds, speech response, reduced motion and foreground-only lifetime.

## 2.1.0-preview / Lite transition 0.18.1-preview

- A dedicated, paged Search view keeps results in Vela’s sidebar and removes the secondary settings menu. Filter by result type and use a two-column remote layout, with a larger-text variant.
- Each profile can show voice results or open the first ranked match, with typed searches always selectable. Scoped commands, cancellation and source guards remain enforced.
- Voice feedback stays on the sidebar, with soft flowing fields inside its actual collapsed or expanded bounds. The listening panel and background dimming are removed; permission and error controls appear only when needed. One foreground 30 fps clock respects reduced motion.

- Full: search every accessible movie/series library with bounded global Plex/Jellyfin queries. Keep other results when the guide or a provider fails; support explicit spoken provider names without including them in the title.
- Full: separate Xtream wire-read budget from encrypted indexing time, retain strict response/disk/record limits and cancellable imports, and show categories before a large first import completes. Confirmed the full catalogue and first video frame on a physical Android 14 box.

## 2.0.0-preview / Lite transition 0.18.0-preview

- One unified APK: first-run Full/Lite choice and reversible, PIN-protected mode selection in System settings. Preserve configured Full installs. Android 8–10 runs Lite; Full remains Android 11+.
- Reuse the native Lite HDMI, antenna and apps controllers with shared models; keep multimedia construction, extra font variants, Full screensaver and activation jobs inactive in Lite. Both modes update from the unified release channel.
- Final standalone Lite transition release: explicit same-signer consent and a temporary, one-use private profile grant. Preserve existing profiles, retain portable antenna/EPG and remote preferences, and exclude account/PIN/pairing material.
- Add native Android 8/16 mode, HOME, PIN and cross-package migration regressions and fresh English screenshots.


- Full: per-profile Home library selection, optional external Continue watching, separate latest-film/latest-series rows, unwatched and top-rated films, and up to six pinned collections. Preserve existing layouts; additional feeds are opt-in, bounded to twelve titles and use the existing cancellable worker and artwork cache.
- Full: a short, cancellable vertical scroll and text transition between Home rows. Respect reduced motion and retain row size choices and lazy poster loading.
- Both: integrated Vela voice search for assigned remote/keyboard buttons and the Search key. Show microphone readiness, partial text and an accent-coloured microphone halo and voice-responsive sidebar/panel glow in the existing theme; leave unassigned Google Assistant keys alone.
- Both: request microphone permission only on use, prefer an available on-device recognizer and otherwise use the installed speech service. Destroy the one-shot recognizer on completion, cancellation, profile change or leaving the foreground. No stored audio/transcript or background microphone service.

## 1.38.3-preview / Lite 0.17.2-preview — 2026-10-30

- Both: shorten the empty programme widget to Upcoming, keeping followed programme titles when available. Centre the weather symbol on the left and align temperature and location in one column on the right, within the existing widget bounds and cache budget.

## 1.38.2-preview / Lite 0.17.1-preview — 2026-10-30

- Both: show only the time in the clock widget, vertically centred in its existing card. Keep AM/PM on the same line when the 12-hour format is selected. No subtitle, extra worker or layout growth.
- Full includes the large-catalogue programme query fix from 1.38.1.

## 1.38.1-preview — 2026-10-30

- Full: resolve local channel aliases before programme rows in What to watch. Keep the indexed channel/start lookup with EPG offsets, encrypted payloads, genre filters, hidden channels and twenty-four-record pages. This avoids an expensive cross-product on large catalogues and older TV SQLite planners, without a new cache or worker.
- Lite remains at 0.17.0.

## 1.38.0-preview / Lite 0.17.0-preview — 2026-10-30

- Both: keep TV actions below the widget header and connect Up/Down navigation between the toolbar and widgets. What to watch now uses the TV canvas, direct time and genre filters, six programme cards per page, bounded 24-record batches and the shared programme sheet. Small thumbnails decode separately from large detail artwork, with one cancellable worker and no additional service. Lite omits the unused English asset catalogue; English continues to use the source fallback.

- Both: integrate automatic channel switching into a compact programme sheet, with grouped controls, an inline scheduled-time badge and stable remote focus. Toggle in place without restarting artwork requests or showing system toasts; keep the guide visible beneath one shared graphite treatment and omit empty artwork wells.

- Both: choose Switch when it starts on a future guide programme, cancel it from the same card, and change to its channel automatically while Vela is visible. Save at most sixteen one-shot choices per local profile, keep source/channel identity checks, skip missed starts and stop the single timer on pause. No service, alarm, new permission, URL storage, backup or sync of viewing plans.

- Both: native header widgets for clock, optional weather, date, next followed programme and a TV/HDMI/Apps shortcut. Select and order up to four in Appearance → Home widgets. Clock format, city search and per-profile portable choices stay in the integrated theme.
- Both: reuse the foreground minute tick and existing cached guide/weather data. Hidden weather closes its worker; no new service, alarm, permission, background widget provider or artwork cache. Lite includes only the shared weather client and neutral defaults.
- Full: keep the clock updating across integrated settings and tools, and fit update hints below the page title without overlapping the library badge.

## 1.37.1-preview — 2026-10-28

- Full: fix local live pause startup for redirected HLS sources. Follow bounded media redirects and resolve all relative media addresses against the final playlist location. Preserve account transport, normal TLS validation, disk limits and one-player behaviour.
- Add a native regression that fails with the published 1.37.0 buffer and passes with the fix. Check playlist, segment and initialisation URLs, redirect loops, invalid schemes and cleanup.
- Lite remains at 0.16.0; no change to antenna playback.

## 1.37.0-preview / Lite 0.16.0-preview — 2026-10-28

- Learn a remote button in Settings → System → Remote shortcuts, then choose separate short and long press actions.
- Open Home, Live TV, Apps, HDMI inputs, Search, voice search, Settings, Profiles or any installed app, in the existing Vela theme.
- Keep mappings private to each profile and portable in validated, credential-free backups. Previous Search, Voice and Profiles shortcuts are preserved.
- Retain the original short press when only a long press is customised. Repeated, cancelled and interrupted presses do not run duplicate actions; backgrounding clears the pending timer.
- This uses buttons Android delivers while Vela is on screen. Navigation, Back, power, volume and channel controls stay available. Firmware-reserved buttons and global remapping inside other apps are not promised.
- No new permission, accessibility service, background service or artwork cache. Available in all six menu languages.


## 1.36.0-preview / Lite 0.15.0-preview — 2026-10-28

- Full: compact the cinematic Home header and Continue watching cards. Keep original platform logos and remaining time inside the artwork, above progress, and expose Latest uploads on entry. Preserve remote row headings, artwork proportions, row-size choices and bounded image loading.

- Both: route the remote voice/search keys and Android search intents into the integrated search page. Keep one recognizer request, preserve its profile through Activity recreation, and deliver accepted speech only after foreground restoration. Cancelled keys/results do not execute commands.
- Both: assign an available remote button to Search by voice from Remote & diagnostics when firmware reserves the Google Assistant key. Keep shortcut capture, collision handling, backup and compatible preference sync in the existing theme.
- Both: separate search from explicit open commands, understand common app/channel/input phrases and spoken HDMI numbers, keep ambiguous choices in the themed results, and route Tonight/genre requests directly to programme discovery. Let the installed speech service choose its spoken language independently of Vela's menu language.
- Both: prioritise exact app/channel matches before partial names while keeping bounded, gap-free search pages. No resident microphone, new service, image cache or permission. Native tests use synthetic speech and an actual external Activity result round trip; physical Google Assistant interception remains device-dependent.
- Both: explicit app/input/channel/library voice requests only query the requested domain. Full searches existing M3U/Xtream records without refreshing a playlist, including category-only caches; SQLite/tuner search cancellation lets a new request replace an expensive guide query on the existing worker.
- Full: reopen channel Recent activity by its stored source and channel identity, rather than searching the first page of a display name. Reuse indexed M3U/Xtream records and the existing encrypted shortlist, preserving quality alternatives and hidden-channel rules.
- Lite: resolve the recent antenna identity against the full tuner catalogue before applying visibility, so hiding an identically named channel cannot break the shortcut. Enter the TV destination when reopening playback.
- Both: discard asynchronous shortcut results after leaving the originating screen, changing profile or losing the foreground. Native remote regressions reproduce the failures with the published APKs and pass with these corrections. No new cache or background service.

## Vela 1.35.1 Preview and Vela Lite 0.14.1 Preview · 2026-10-27

- Move the profile-local Recent activity action into Apps, beside drawer controls, with original app/device artwork and explicit remote focus routes. Keep Home artwork and Lite HDMI cards clear.
- Reserve the in-app Vela mark for the main Settings header; use a neutral profile affordance in Lite and text-only personalisation headers.
- Refine the existing native vector identity and matching Android launcher assets without adding raster artwork, a cache or background work.

- Both: continuous full-screen backgrounds when opening navigation and switching menu tabs. Full reuses the existing artwork and fades outside the shrinking foreground; integrated settings, live TV and tools share a stationary graphite canvas. Lite keeps its existing black/graphite choice. No extra bitmap, image cache, service or decoder.
- Native regression coverage checks stationary background bounds, settings tabs, embedded tools, twelve language/text-size combinations per edition and cinematic artwork with expanded navigation.
- Lite: return to the current guide after asynchronous metadata rebuilds, discarding detached focus references and retaining the selected channel.
- Full: enter the first channel when paging down in the guide and the last when paging up, including catalog boundaries. Preserve selection when programme data arrives. Shared timeline data resets stale row positions when channel identities change.
- Full: make What to watch reachable by explicit remote focus routes from the source/organise controls and return to Guide or Watch now according to the chosen view.
- Both: explicit EPG corrections select the matching guide logo before provider/native artwork; decoded caches include the chosen EPG identity. Restoring automatic matching restores the original logo. Existing image budgets remain unchanged.
- Product Design audit follow-up: keep the entire inactive screen visible beside expanded navigation with one shared right-anchored View transform. Restore full size and position on return; apply immediately with reduced motion. No extra bitmap, image load or background runtime.
- Lite: Back closes expanded navigation and restores the selected device/control; Right on the active section reuses that content instead of rebuilding it. Clear stale focus references when content is replaced.
- Both: improve HDMI port-label contrast on bright original brand colours using the existing text node and one passive background.
- Both: use the accurate Recent activity caption for app/input/channel reopening, with six translations.
- Both: give expanded navigation an opaque graphite surface independent of content artwork; remove Full's sidebar scene image and blur path. Share passive native chrome, readable labels, profile hit areas and distinct active/focus states.
- Full: separate pinned apps, bound original brand-icon decoding to 96 pixels, and position the information action after variable playback captions to prevent overlap.
- Native navigation checks cover six languages, normal/large text, D-pad return, opacity and bounded images. Full additionally verifies the expanded panel remains identical when actual movie artwork changes.
- Refine the shared graphite surfaces, hierarchy, remote focus and Home composition. Keep the sidebar and original provider/device artwork.
- Open visual customization directly from Appearance in Full. Quality and performance remain available from that page.
- Make Lite settings scrollable, remove overlapping appearance options, and retain the last focused option in settings and tools.
- Allow remote scrolling through complete synopses; keep native detail and broadcast actions in the existing shell.
- Align HDMI feature panels across editions, clarify focused app icons, reduce the TV discovery action and prevent the EPG time marker crossing programme text. Group next-programme information in a passive player card.

- Both: previewable Cinema, Compact and Minimal styles; consistent focus; richer programme information and original EPG artwork; expanded guide selection without moving channel rows.
- Full: native movie/series information, on-demand paged seasons and episodes, and account-bound Plex/Jellyfin collections pinned to Home with three-row/eight-title limits.
- Both: one profile-local last-activity card and a temporary performance lab with process memory, actual frame timings, first-draw timing and a local baseline. No monitoring service.
- Visible-only programme images, bounded transfers/decodes, cancelled work and an ephemeral 512 KiB artwork cache. Full optional XMLTV metadata has separate storage budgets; Lite retains its independent tuner runtime.
- Full: optional content frame-rate matching, with Off, Seamless only and Allow display switching in integrated TV settings and playback controls. Device-local policy; one existing engine, bounded timestamp inference and restoration on pause/exit.
- Direct HLS/TS/archive playback with the optional engine, same-signal system-player fallback, audio-only handling and normal archive completion.
- Both: reusable playback rows, fewer repeated preference/track operations, preserved focus and caption intent. Full additionally avoids unchanged surface layouts and empty-caption allocations; shared transport helpers remove duplicate branches.
- Native old/new control comparison: 164 versus 4 row views for forty option changes. This measures view creation, not whole-app RAM. Cadence, lifecycle, source fallback and existing playback/UI regressions are checked separately.

## Vela 1.30.1 Preview and Vela Lite 0.10.1 Preview · 2026-10-26

- Settings and personalisation tools remain inside the launcher sidebar, with quieter graphite rows, clearer typography, consistent focus and preserved positions during asynchronous work.
- Shared in-channel information: contrast-aware logo, clock, progress and next programme. Left reaches controls, Right opens channels, Back closes information before leaving. Introductory badges and information hide after playback is ready.
- Lite: prevent a focus-triggered category reset when opening or returning from the language picker; verified with the remote and all six languages.
- Cleaner channel drawer and playback controls, on-demand sleep timer, persistent Lite logos during metadata updates, and Android 8–9 gradient compatibility.
- Explicit Save/Cancel home editor, own Watch later, settings PIN and guest space, Android voice search and a compatibility assistant in both editions.
- Full: independent Plex/Jellyfin accounts per profile, optional combined libraries, bounded merged Home rows and account-bound Watch later resolution.
- Trusted EPG event identifiers for cross-channel grouping; similar programme titles alone do not identify one event.
- Native layout, focus, lifecycle, playback, profile and bounded-storage tests; refreshed English Full/Lite galleries and six-language previews. No new service or background decoder.

## Vela 1.28.1 Preview and Vela Lite 0.8.1 Preview · 2026-10-26

- Add complete French, German and Italian catalogues alongside English, Spanish and Portuguese in both editions. All six languages support explicit selection and Android system-language detection.
- Locale-aware dates and metadata requests, translated mobile setup and legacy weather/recommendation labels. Content titles and connected accounts retain their source text.
- The picker fits all seven choices, including System language. One bounded catalogue remains loaded; no translation network service runs in Vela.
- Native six-language settings and recreation tests, catalogue/placeholder checks, and refreshed selector screenshots in both galleries.

## Vela 1.28.0 Preview and Vela Lite 0.8.0 Preview · 2026-10-26

- Complete English, Spanish and Portuguese menus in both editions, including shared tools, guide actions, playback controls and local phone setup. Choose an installation language or follow Android; unsupported system languages fall back to English. Provider content keeps its original text.
- A bounded catalogue for the selected language only, an atomic cross-process language record and immediate Activity recreation when the choice changes. No translation service or permanent worker.
- English project pages, installation, feature, privacy and development guides. Refreshed native 4K English galleries with demonstration data and per-image provenance.
- Includes the shared tools and playback work prepared in 1.26/1.27 and Lite 0.6/0.7 below. Those local preparations were not separate public releases.
- Localisation parity and placeholder checks, real language selection and recreation tests for both APKs, and existing library, update, guide and package checks.

## Vela 1.27.0 / Lite 0.7.0 · local development · 2026-10-26

- Home row order, visibility and size in Full; HDMI/TV/apps sections in Lite. App folders and drawer ordering with original icons.
- Temporary ten-minute local HTTPS phone setup for apps, folders, favourites and reading size; Full also supports sidebar and M3U/Xtream connection setup.
- Explicitly paired preference sync on opening Vela, certificate pinning and local-conflict review. Accounts, provider URLs and history are excluded.
- Manual EPG identity/time corrections with search and preview. Discovery covers Now, Tonight and the next 48 hours using actual source categories and paged queries.
- Themed audio, supported subtitle, aspect and signal controls. Native antenna pause is offered only when the manufacturer declares support.
- Optional Full HLS pause/rewind: one Media3 decoder and private disk ring bounded to 15 minutes/256 MiB, cleared on exit. Unsupported or protected streams retain direct playback.
- Past programmes only for M3U/Xtream sources advertising a compatible archive; up to 24 previous guide hours. Lite has neither IPTV nor Media3.
- Cancellable sessions, sockets and jobs; native HTTPS, origin checks, sync/conflicts, SQL, real pause/seek and synthetic archive playback tests.

## Vela 1.26.0 / Lite 0.6.0 · local development · 2026-10-25

- Shared Your Vela tools: unified search, backups, reading controls, programme follows, profiles and remote diagnostics in the existing theme and Activity.
- Reviewed local JSON import/export, validation, recovery and undo. Accounts, tokens, passwords, provider URLs and history are excluded.
- Portable local Xtream organisation and stable antenna identity recovery after a rescan; ambiguous matches are not guessed.
- Paged search across apps, HDMI, channels and guide; Full adds Plex/Jellyfin. Text size, guide density, margins and contrast controls.
- Up to six local profiles with separate layouts and organisation. Device accounts remain shared.
- Programme follows and optional approximate reminders, local remote diagnostics and configurable shortcuts. No permanent service.

## Vela 1.25.2 / Lite 0.5.1 · 2026-10-25

- Channel organisation adopts Vela's graphite settings theme, category icons, rounded rows and configured accent.
- Guide underlay is hidden while editing; stable focus, recycled rows, clean cancellation and resource release in both editions.

## Vela 1.25.1 · 2026-10-25

- Source and Organise controls stay inside the category header without overlapping the guide date.

## Vela 1.25.0 / Lite 0.5.0 · 2026-10-25

- Reorder favourites with OK and arrows; hide and restore channels/categories without changing the source or tuner database.
- Recent successful channels, bounded to twelve per source, plus Previous channel. Hidden entries are skipped.
- Encrypted M3U/Xtream history; filtering before counting/pagination; stable antenna identity handling after rescanning.

## Vela 1.24.0 / Lite 0.4.0 · 2026-10-25

- Hold OK for favourites throughout guide and playback without also triggering the short action.
- List/Favourites drawer, stable focus on refresh/removal, browsing without retuning, direct CH+/CH− and return to the selected channel.
- Bounded pages, one player and native 720p/4K drawer geometry checks.

## Vela 1.23.1 / Lite 0.3.3 · 2026-10-25

- Next programme card beside current playback information, timed from the guide and hidden when unavailable.
- Bounded current/next retention, long-programme lookup and responsive controls.

## Lite 0.3.4 · 2026-10-25

- Public repository fallback feed when GitHub's unauthenticated release API is rate-limited. Size, SHA-256, package and signature checks remain required.

## Vela 1.23.0 / Lite 0.3.2 · 2026-10-25

- Categorised graphite settings, integrated update panel, stable focus and state restoration.
- Lite compatibility for Android 9/10 package managers that omit SigningInfo for downloaded APKs; exact signature, integrity and package validation retained.

## Lite 0.3.1 · 2026-10-25

- First public Lite release: HDMI device profiles, native antenna guide with optional dobleM schedules, favourites, apps and integrated settings.
- Automatic Lite update checks/downloads, permission-return continuation and installed APK cleanup.

## Vela 1.22.0 · 2026-10-24

- Shared graphite palette and accent across Home, settings, TV and inputs. HDMI device icons use brand colours as local vectors.
- Event-driven physical/CEC port grouping, connected-device detection and optional manual device profiles.
- OK launches pinned apps; Right keeps shared YouTube rows in Vela. Settings, accounts, apps, inputs and sources mount in Home with bounded navigation history.
- Private forms block screenshots; system permissions, installer, OEM settings and recovery remain Android-owned surfaces.

## Vela 1.21.0 · 2026-10-22

- Live TV inside Home with shared sidebar, clock and weather; TV immediately follows Home.
- Guide is the migration default; Guide/Channels choice moves to Settings. Six enlarged rows, left categories, bottom time controls, logo, progress and remaining time.
- Full-width channel cards with vertical category switching. Playback information auto-hides; Right opens paged channels without replacing the decoder.

## Vela 1.20.2 / 1.20.1 / 1.20.0 · 2026-10-22

- Themed Plex linking/server selection. Downloaded update APK cleanup after installation.
- Reliable Android installer hand-off and continuation after unknown-source permission, including process recreation, expiry and retry checks.

## Vela 1.19.1 · 2026-10-22

- Live sources narrowed to M3U, Xtream and antenna; obsolete third-party web and TiviMate integration removed.
- Indexed grouping of same-channel qualities, bounded disk guide, original channel logos and public dobleM XMLTV default.

## Vela 1.16.0 · 2026-10-21

- Native Xtream connection, encrypted credentials/favourites, provider categories and paged guide/playback. Synthetic API and video regression tests.
- Horizontal guide development and bounded remote navigation.

## Vela 1.15.1 / 1.15.0 · 2026-10-21

- Resume installation after Android permission with an expiring request tied to the exact verified APK.
- Server-backed Plex/Jellyfin filters and ordering, independent Movies/Series selection, newest additions first and paged filter values.

## Vela 1.14.0 / 1.13.0 · 2026-10-21

- Hold OK to mark a Plex/Jellyfin film or episode watched; server-backed next episodes and refreshed Continue watching.
- Jellyfin connection, original artwork, resume progress, latest additions, paged libraries and official Android TV app hand-off.

## Vela 1.12.1 / 1.12.0 · 2026-10-21

- Automatic update checks/downloads default on while respecting existing opt-outs. Daily foreground checks, bounded download and SHA-256/package/version/signature validation.
- Android installation confirmation remains required. Home scrolling keeps selected content and headings visible.

## Vela 1.11.0 · 2026-10-21

- Uniform widescreen Continue watching, separate recently added posters, row-edge fades and seamless full-height artwork background.

## Vela 1.10.4 / 1.10.3 · 2026-10-21

- Live programme progress and remaining duration on channel cards, refreshed by the existing minute timer. Durations above an hour use hours and minutes.

## Vela 1.10.2 / 1.10.1 · 2026-10-21

- Original adaptive app icons, large rounded square layout, sidebar favourites first and recycled cells with bounded local icon caches.

## Native 4K gallery / Vela 1.10.0 · 2026-10-21

- Authorised original movie artwork with anonymised demonstration state, Movies and Series previews, six accent colours, three poster sizes and background intensity controls.
- Earlier features include paged Plex libraries, separate Continue watching, bounded artwork caches, configurable sidebar, clock/weather, two screensaver styles and live TV favourites/guide. Historical web integrations were subsequently removed.
