<div align="center">

![Vela — Your library. Live TV. One remote. Open-source launcher for Android TV and Google TV.](gallery/vela-header.svg)

**[Download Vela 2.7.56 Preview](https://github.com/LucasLG92/vela-tv/releases/download/v2.7.56-preview/Vela-2.7.56-preview.apk)** &nbsp; · &nbsp; [Install on your TV](#get-started) &nbsp; · &nbsp; [Explore 47 screenshots](gallery/README.md) &nbsp; · &nbsp; [Español](guide/FEATURES.es.md)

</div>

Pick up last night's episode, check when the match starts or jump to your console.

**You choose what opens when you press Home.** No sponsored rows. No Vela account.

[![Vela Home with Continue watching, a focused episode and newly added films](gallery/previews/170-home.webp)](gallery/170-home.webp)

<div align="center">

[Full and Lite](#full-or-lite) &nbsp; · &nbsp; [Live TV](#live-tv) &nbsp; · &nbsp; [Library](#full) &nbsp; · &nbsp; [HDMI](#lite) &nbsp; · &nbsp; [Customisation](#make-it-yours) &nbsp; · &nbsp; [Compare](#compare) &nbsp; · &nbsp; [Docs](guide/README.md)

</div>

## New in 2.7.56 · Steadier live TV

**For match night.** Vela checks the actual picture timing on supported 50 and 60 fps feeds. With frame-rate matching enabled, it can correct half-rate metadata. Your display determines the refresh rates available.

**For unreliable streams.** Media3 adjusts the buffer within its existing memory targets. A frozen picture or a stale live playlist can trigger a switch to another signal of the same channel. Open **More** to check transfer speed, buffered time and dropped frames.

**For antenna TV.** Full and Lite recover from temporary tuner interruptions and show the signal information your TV provides.

[Read the release notes](guide/releases/2.7.56-preview.md) · [Choose playback settings](guide/PLAYBACK.md)

## Explore Home and the guide

| Before you open a section | When you look ahead |
| --- | --- |
| [![Movies and three recent additions alongside the expanded sidebar](gallery/previews/215-preview.webp)](gallery/215-preview.webp) | [![Upcoming programme in the expanded guide](gallery/previews/216-expanded.webp)](gallery/216-expanded.webp) |
| In Full, pause on **Movies** to see recent additions. Try **Live TV** for up to three recent channels and their current shows, when available. | Move right to give later shows the width of the category list. Press **Back** to return to the current time. A marker flags the last five minutes of a show. |

**Tune the picture to your TV.** Keep Adaptive or choose Essential, Balanced or Cinematic. In Full, try Clean posters if your artwork has ratings printed along the edges. This zooms into portrait artwork and may trim part of the picture. Switch it off for the original framing.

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

[![What to watch with programme photos, channel logos, time remaining and live progress](gallery/previews/178-discover.webp)](gallery/178-discover.webp)

Found something for later? Open a future broadcast in **What to watch** or the **programme guide** and choose **Switch when it starts**. If several channels carry the same event, pick your station first. Keep Vela on screen for the switch.

[![Programme guide with channel logos, a timeline and artwork for the selected broadcast](gallery/previews/176-guide.webp)](gallery/176-guide.webp)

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

Use your server’s filters to narrow down the library. Select a title to open it in its player app. Hold <kbd>OK</kbd> in Continue watching to mark an episode as watched. When the next one is available, Vela can show it in the same row.

[Library filters](guide/LIBRARY-FILTERS.md) · [Continue watching](guide/CONTINUE-WATCHING.md) · [Connect Jellyfin](guide/JELLYFIN.md)

<a id="lite"></a>

## Lite · Straight to HDMI

In **Lite**, start on your inputs and keep the antenna guide and apps in the sidebar. Vela leaves the media library and IPTV player inactive.

[![Lite Home with HDMI devices and their connection state](gallery/previews/190-lite-home.webp)](gallery/190-lite-home.webp)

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

1. **[Download the signed preview APK](https://github.com/LucasLG92/vela-tv/releases/download/v2.7.56-preview/Vela-2.7.56-preview.apk)** and open it on your TV with a file manager. Approve installation if Android asks.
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

Vela is an independent, MIT-licensed project derived from [Free My TV](https://github.com/simbasjungles/free-my-tv). Original notices are preserved. Screenshots use demonstration data. Third-party marks and artwork belong to their respective owners. [Credits and notices](NOTICE.md) · [Image credits](gallery/CREDITS.md)
