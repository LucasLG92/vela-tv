# Your channels, inside Vela

[Guide index](README.md) · [Screenshots](../gallery/README.md#television-in-the-same-home) · [Remote controls](INTERFACE.md)

Open **Live TV** below Home in the sidebar. In Full, choose **Guide** or **Channels** in **Settings → Television**. Open **Playlists and settings** there to connect M3U, Xtream or antenna. In Lite, open **Settings → Television → Channels and tuning** for antenna TV.

[![Programme guide with current and upcoming broadcasts](../gallery/previews/176-guide.webp)](../gallery/176-guide.webp)

## M3U playlists

Open **Playlists and settings → Configure M3U playlist**. Enter the playlist URL and optional XMLTV address. An EPG declared in the playlist header can be used automatically. Choose Save and use M3U.

HTTPS is preferred. An explicit HTTP option is available for playlists/signals that require it; HTTP traffic is not encrypted. Private URLs are entered in protected forms and stored encrypted on the device.

EXTINF metadata, EXTGRP categories, original logos, guide IDs and up to four direct signals per ID are supported. Same-ID quality variants remain alternatives of the channel. Browser pages and extraction rules are not executed. The initial public playlist is TDTChannels and can be replaced by your own.

## Xtream

Open **Playlists and settings → Xtream account**. Enter server, username and password, connect, then open your channels. Each installation uses its own account; no personal account is bundled.

Use HTTPS when offered. HTTP requires an explicit choice. The account is validated before saving. Live categories and programmes depend on the server. Provider film/series VOD libraries are not imported. Compatible advertised catch-up archives are supported separately; Vela does not record the provider's channels.

## Antenna

Select Antenna to read already tuned, unblocked channels in the television's native order. Android supplies available logos and schedules, and the TV's tuner supplies playback. Vela does not retune, reorder or modify the manufacturer's database.

You need a compatible television tuner, previously tuned channels and an antenna cable carrying a signal. A TV box without a tuner cannot gain antenna reception from Vela. Tuning settings open only when you request the manufacturer's controls.

Saved channels may remain listed without reception; playback then reports No antenna signal. [Vela Lite](../lite/README.md) uses this native route without M3U/Xtream engines.

## Find and organise

Hold OK for the channel menu, including Add/remove favourite, guide correction and organisation. Open Organise to move favourites with OK and Up/Down, hide/restore channels, show/hide categories or clear recent history. Back cancels a pending move.

Preferences are source/account scoped, with up to 128 manual favourite positions, 256 hidden channels, 512 hidden categories and twelve recent successfully opened channels. Hidden categories do not remove their channels from All channels. Hidden channels stay in the source but leave visible lists and recent navigation. Previous channel uses the visible successful-playback history.

Catalogues are indexed on disk before paging; hidden-channel filters apply before counts. Quality grouping is conservative: country, region, category and time-shift variants stay distinct. Full Vela prefers a supported quality and can try another same-channel signal after failure. Exhausted alternatives require an explicit retry instead of an endless loop.

## Guide and EPG

Guide is the default view. It shows a three-hour window and normally six channels. Categories open over the guide without moving the time ruler. Back closes the list. In Channels view, Up and Down change lists while retaining the column when possible.

Left and Right explore programmes. If the source provides replay, Left can browse earlier listings. At the earliest available window, Left opens the categories. Press Back while browsing to return to the present. OK opens the live channel or the details of an upcoming or past programme. Hold OK for channel actions. The header shows the channel logo, title, time and progress when available.

The initial external XMLTV is [EPG dobleM](https://github.com/davidmuma/EPG_dobleM). It is streamed into a bounded private index, refreshed when used after four hours; a failed import keeps the previous index. Future listings cover up to 48 hours, with up to 24 previous hours for supported archives in Full. Per-block reads and decoded logos stay bounded. Channel IDs and normalised names are matched conservatively, and ambiguous aliases are refused. If an external current programme is missing, the source/native guide can fill it.

Guide corrections lets you explicitly choose an identity and adjust its time offset. Open **What to watch** from the TV action row to browse **Now**, **Tonight** or **Next 48 hours**, then filter by the genres available in your saved EPG. Programme cards show the channel, time and live progress. Open a card to watch, follow it or save it for later; use **Back to guide** to return to the channel schedule. The view shares Vela's TV canvas and sidebar in Full and Lite. [Tools, matching and limits](YOUR-VELA.md).

## While watching

| Control | Action |
| --- | --- |
| OK | Show/hide programme information; retry if all signals failed |
| Hold OK | Channel actions, including favourites |
| Left | Show information; when visible, open playback controls |
| Right / Up / Down | Open the channel drawer without stopping video |
| OK in drawer | Switch to the selected channel |
| Left / Back in drawer | Close it and keep watching |
| CH+ / CH− | Change channel directly, across pages |
| Previous channel / LAST_CHANNEL | Return to the previous available channel |
| MENU | Toggle audio, supported subtitles, picture format, sleep timer and signal controls |
| Back | Close an overlay, then dismiss information; with neither visible, return to the guide |

The introductory live/quality badges disappear after three seconds once playback is ready; programme information hides after five seconds. Up next shows the next valid airing. Drawer rows include logo, current programme, progress and remaining time, using hours and minutes above an hour. Browsing reuses the current decoder. [Full and Lite remote reference](PLAYER.md).

## Multiview

1. While watching, open **MENU → More → Multiview** and choose another channel.
2. Use the remote arrows to select the window you want to hear. Press **OK** to add another channel, return to full screen or remove the selected window. Press **Back** to return to a single channel.
3. If an IPTV window fails, select it and press **OK → Try again** to reopen that window while the other tiles continue.

**Full IPTV** supports two to four M3U or Xtream channels. When using Xtream, set **More → Multiview format** before opening the board to prefer **HLS** or **MPEG-TS**. **Automatic** is available, and Vela uses formats supplied by the account. Simultaneous playback varies by provider and device. [Format and buffer details](PLAYBACK.md#multiview-format-and-buffers).

**Antenna in Full and Lite** requires at least two tuners reported by the TV for the current antenna input. Choose channels from that input. The number of available tiles depends on the tuner capacity. If the TV interrupts the main antenna channel, Vela returns to single-channel playback.

## Pause, rewind and past programmes

Optional local HLS pause buffers only the selected clear compatible stream on private disk. It is off by default, bounded to 15 minutes/256 MiB/240 segments and cleared on exit. One Media3 decoder is created only for this path, replacing the framework decoder. Unsupported/protected HLS continues direct playback without claiming local rewind.

Antenna pause works only when the OEM tuner advertises time-shift support. Audio delay is controlled by the television's sound settings.

M3U archives require an explicit supported `catchup` mode and `catchup-source`; channel or header defaults can declare `catchup-days`. Supported default/append templates use known time/duration placeholders. Xtream archives require `tv_archive` and a valid duration, account identity and server time zone. Select an ended programme from the available past-day guide only when it is within that source's archive range. Formats not declared by a provider are not guessed.

No accounts, passwords, playlist URLs or recordings are published with Vela. [Privacy](PRIVACY.md) · [Compatibility](COMPATIBILITY.md).

## Switch to an upcoming programme

Select a future programme in the guide or open **What to watch → Tonight** or **Next 48 hours**. If several channels carry the same event, select **Choose a channel** and pick the station first. Choose **Switch when it starts** to schedule that airing. The card confirms the start time. Reopen it and select **Cancel switch** to undo your choice.

Vela needs a start time and a channel it can identify in the active source. **Watch channel live** opens the current broadcast immediately.

Vela changes channel when the guide says the programme starts, while Vela is on screen (including during another live channel). Both Full and Lite support it. Full keeps the chosen M3U, Xtream or antenna source; Lite uses the tuner’s stable channel identity where available. Hidden, removed or unavailable channels are not opened.

These are local, per-profile viewing plans: up to 16 starts over the next 48 hours, with one channel per start minute. They survive reopening Vela before the start. An airing that starts while Vela is closed, behind another app or in standby is skipped; it does not unexpectedly launch later or turn on the television. If the guide revises a start while Vela is reading that channel, the switch follows it when the full title and end time still match a single airing and the revised time is free. If a broadcaster changes both times or the listings are ambiguous, the original choice stays in the list. Open **Programmes > Scheduled channel switches** to see the channel, date and time and cancel any pending choice with the remote.

There is one main-loop timer only while Vela is visible, no resident service or new permission, and no parallel player. Plans contain channel references and times, not stream URLs, tokens or artwork, and are excluded from backups and preference sync.
