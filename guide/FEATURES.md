# Explore Vela

**Samsung TV** · [Try the Tizen beta](../tizen/README.md). The guide below covers Android TV and Google TV.

[Guide index](README.md) · [Using your remote](INTERFACE.md) · [Release history](../CHANGELOG.md)

[Español](FEATURES.es.md) · [Install and update](INSTALL.md) · [Full and Lite](UNIFIED.md) · [Gallery](../gallery/README.md)

## Library

- Plex/Jellyfin original posters and backgrounds, with independent profile accounts and an optional combined library.
- Separate Movies and Series, newest additions first, server-backed filters and pages of up to 24 titles.
- Landscape Continue watching with available progress/remaining time, watched actions and next available episodes.
- Recently added keeps the source artwork visible. The action appears below the selected poster. Hold OK for details.
- Pause on Series for episode progress and other unfinished shows. Movies reuses available posters from Home.
- Provider-app playback; compatible Watch Next data from other installed apps.

## Live television

- Full: direct M3U, Xtream and antenna sources. Lite: the television's native antenna only.
- The horizontal guide keeps the schedule in place when browsing. Categories open over the grid. Switch to channel cards in Settings.
- Original logos, current/next programmes, hours/minutes remaining and progress.
- Hold-OK channel actions and favourites, custom order, hidden channels/categories, recent and previous channel.
- Full groups compatible channel variants and can try another signal for the same channel.
- Full IPTV Multiview supports two to four windows with audio on the selected window. Add or remove channels with the remote and retry a failed IPTV window independently. Xtream can prefer HLS or MPEG-TS where available.
- Full and Lite offer antenna Multiview when Android reports at least two tuners for that input. [Setup and controls](IPTV.md#multiview).
- Press **OK** for the current programme, its remaining time and what follows. Press **Right** to browse while the current channel plays. The bars mark the playing channel and the highlight follows the remote.
- With programme information visible, press **Left** for playback controls. The remote skips unavailable groups and keeps the selected track in focus through repeated updates. **More** includes the sleep timer.
- Manual EPG identity/time correction and genre-based Now/Tonight/48-hour discovery.
- Optional compatible clear-HLS pause/rewind and advertised provider archives in Full; OEM-supported antenna time shifting in both.

## Apps and devices

- Original app icons, an expandable sidebar, hold-OK reorder/unpin and app folders.
- Full sidebar OK launches the app; Right on YouTube opens available shared rows.
- HDMI/CEC connection state, original brand symbols and manual device profiles.
- Inputs also lists mounted USB and SD storage. Browse folders and open a file with an installed app.
- Per-profile visible apps, recent apps and recently installed apps. Compatible apps can pin shortcuts when Vela is the default Home.
- Integrated settings, accounts, source forms, updates, apps and inputs in the same Home host.

## Personalisation

- Shared graphite design, accent colours, poster sizes and background intensity.
- Full Home-row order, names, visibility, size and library source; independent Continue watching services; Night cinema, Cinema, Compact and Rows only presentations. Lite Inputs/TV/Apps destination order, names, visibility and size.
- Text size, guide density, higher contrast, screen margins and reduced motion.
- Up to six local profiles; Full Plex/Jellyfin accounts are independent per profile.
- Settings PIN and guest space, own Watch later list, voice search through Android and a compatibility assistant.
- Validated backups, restore preview and Undo.
- Temporary local HTTPS phone configuration and explicit foreground peer preference sync without credentials.
- Programme follow/optional cached alerts, scheduled channel switches, Watch later, remote shortcuts and local diagnostics.
- Up to four Home widgets, including a three-day forecast with °C/°F, Now playing with supported controls, and Quick access to Bluetooth or Wi-Fi.
- English, Spanish, Portuguese, French, German and Italian, manually selected or following Android; neutral English fallback.

## Screensaver and updates

Full Vela offers aerial videos or original library artwork, with optional clock/weather and a demonstration preview. Lite keeps the television's own screensaver.

Both modes check the unified GitHub release feed. The separate Lite feed ends at its archived migration build. They can download automatically, verify APK identity/integrity/signature and resume after installation permission. Android asks for confirmation; completed updater files are cleaned.

## Resource care

Paged catalogues, indexed EPG, bounded image caches, one session for ordinary playback, separate sessions for active Multiview tiles and disposable screen workers. Home has no background video. Only one language catalogue is retained. Optional HLS history uses bounded disk storage. Lite mode leaves Full library/IPTV/Media3 paths inactive and has no resident service; only the separate legacy Lite binary excludes those clients entirely.

[Full gallery](../gallery/README.md) · [Lite gallery](../lite/gallery/README.md) · [Tools and limits](YOUR-VELA.md) · [Compatibility](COMPATIBILITY.md)
