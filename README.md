<div align="center">

# Vela

### One Home for your library, live TV and HDMI.

A free, open-source launcher for **Android TV** and **Google TV**. Choose what appears when you turn on the TV. No adverts or sponsored rows from Vela.

**[Download the preview](https://github.com/LucasLG92/vela-tv/releases/tag/v2.7.49-preview)** &nbsp; · &nbsp; **[Installation](guide/INSTALL.md)** &nbsp; · &nbsp; **[Screenshot tour](gallery/README.md)** &nbsp; · &nbsp; **[Español](guide/FEATURES.es.md)**

[![Vela Home with The Last of Us, playback progress across three services and a row of recently added posters](gallery/previews/170-home.webp)](gallery/170-home.webp)

</div>

Pick up an episode, see what starts next on TV or switch to your console. The left sidebar keeps your favourite apps one press away. Set up a different Home for each person who uses the TV.

[Library](#your-library) &nbsp;·&nbsp; [Live TV](#live-tv) &nbsp;·&nbsp; [Full or Lite](#full-or-lite) &nbsp;·&nbsp; [Customisation](#make-it-yours) &nbsp;·&nbsp; [Get started](#get-started) &nbsp;·&nbsp; [Documentation](guide/README.md)

> **Preview** &nbsp; The [signed download](https://github.com/LucasLG92/vela-tv/releases/tag/v2.7.49-preview) is **2.7.49**. These screenshots show the interface on `main`, including [changes since that release](CHANGELOG.md#unreleased).

<a id="start-with-what-you-watch"></a>
<a id="your-collection-takes-centre-stage"></a>

## Your library

Bring **Plex and Jellyfin** together or keep them on separate shelves. Put Continue watching first, give new films a row of their own and pin a collection you keep coming back to.

| Find a film | Pick up a series |
| --- | --- |
| [![Movie library with provider, filters and sorting controls](gallery/previews/173-movies.webp)](gallery/173-movies.webp) | [![Series library with a selected show and its artwork](gallery/previews/174-series.webp)](gallery/174-series.webp) |

- **See what fits your evening.** Unfinished titles show playback progress and time remaining when available. Next episodes can come from Plex On Deck and Jellyfin Next Up.
- **Browse the whole collection.** Filter and sort with your server's options. Vela loads the library in pages and opens the selected title in its player app.
- **Choose which services appear.** Other apps can contribute through Android TV's Watch Next and shared rows. Their availability depends on each app.

[Library filters](guide/LIBRARY-FILTERS.md) · [Continue watching](guide/CONTINUE-WATCHING.md) · [Connect Jellyfin](guide/JELLYFIN.md)

<a id="make-room-for-live-television"></a>
<a id="también-hay-sitio-para-el-directo"></a>
<a id="live-tv-belongs-here-too"></a>

## Live TV

[![Programme guide with Sintel artwork, current selection, channel logos and the next programme](gallery/previews/176-guide.webp)](gallery/176-guide.webp)

**Browse by time or by channel.** See what’s on now, explore tonight by genre or choose an upcoming programme and ask Vela to switch when it starts. Keep Vela open for scheduled switches.

| Channel view | What to watch |
| --- | --- |
| [![Live TV channel cards with logos and time remaining](gallery/previews/177-channels.webp)](gallery/177-channels.webp) | [![Programme finder with time and genre filters](gallery/previews/178-discover.webp)](gallery/178-discover.webp) |

Press **Right** while watching to browse without leaving the picture. Hold **OK** on a channel to organise favourites. Hide unwanted groups, correct a guide match or return to your previous channel.

Full supports **M3U and Xtream** and can try another matching signal when a stream fails. **Multiview** can play up to four IPTV channels if your provider and device allow it. Both modes support antenna TV and, on compatible hardware, multiple tuners.

[Set up live TV](guide/IPTV.md) · [Multiview](guide/IPTV.md#multiview) · [Player controls](guide/PLAYER.md)

<a id="one-download-two-ways-to-use-it"></a>

## Full or Lite

**One APK, two modes.** Choose on first launch. On Android 11 or later, switch in **Settings → System → Launcher mode**. Your saved settings stay on the device.

| | Full | Lite |
| --- | --- | --- |
| Best fit | A TV or box for films, series and live TV | A TV used mainly for a console, box or antenna |
| Android TV / Google TV | Android 11+ | Android 8.0+ |
| Home layouts | Library, Television, HDMI and apps | Television, HDMI and apps |
| Apps, HDMI and antenna guide | Yes | Yes |
| Plex, Jellyfin, M3U and Xtream | Yes | Inactive |

[![HDMI devices and their connection state in the Lite interface](gallery/previews/190-lite-home.webp)](gallery/190-lite-home.webp)

HDMI previews and antenna channels require access from the TV manufacturer. An external Android box cannot control the built-in tuner or HDMI inputs of a separate TV through Vela.

[Explore Lite](lite/README.md) · [Check compatibility](guide/COMPATIBILITY.md) · [Moving from the old Lite APK](guide/UNIFIED.md#moving-from-the-old-standalone-lite-app)

<a id="make-it-your-home"></a>

## Make it yours

| The shortcuts you use | The view you prefer |
| --- | --- |
| [![Expanded left sidebar with four pinned apps](gallery/previews/172-sidebar.webp)](gallery/172-sidebar.webp) | [![Appearance settings with poster size, accent colour and background intensity](gallery/previews/182-appearance.webp)](gallery/182-appearance.webp) |

**Hold OK on Home** in the sidebar to edit your shelves. In Lite, hold OK on HDMI. Move, rename, resize or hide sections, then save the layout. Choose up to four widgets, adjust text size and margins, or assign a remote button to Vela voice search.

**Prefer typing on your phone?** Start a temporary local session with a QR code. You can also back up preferences or share them between paired TVs. Sign in to your services separately on each device.

[Remote and display guide](guide/INTERFACE.md) · [Personalisation and sync](guide/YOUR-VELA.md) · [Privacy](guide/PRIVACY.md)

<a id="start-in-a-few-minutes"></a>

## Get started

1. **[Download the Vela APK](https://github.com/LucasLG92/vela-tv/releases/tag/v2.7.49-preview)** from the release assets. Open it on your TV with a file manager. Approve installation if Android asks.
2. **Choose your mode and Home layout.** Try Vela as an app before making it the default Home. Check that you can return to your original launcher.
3. **Connect your sources.** Use your own libraries, authorised playlists and installed apps. Vela does not provide paid channels, films or subscriptions.

Vela can check GitHub for updates, download them and verify the APK. Android handles installation and may ask you to confirm.

**English · Español · Português · Français · Deutsch · Italiano** &nbsp; [Change language](guide/INSTALL.md#choose-your-language)

## Explore the project

| Use Vela | Help improve Vela |
| --- | --- |
| [Documentation](guide/README.md) · [Feature list](guide/FEATURES.md) | [Build from source](guide/BUILD.md) · [Contribute](CONTRIBUTING.md) |
| [Screenshots](gallery/README.md) · [Media kit](guide/MEDIA-KIT.md) | [Report an issue](https://github.com/LucasLG92/vela-tv/issues/new/choose) · [Security](SECURITY.md) |
| [Release history](https://github.com/LucasLG92/vela-tv/releases) · [Changelog](CHANGELOG.md) | [Credits and notices](NOTICE.md) · [Licence](LICENSE) |

If Vela has earned a place on your TV, a **star on GitHub** helps others find it. For bug reports, include the device model, Android version, Vela version and steps to reproduce. Keep account details, playlist URLs and pairing codes private.

---

Vela is an independent, MIT-licensed project derived from [Free My TV](https://github.com/simbasjungles/free-my-tv). Original notices are preserved. Third-party marks and artwork belong to their respective owners. [Image credits](gallery/CREDITS.md).
