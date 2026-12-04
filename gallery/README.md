# See Vela in action

Native captures across Vela Full, Lite and shared tools. Open an image to see it at its original resolution.

**[Download](https://github.com/LucasLG92/vela-tv/releases/tag/v2.7.49-preview)** · [Home](#your-own-home) · [Library](#your-library) · [Television](#television-in-the-same-home) · [Multiview](#multiview) · [Personalisation](#the-details-that-make-it-yours) · **[Lite gallery](../lite/gallery/README.md)**

The gallery includes real screens from Android TV emulators and a physical Mecool box. The emulator showcases use demonstration profiles, progress, schedules, devices and sources. The manifest records the language, version and dimensions of each capture. No private account, provider credential or personal location is shown. [Credits](CREDITS.md) · [Capture manifest](index.json).

<a id="make-home-yours"></a>

## Your own Home

| Night cinema | The expanded sidebar |
| --- | --- |
| [![Night cinema Home with real library posters](previews/157-night-cinema.webp)](157-night-cinema.webp) | [![Live TV focused in the graphite sidebar](previews/158-navigation-capsule.webp)](158-navigation-capsule.webp) |

Preview your Home with the remote. Choose the Library layout in Full, or start in Television or HDMI and apps in either mode. [Watch the 29-second setup walkthrough](../media/home/vela-home-layouts.mp4).

| Library | Television | HDMI and apps |
| --- | --- | --- |
| [![Library layout preview](previews/153-home-layout-library.webp)](153-home-layout-library.webp) | [![Television layout preview](previews/154-home-layout-television.webp)](154-home-layout-television.webp) | [![HDMI and apps layout preview](previews/155-home-layout-hdmi.webp)](155-home-layout-hdmi.webp) |

Your library becomes part of the screen you see when the TV opens. Continue watching keeps the platform, time left and progress inside each image, with recently added posters visible below.

[![A personal cinema Home](previews/112-home.webp)](112-home.webp)

| Pick up your story | Navigation with context |
| --- | --- |
| [![Continue watching, with time remaining](previews/147-continue-watching.webp)](147-continue-watching.webp) | [![Expanded sidebar over the same Home](previews/119-navigation.webp)](119-navigation.webp) |

Choose the shelves, their order, names, size and source. Continue watching services have their own selection, independent of the rest of Home.

| Arrange your shelves | Choose your services |
| --- | --- |
| [![Integrated Home editor](previews/113-home-editor.webp)](113-home-editor.webp) | [![Continue watching service selection](previews/114-resume-services.webp)](114-resume-services.webp) |

| Keep it compact | Give the screen to your rows |
| --- | --- |
| [![Compact Home presentation](previews/115-compact-home.webp)](115-compact-home.webp) | [![Rows-only Home presentation](previews/116-rows-home.webp)](116-rows-home.webp) |

[Home setup and voice guide](../guide/HOME-AND-VOICE.md).

## Your library

Browse original posters in a paged catalogue. Full Vela connects Plex and Jellyfin, supports combined libraries and uses server-backed filters. These title, season and episode records are demonstration data passed through the actual Android views.

[![The library catalogue](previews/120-library.webp)](120-library.webp)

| Open a title's details | Explore its seasons |
| --- | --- |
| [![Movie information and actions](previews/121-movie-details.webp)](121-movie-details.webp) | [![Series season selection](previews/145-series-seasons.webp)](145-series-seasons.webp) |

[![A season's episodes and actions](previews/146-series-episodes.webp)](146-series-episodes.webp)

Titles open in their Plex or Jellyfin app. Other apps contribute only the compatible Android TV information they publish. [Library filters](../guide/LIBRARY-FILTERS.md) · [Service compatibility](../guide/COMPATIBILITY.md#libraries-and-service-apps).

## Playback that adapts

Choose automatic playback or a compatibility engine, and balance startup against buffering in the existing Television settings. Vela keeps only the working format hints it needs. [Options and limits](../guide/PLAYBACK.md).

[![Playback engine and buffering profiles](previews/152-playback-settings.webp)](152-playback-settings.webp)

## Television in the same Home

Programme names and times in this tour are synthetic, with original channel logos. The screenshots demonstrate Vela's interface; they do not represent a broadcaster's real schedule or certify physical antenna reception.

[![Artwork from the selected programme in the TV guide](previews/159-programme-art-guide.webp)](159-programme-art-guide.webp)

| On air and coming up | Audio, subtitles and picture |
| --- | --- |
| [![Channel information over the live picture](previews/160-on-air.webp)](160-on-air.webp) | [![Playback controls](previews/161-live-controls.webp)](161-live-controls.webp) |

The guide opens on categories. When a listing has artwork, the guide shows the complete photo beside the programme details. Colours from the picture fade behind the time ruler and into the first channel row. Browse programmes with **Left** and **Right**. **Back** returns to live on the same channel. Press **OK** inside a channel for its schedule, **Left** for playback controls and **Right** for the channel list. Demo footage and stills from *Sintel* by the Blender Foundation. [Film](https://durian.blender.org/) · [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/).

| Your channel order | Something to watch now |
| --- | --- |
| [![Channel organisation with demo favourites](previews/124-channel-organizer.webp)](124-channel-organizer.webp) | [![Programme discovery from guide data](previews/125-what-to-watch.webp)](125-what-to-watch.webp) |

Select a future programme to schedule a switch while Vela remains open, follow it or save it for later.

[![Actions for an upcoming programme](previews/126-programme-actions.webp)](126-programme-actions.webp)

Full accepts your M3U, Xtream and antenna sources. Lite uses the TV's own tuned channels. [Live TV setup](../guide/IPTV.md) · [Playback and remote controls](../guide/PLAYER.md).

## Multiview

In Full, open two, three or four IPTV channels. The remote chooses which tile plays audio. The captures use synthetic video on Android TV.

| Two IPTV channels | Three IPTV channels | Four IPTV channels |
| --- | --- | --- |
| [![Two IPTV windows with audio on the first](previews/162-multiview-two.webp)](162-multiview-two.webp) | [![Three IPTV windows with audio on the second](previews/163-multiview-three.webp)](163-multiview-three.webp) | [![Four IPTV windows with one audio selection](previews/164-multiview-four.webp)](164-multiview-four.webp) |

| Xtream format preference in Full | Antenna Multiview in Lite |
| --- | --- |
| [![MPEG-TS selected in the More menu](previews/165-multiview-format.webp)](165-multiview-format.webp) | [![Two antenna tiles using a demonstration tuner](previews/166-lite-antenna-multiview.webp)](166-lite-antenna-multiview.webp) |

The Lite screenshot uses a demonstration input with two tuners. On a television, Android must report compatible tuners for the current antenna input. [Controls and compatibility](../guide/IPTV.md#multiview).

## Apps and HDMI

The app drawer keeps each original icon with its name. In Full, a star marks your sidebar favorites and a fine outline follows the remote. The unified Lite mode uses the same compact layout. [See the Lite app drawer](130-lite-apps.webp).

| Your apps | Your devices |
| --- | --- |
| [![App drawer with original icons](previews/117-apps.webp)](117-apps.webp) | [![HDMI input cards and brand symbols](previews/122-inputs.webp)](122-inputs.webp) |

A manual HDMI profile changes its presentation, not the signal or connection state. [HDMI detection](../guide/HDMI.md).

## The details that make it yours

| Appearance | Widgets |
| --- | --- |
| [![Appearance settings inside Vela](previews/143-appearance.webp)](143-appearance.webp) | [![Choose and arrange Home widgets](previews/134-widgets.webp)](134-widgets.webp) |

| Remote shortcuts | Voice search feedback |
| --- | --- |
| [![Short-press and long-press button actions](previews/135-remote-shortcuts.webp)](135-remote-shortcuts.webp) | [![The voice-responsive light around the sidebar](previews/136-voice.webp)](136-voice.webp) |

| Search with real artwork | Voice without the sidebar |
| --- | --- |
| [![Posters, channel logos and programme images in search](previews/145-search-artwork.webp)](145-search-artwork.webp) | [![Compact voice search with the sidebar hidden](previews/146-voice-no-sidebar.webp)](146-voice-no-sidebar.webp) |

Find films by their posters and channels by their logos. When the sidebar is hidden or unavailable behind a modal, a compact microphone capsule replaces the tall outline; when navigation is visible, the exterior light follows its real bounds.

The voice capture uses a simulated recognition callback: no physical microphone or private speech was recorded. Remote mappings work for keys delivered to Vela while it is in the foreground. [Voice and remote limits](../guide/HOME-AND-VOICE.md).

## Settings that stay in Vela

| Integrated settings | Your media accounts |
| --- | --- |
| [![Settings with the shared sidebar](previews/118-settings.webp)](118-settings.webp) | [![Account connection settings](previews/138-accounts.webp)](138-accounts.webp) |

[![Update settings and the installed preview version](previews/139-updates.webp)](139-updates.webp)

Vela checks and can download its signed GitHub update; Android confirms installation. Accounts shown in this tour are unlinked or synthetic. [Installation](../guide/INSTALL.md) · [Privacy](../guide/PRIVACY.md).

### On a Mecool Android TV box

These settings captures show the installed **2.7.49-preview** with Spanish menus.

| Updates | System and shortcuts | Version and device |
| --- | --- | --- |
| [![Updates on a Mecool Android TV box](previews/167-mecool-updates.webp)](167-mecool-updates.webp) | [![System settings and Bluetooth and Wi-Fi shortcuts](previews/168-mecool-system.webp)](168-mecool-system.webp) | [![Vela version and Android information](previews/169-mecool-about.webp)](169-mecool-about.webp) |

## When you step away

Choose aerial scenes or artwork from your library, with optional time and weather. This capture uses real library artwork and a demonstration weather location.

| Choose your screensaver | See it on screen |
| --- | --- |
| [![Screensaver settings](previews/140-screensaver-settings.webp)](140-screensaver-settings.webp) | [![Library artwork screensaver](previews/144-library-screensaver.webp)](144-library-screensaver.webp) |

## Full or Lite, from one app

[![First-launch mode choice](previews/141-choose-mode.webp)](141-choose-mode.webp)

Full needs Android 11+; Lite needs Android 8.0+. Both modes share the same APK and update feed. A box cannot expose a separate television's tuner or HDMI inputs.

**[Continue to the Lite tour →](../lite/gallery/README.md)** · [Mode and migration guide](../guide/UNIFIED.md)

---

[Previous gallery](ARCHIVE.md) preserves earlier published captures and their version records. [Real TCL video walkthrough](../media/tcl/README.md) shows an earlier release on physical hardware. Neither is presented as a recording of the updated gallery.

[Back to Vela](../README.md) · [All features](../guide/FEATURES.md) · [Image credits](CREDITS.md)
