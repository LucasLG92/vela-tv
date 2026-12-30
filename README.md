<div align="center">

![Vela — Your library. Live TV. One remote. Android TV, Google TV and Samsung TV (Tizen beta).](gallery/vela-header.svg)

**[Android APK 3.0.13](https://github.com/LucasLG92/vela-tv/releases/download/v3.0.13/Vela-3.0.13.apk)** &nbsp; · &nbsp; **[Samsung TV · 0.6.2 beta](#samsung-tv--tizen-beta)** &nbsp; · &nbsp; [Explore screenshots](gallery/README.md) &nbsp; · &nbsp; [Español](guide/FEATURES.es.md)

</div>

Pick up last night's episode, check when the match starts or jump to your console.

Choose what opens when you press **Home** on Android TV. On Samsung, open **Vela Beta** from Smart Hub. No sponsored rows. No Vela account.

[![Vela Home with Continue watching, a focused episode and newly added films](gallery/313-home.webp)](gallery/313-home.webp)

<div align="center">

[Full and Lite](#full-or-lite) &nbsp; · &nbsp; [Live TV](#live-tv) &nbsp; · &nbsp; [Library](#full) &nbsp; · &nbsp; [HDMI](#lite) &nbsp; · &nbsp; [Customisation](#make-it-yours) &nbsp; · &nbsp; [Compare](#compare) &nbsp; · &nbsp; [Docs](guide/README.md)

</div>

**[New in 3.0.13](guide/releases/3.0.13.md)** · See what’s on now and next in one glance. Browse other channels while your show keeps playing. Switch sections with a short slide that never holds up the remote.

## Samsung TV · Tizen beta

[**Download Samsung 0.6.2 beta · ZIP**](https://github.com/LucasLG92/vela-tv/releases/download/tizen-v0.6.2-beta.1/Vela-Samsung-0.6.2-beta.1.zip) · [Release notes](https://github.com/LucasLG92/vela-tv/releases/tag/tizen-v0.6.2-beta.1) · [Setup](tizen/README.md) · [En español](tizen/LEEME.md)

**New in 0.6.2** · [Choose your start screen](tizen/README.md#samsung-startup) or reopen the last section in your profile. Try Samsung’s Autorun Last App or opt into the Windows helper to open Vela on TV reconnection. The Home button stays with Smart Hub.

Check for Samsung betas in **Settings → System → Updates**. Set up [automatic installation on Windows](tizen/README.md#github-updates) to verify, sign and install future versions using your own TV certificate.

Put your most-used sections first, hide the ones you skip and see a preview before you save. **Lite** keeps HDMI, antenna and apps close. **Full** adds Plex, Jellyfin, M3U and Xtream. Each profile remembers its sidebar layout for each mode.

| Preview a film from the sidebar | Find a title across sources |
| --- | --- |
| [![Movies selected in Vela for Samsung](gallery/samsung-060-rail.webp)](gallery/samsung-060-rail.webp) | [![Search results in Vela for Samsung](gallery/samsung-060-search.webp)](gallery/samsung-060-search.webp) |

[Explore the Samsung screens](gallery/README.md#samsung-tv-beta) from the browser demo with [Blender Foundation sample media](tizen/web/media/credits.txt). Extract the ZIP and open `web/index.html` to try it without an account.

**Testing on a TV** requires a WGT signed for your device. Vela opens from Smart Hub. Samsung manages the Home button and tuner guide. The beta targets the Q80B family on Tizen 6.5, with physical TV validation still pending.

The screenshots and installation instructions below cover **Android TV and Google TV**. See the [Samsung feature notes and limitations](tizen/README.md#connections-and-limits) for Tizen.

## Follow the evening across channels

[![Six channels with the selected programme, playback progress and next show in the guide header](gallery/313-guide.webp)](gallery/313-guide.webp)

**One picture, one selection.** The header shows the selected programme, its times and what’s next. The schedule keeps its width as you move between programmes. Open categories over the guide, then press **Back** to return to the same channel.

**Browse without leaving the picture.** Press **Right** to see other channels. Three bars mark the one you’re watching. Move the highlight to check another programme. Only **OK** changes the channel.

| OK brings up the current and next show | Right opens the channel list |
| --- | --- |
| [![Programme information and time remaining over Sintel](gallery/313-player.webp)](gallery/313-player.webp) | [![The current channel keeps playing while you browse](gallery/313-channels.webp)](gallery/313-channels.webp) |

With the programme information visible, press **Left** for [audio, subtitles and picture controls](gallery/313-controls.webp). The remote skips unavailable options.

**Plan the evening.** Move right in the guide and press **OK** on a future show to open its details. Choose **Switch when it starts** to schedule the change. When the guide has no picture, Vela can show the synopsis instead.

**Make the guide yours.** Compare Guide and Channels side by side in Settings. Preview text size, row density, margins and contrast before settling back on the sofa.

[Release notes](guide/releases/3.0.13.md) · [See the guide](#live-tv) · [Playback settings](guide/PLAYBACK.md)

## Explore Home and the guide

| Full artwork on Home | A preview in the sidebar |
| --- | --- |
| [![The action sits below the focused poster, leaving quality badges visible](gallery/313-posters.webp)](gallery/313-posters.webp) | [![An episode, its progress and two more shows to resume](gallery/313-series.webp)](gallery/313-series.webp) |
| Move down to **Recently added**. Press **OK** to open the selected film or hold it for details. Returning puts you back on the same poster. | Pause on **Series** in Full to see your unfinished episodes. Move to **Movies** for up to three recent titles, using posters already loaded on Home. |

Captured on an Android 16 emulator with a demo library and schedule. Player and guide images feature *Sintel* © Blender Foundation, [CC BY 3.0](gallery/CREDITS.md). [See the gallery and earlier TCL captures](gallery/README.md).

**Tune the picture to your TV.** Keep Adaptive or choose Essential, Balanced or Cinematic. Full preserves the edges of your Home artwork. In the catalogue, Clean posters can zoom past printed labels.

**What changed under the hood?** In the 2.7.55 HD emulator test, a decoded guide photo went from 1.33 to 0.53 MiB and a full image cache from 6.00 to 2.92 MiB. Total process memory rose slightly on Home and in the guide. Results vary by device.

[Home and guide update](guide/releases/2.7.55-preview.md) · [Performance settings](gallery/212-performance.webp) · [Measurements and method (ES)](guide/RENDIMIENTO.es.md)

<a id="one-download-two-ways-to-use-it"></a>

## Full or Lite

Install once. Start with **Full** for a media library or **Lite** for a display connected to a box or console. Both use the same signed APK and update channel.

| | [Full](#full) | [Lite](#lite) |
| --- | --- | --- |
| Best for | Personal libraries and IPTV | Consoles, set-top boxes and antenna TV |
| Requires | Android 11 or later | Android 8.0 or later |
| Home | Plex, Jellyfin, live TV, HDMI and apps | HDMI, antenna and apps |
| Live sources | M3U, Xtream and antenna | Antenna |

On Android 11 or later, switch in **Settings → System → Launcher mode**. Your profiles, accounts and layouts stay on the device. [Check device compatibility](guide/COMPATIBILITY.md)

<a id="make-room-for-live-television"></a>
<a id="también-hay-sitio-para-el-directo"></a>
<a id="live-tv-belongs-here-too"></a>

## Live TV

**Looking for a film tonight?** Open **What to watch → Tonight → Movies** to compare films across channels. Each card shows the station, airtime and live progress. Programme photos and genres come from your TV guide.

[![What to watch on a TCL with movie artwork, channels and time remaining](gallery/previews/178-discover.webp)](gallery/178-discover.webp)

Found something for later? Open a future broadcast in **What to watch** or the **programme guide** and choose **Switch when it starts**. If several channels carry the same event, pick your station first. Keep Vela on screen for the switch.

[![Programme guide with channel logos, a timeline and artwork for the selected broadcast](gallery/previews/217-live.webp)](gallery/217-live.webp)

| Browse by channel | See what’s playing |
| --- | --- |
| [![Channel cards with current programmes and time remaining](gallery/previews/177-channels.webp)](gallery/177-channels.webp) | [![Live player with channel and programme information over the video](gallery/previews/200-player.webp)](gallery/200-player.webp) |

- Press <kbd>Right</kbd> during playback to browse channels while the picture keeps playing. Press <kbd>Back</kbd> to close the list.
- Hold <kbd>OK</kbd> on a channel to change favourites or fix its guide listing.
- In Full, Vela can keep the last channel list visible during a refresh and try a matching alternative if a stream fails. **Multiview** supports up to four IPTV streams when your provider and hardware allow it.

[TV setup](guide/IPTV.md) · [Playback options](guide/PLAYBACK.md) · [Multiview](guide/IPTV.md#multiview)

<a id="full"></a>
<a id="start-with-what-you-watch"></a>
<a id="your-collection-takes-centre-stage"></a>

<a id="your-library"></a>

## Full · Your library

Bring **Plex and Jellyfin** together in Full. Give each service a shelf, pin a favourite collection or put Continue watching above your newest films.

| Find a film | Pick up a series |
| --- | --- |
| [![Movies with server filters and sorting controls](gallery/previews/173-movies.webp)](gallery/173-movies.webp) | [![Series library with a selected show and its artwork](gallery/previews/174-series.webp)](gallery/174-series.webp) |

| Open a movie | Browse search results |
| --- | --- |
| [![Open a movie](gallery/previews/175-details.webp)](gallery/175-details.webp) | [![Browse search results](gallery/previews/228-search-posters.webp)](gallery/228-search-posters.webp) |

Use your server’s filters to narrow down the library. Select a title to open it in its player app. Hold <kbd>OK</kbd> in Continue watching to mark an episode as watched. When the next one is available, Vela can show it in the same row.

[Library filters](guide/LIBRARY-FILTERS.md) · [Continue watching](guide/CONTINUE-WATCHING.md) · [Connect Jellyfin](guide/JELLYFIN.md)

<a id="lite"></a>

## Lite · Straight to HDMI

In **Lite**, start on your inputs and keep the antenna guide and apps in the sidebar. Vela leaves the media library and IPTV player inactive.

[![Lite Home with HDMI devices and their connection state](gallery/previews/190-lite-home.webp)](gallery/190-lite-home.webp)

[Compare HDMI layouts and see the TCL with no signal](gallery/README.md#apps-and-hdmi) · [See the Lite controls](lite/gallery/README.md)

Install Vela on the TV itself to access its inputs and tuner. Available controls and previews depend on the manufacturer. A separate Android box can only see its own hardware.

In the antenna guide, open **[Options](gallery/213-lite-options.webp)** to refresh the list or return to the original TV app.

[Explore Lite](lite/README.md) · [Lite antenna guide](gallery/201-guide-lite.webp) · [HDMI options](guide/HDMI.md)

<a id="make-it-your-home"></a>

## Make it yours

| Pin your favourite apps | Arrange your shelves |
| --- | --- |
| [![Expanded sidebar with pinned app shortcuts](gallery/previews/172-sidebar.webp)](gallery/172-sidebar.webp) | [![Home editor with row order and source controls](gallery/previews/194-editor.webp)](gallery/194-editor.webp) |

| Let the scene fill the screen | Bring more shelves into view |
| --- | --- |
| [![Cinema mode](gallery/previews/214-cinema.webp)](gallery/214-cinema.webp) | [![Compact layout](gallery/previews/185-compact.webp)](gallery/185-compact.webp) |

Hold <kbd>OK</kbd> on **Home** in Full or **HDMI** in Lite to edit the layout. Adjust text size, contrast and screen margins. Give each person a profile with their own shortcuts and favourite channels.

**Prefer typing on your phone?** Scan a QR code to set up Vela over your local network. Pair two TVs to share preferences while keeping your sign-ins separate.

[Remote and display guide](guide/INTERFACE.md) · [Profiles and sync](guide/YOUR-VELA.md) · [Privacy](guide/PRIVACY.md)

<a id="compare"></a>

## How does Vela compare with the built-in Home screen?

| What you want to do | Built-in launcher | In Vela |
| --- | --- | --- |
| Keep Home quiet | [Google TV’s Apps only mode](https://support.google.com/googletv/answer/10070784?hl=en-CA) hides personalised recommendations. Sponsored content and teasers can still appear. | Choose the shelves you want, including an apps and inputs layout. Vela adds no sponsored rows. |
| Choose which content appears first | [Android TV Home](https://support.google.com/androidtv/answer/6121336?hl=en-IN) lets you add, remove and reorder channel rows. | In Full, pick the services that feed Continue watching, choose Plex or Jellyfin collections and save different layouts per profile. |
| Start with a console or tuner | Input switching and TV menus depend on the manufacturer. | Lite opens on HDMI, antenna TV or apps and keeps the other destinations a remote press away on supported sets. |

These are navigation choices. We have not benchmarked Vela against the stock launchers. Android version, region and hardware can affect which features you see.

<a id="start-in-a-few-minutes"></a>

## Get started

For Samsung TVs, use the [Tizen beta instructions](tizen/README.md). These steps install the Android release.

1. **[Download the signed APK](https://github.com/LucasLG92/vela-tv/releases/download/v3.0.13/Vela-3.0.13.apk)** and open it on your TV with a file manager. Approve installation if Android asks.
2. **Choose a mode and layout.** Try Vela as an app before setting it as your default Home. Check that you can return to the original launcher.
3. **Connect your sources.** Use your own libraries, authorised playlists and installed apps. Vela does not supply films, paid channels or subscriptions.

**Already using Vela?** Open **Settings → Updates** to check for a new build or enable automatic downloads. Vela verifies the APK. Android may ask you to confirm installation. If you use the old standalone Lite app, follow the [one-time migration guide](guide/UNIFIED.md#moving-from-the-old-standalone-lite-app).

[Installation guide](guide/INSTALL.md) · [Release history](https://github.com/LucasLG92/vela-tv/releases) · [Changelog](CHANGELOG.md)

[English · Español · Português · Français · Deutsch · Italiano](guide/INSTALL.md#choose-your-language)

<a id="explore-the-project"></a>

## Help improve Vela

If Vela has earned a place on your TV, **star this repository** to help others find it. When [reporting an issue](https://github.com/LucasLG92/vela-tv/issues/new/choose), include your device model, Android and Vela versions, and the steps to reproduce it. Keep account details, playlist URLs and pairing codes private.

[Build from source](guide/BUILD.md) · [Contribute](CONTRIBUTING.md) · [Security](SECURITY.md) · [Media kit](guide/MEDIA-KIT.md) · [Licence](LICENSE)

---

Vela is an independent, MIT-licensed project derived from [Free My TV](https://github.com/simbasjungles/free-my-tv). Original notices are preserved. Screenshots combine a TCL running Android 11 with Android 16 emulators using demonstration data. Third-party marks and artwork belong to their respective owners. [Credits and notices](NOTICE.md) · [Image credits](gallery/CREDITS.md)
