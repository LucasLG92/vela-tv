# Vela for Samsung TV · 0.6.3-beta.1

Preview the guide, settings, apps and HDMI from the sidebar. Movies and Series now highlight recent additions.

[Leer en español](LEEME.md) · [Device checks and permissions (ES)](PRIVILEGIOS.md) · [Media credits](web/media/credits.txt) · [Inter license](web/media/OFL.txt)

Browse your library, switch channels and return to your HDMI inputs from one remote-friendly home screen. **Full** brings Plex, Jellyfin and live TV together. **Lite** keeps the focus on inputs, antenna and apps. Switch at any time in **Settings → System → Launcher mode**.

**Samsung beta** targeting the Q80B family and Tizen 6.5. Vela opens from Smart Hub. The TV keeps its system Home button. This edition uses a signed WGT and has a separate installation and update process from the Android APK. Pairing, AVPlay, hardware controls and memory use still need validation on a physical Q80B.

[Set up automatic updates on Windows](#github-updates)

## Samsung startup

In Vela, open **Settings → System → Samsung startup**. Pick a fixed launch destination or the last section used in the current profile. Last section saves only a section identifier and excludes searches, settings and forms. Choose whether returning to Vela should continue where you left off or bring you back to your start screen. Press **Test startup**, then **Back** to return to the panel.

### Powering on a Q80B

1. On the TV, open **All Settings → General & Privacy → Start Screen Options** and enable **Autorun Last App**. [Samsung describes the setting and its app compatibility limits](https://www.samsung.com/au/support/tv-audio-video/use-autorun-start-screen-options-on-your-samsung-tv/).
2. Leave Vela in the foreground, turn the TV off using the remote, then turn it back on. Support for this developer-installed beta is unconfirmed.
3. In Apps, open settings for **Vela Beta**. Choose **Add to Home** and move it to the first position if the TV offers those commands. The Home button stays with Smart Hub. Vela cannot replace the system launcher.

### Optional Windows launch

Upgrading from an earlier kit? Extract 0.6.3 and use option **2** in `Actualizar-Samsung.cmd` to refresh the local Windows helper. Updating the TV widget only changes the TV app. For a first installation, use option **1** after completing certificate setup.

| Option | Action |
| --- | --- |
| 7 | Request Vela on the configured TV now. |
| 8 | Enable a separate task that checks the development connection once a minute. After two consecutive offline checks it requests Vela once when the connection returns. |
| 9 | Stop automatic launch while keeping Windows updates active. |

Keep the laptop awake and signed in on the same network with Developer Mode authorized. **Reconnection is only an approximation of power-on.** A network outage could interrupt another app. A short power cycle or a TV that keeps its development connection open in standby may go undetected. The helper sends no wake command. Try Samsung's setting first and use the Windows option only if needed.

## What to try in beta 0.6.3

- **Arrange the sidebar.** Open **Settings → Home and appearance → Sidebar**. Hold OK, move with Up or Down and press OK again. Press Right to hide or show a section. Review the icons, then choose **Save changes** or **Cancel**. Each profile keeps separate Full and Lite layouts. Home and Settings stay fixed. Apps can move and always remains available.
- **Choose an HDMI layout.** Select **Cards**, **Monitor** or **Cinema** under **Home and appearance → HDMI layout**. Moving between ports leaves the current source alone. Connected ports can show a device icon based on your chosen name. Preview and switching depend on Samsung permissions.
- **Search across sources.** Use the filters above the six results to switch between films, shows, channels, apps and available HDMI inputs. Try a port number or its custom name. Late library results keep the current selection in place.
- **Set the idle screen.** Open **Settings → Widgets → Screensaver background**. Choose sample artwork or a dark clock. Full profiles can also opt into artwork from their loaded library. Use **Preview** to check it. Weather appears when a forecast is available. Guest and Lite profiles use public or dark backgrounds.
- **Find pinned apps.** In Apps, the favorites view follows your sidebar order. A star marks pinned apps.

### Home, libraries and TV

- **Browse Home.** Move down to a poster to see its synopsis and metadata. Return to a row to pick up at the last selection. In the installed app, **Play** starts a compatible film or episode and **OK** opens its details. Pause on Movies or Series in the sidebar for a preview using available artwork.
- **Explore your library.** Browse up to seven posters at a time in Movies and Series. Move up for filters and actions, then back down to the selected poster. Try Movies in the browser with the bundled shorts.
- **Set up the TV.** Browse categories on the left and press Right to enter their options. Choose a Guide or List thumbnail in **Sources and accounts → Live TV**. Adjust **Backdrop intensity** under **Home and appearance**.
- **Reach your widgets.** Set **Quick access** under **Settings → Widgets**. Press Up from the Home header. Open the weather for a three-day forecast when a city is configured. An upcoming reminder or switch links to its time slot without starting playback.
- **Find a programme.** Open **Live TV → What to watch** for six programmes per page. Browse now, tonight or next, then filter by genre when the guide supplies it.
- **Change channels.** During live TV, press Up or Down or enter a position in the list using the remote number keys. Press **OK** to confirm or **Back** to cancel. Hold OK with information visible to toggle a favorite. On a real stream, OK shows or hides information and Back dismisses it before leaving. On the demo clip, OK pauses and resumes.

### More controls

- **Edit Home.** Hold OK on Home in the sidebar, or on HDMI inputs in Lite. Hold OK on a row, move it with Up or Down and press OK to drop it. Press Right for row options. Move down to **Save changes** or **Cancel**. Back undoes the current move.
- **Choose content.** Use the **Content** tab to combine Plex and Jellyfin in Continue watching or keep separate rows. **On TV now** and **Tonight** need an active playlist with programme data. The preview shows rows with available content.
- **Resume a series.** For compatible direct streams, press OK on **Resume** in the header to keep watching. Hold OK for details or to mark an item watched. After playback from an episode page, Vela can offer the next episode when the server confirms the sequence.
- **Live TV.** Choose list or guide in **Settings → Sources and accounts → Live TV**. Updates to the same playlist retain your selection when the channel is available. The player limits retries for stalled streams and temporarily remembers a working alternative.
- **Try it offline.** Play the bundled sample for a few seconds and go back. Home shows your progress. Try editing the rows. The sample guide uses fictional channels.

## Try it without installing

Extract **Vela-Samsung-0.6.3-beta.1.zip** or open the repository’s `tizen/` directory. Run commands from the folder containing `preview.py`.

1. On a PC, open `web/index.html`. Use the arrows, Enter and Escape. To switch from Spanish, choose **Ajustes → Sistema → Idioma → English**.
2. To preview on the TV, put a Windows PC with Python 3.12 and the TV on the same trusted home network. Run `Probar-Samsung.cmd`, press **S**, then enter the full address shown on the PC in Samsung Internet. Use the pointer if the browser captures arrow keys.
3. Choose **Play sample**. Pause and resume the silent 40-second *Sintel* clip. In **Live TV**, explore the sample schedule. Only *Sintel* has a playable video.
4. Press Ctrl+C on the PC to stop sharing. The preview stops automatically after 30 minutes. Keep the address private. Leave your firewall and router settings intact.

Use only public HTTPS links without credentials in the browser. The preview uses HTTP on your network. Server access rules and supported formats may limit playback. Samsung device controls require the installed app.

## Install on your TV

1. Set up the Tizen CLI, Samsung TV Extension and Samsung Certificate Extension. Follow [Samsung’s TV setup instructions](https://developer.samsung.com/smarttv/develop/getting-started/using-sdk/tv-device.html) to enable Developer Mode, connect through Device Manager and permit installation.
2. Create a [Samsung TV certificate profile](https://developer.samsung.com/smarttv/develop/getting-started/setting-up-sdk/creating-certificates.html) at the public privilege level. Include your TV’s DUID in the distributor certificate. Keep your DUID, keys and passwords private.
3. Replace both placeholders below with your certificate profile and Device Manager target. This builds, installs and launches Vela on that TV.

```powershell
python -B install.py --profile "MyProfile" --target MY_TV
```

If needed, add `--tizen "path to tizen.bat"`. To build only, run `python -B package.py --profile "MyProfile"`. Without a profile the WGT in `out/` is for inspection only. To update, run the install command from the new version using the same author certificate.

## GitHub updates

Open **Settings → System → Updates → Check now** to check for a new build and read notes for up to three Samsung betas. The installed app checks daily when Vela is in the foreground and idle. In a browser the switch starts off. **Daily check** controls TV notifications. Manage automatic installation separately in Windows.

### Set up the Windows helper

1. Extract the ZIP, install Python 3.12 and complete the Tizen Studio and certificate steps above. Wait for any Samsung firmware update to finish. Keep Developer Mode and installation permission enabled for this PC.
2. Open **Actualizar-Samsung.cmd**. Option **1** signs and installs this kit and enables the helper. Option **2** registers an existing installation. Enter the private IP **of the TV**, your local certificate profile name and, for option 2, the installed Vela version. The helper does not ask for your password.
3. Choose **3** to check and install now, **4** for status or **5** to remove the scheduled task and forget the TV on this PC. Option **6** verifies the public download without contacting the TV.

Windows checks at sign-in and every four hours with the user logged in and a network connection. Installation requires the PC and TV to be on and on the same network. An offline TV is retried in a later cycle. Installation may interrupt Vela. The helper leaves the app closed after installation. If the TV changes address or you install manually, register it again using option 2.

A small helper in `%LOCALAPPDATA%\VelaSamsung` keeps the TV address, target, tool paths, profile name and last confirmed or declared version. Tizen Studio manages certificates and passwords. **Keep the same author certificate**. Only the Samsung widget is downloaded, checked for SHA-256, version, identity and permissions, then signed locally. Temporary files are cleaned up after each run. Review a new kit manually for manifest or helper changes.

For a custom SDK location, run `python -I -B updater.py setup --help` to see the `--tizen` and `--sdb` options. Use `python -I -B updater.py verify` to test without installation.

## Using the remote

| Screen | Try this |
| --- | --- |
| Home | Reorder, rename or hide rows in **Settings → Home and appearance → Organize rows**. Switch profiles, adjust contrast and motion, or assign short and long presses to supported color keys. |
| Library | Link Plex by code or connect Jellyfin over HTTPS. Browse movies and series, filter, resume, or hold OK on a Continue Watching item to mark it watched. Playback requires AVPlay and a compatible direct stream. |
| Live TV | Connect an authorized HTTPS M3U or Xtream source and optionally an XMLTV guide. The guide shows six channels over three hours. Move left from the earliest available programme for categories. Hold OK for favorites, hiding and guide corrections. |
| Guide | Explore **What to watch** for now and tonight. Select a future programme to set a reminder or schedule a switch on a real playlist. Keep Vela in the foreground on Home or Live TV. A blocked switch can become a notification. |
| Player | Press Right for channels, favorites and recents. Hold OK there to toggle a favorite. With playback information visible, press Left for audio, subtitles and picture controls. Replay and seeking depend on the source. |
| Devices | Open the currently tuned antenna signal, preview HDMI, browse USB videos or pin up to 12 apps to the sidebar. Samsung controls channel tuning and scanning. Access varies by firmware and region. |

## Connections and limits

Sessions are temporary by default. In the installed app’s Full mode, **Settings → Sources and accounts → Remember connections** can restore library sessions and the last TV source for the selected profile. This includes tokens and any required playlist credentials. Web Crypto encrypts records in IndexedDB with a local profile key. **Profiles have no PIN.** Anyone using that profile can access saved connections. Disable the option to remove this profile’s saved connections. If deletion fails, select **Erase connections** to retry. Guest and browser sessions cannot remember them. If local storage is unavailable or a session expires, connect manually.

Preferences and favorites stay on the device when supported. Optional weather sends the city you choose to [Open-Meteo](https://open-meteo.com/). Vela includes no subscription or paid channels. The beta uses one player, accepts up to 4,000 channels and 24,000 programme entries, and does not import Samsung’s tuner guide. Local recording, simultaneous multiview, cross-TV sync, mobile QR setup and Android’s updater are unavailable.

## Run the checks

From the repository’s `tizen/` directory, use Python 3.12 and Node.js 24. Dependencies stay in a temporary directory on the development PC. Regenerate translations with `python -B locales.py` after editing locale files.

```powershell
$deps = Join-Path ([System.IO.Path]::GetTempPath()) ([System.Guid]::NewGuid().ToString())
npm install --prefix "$deps" --no-audit --no-fund --ignore-scripts jsdom@26.1.0 fake-indexeddb@6.2.4
$env:NODE_PATH = Join-Path $deps 'node_modules'
node --test tests/*.test.js
python -B -m unittest discover -s tests
python -B package.py
```

Automated checks use simulated services and TV APIs. Test signing, installation, real playback and input switching separately on your TV.
