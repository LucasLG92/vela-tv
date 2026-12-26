# M3U, Xtream and antenna playback

IPTV playback is available in Full mode. Open **Settings → Television** or hold OK while watching and open playback controls. The guide and player keep Vela's existing design.

## Start automatically, adjust when needed

| Engine | Behaviour |
| --- | --- |
| Automatic (default) | Start with Media3, or the last successful system-player choice. A codec/format failure can try the other engine after releasing the first. |
| Media3 | Use Media3 with the selected buffering profile and optional frame-rate matching. |
| System player | Use Android's player for device-specific compatibility. Android controls its buffering. |

Compatible local HLS pause requires Media3 even when System is selected. Ordinary playback uses one active engine. Multiview uses its own Media3 players and opens the tiles in sequence.

## Channels and listings

When the provider needs a refresh, Vela can show the last usable page of M3U or Xtream channels from the active source while it checks for changes. Offline catalogues expire after seven days. The first import still needs a working source.

The guide keeps the previous complete XMLTV schedule available during updates. Xtream fills missing current and next programmes progressively, starting with the selected channel when available. Moving between pages keeps the online update running. Only the current page can update the screen.

## Buffer profiles

| Profile | Startup / rebuffer threshold | Minimum / maximum time target | Encoded-data target |
| --- | --- | --- | --- |
| Fast | 0.3 / 0.7 seconds | 1 / 3 seconds | 2 MiB |
| Balanced (default) | 0.7 / 2 seconds | 3 / 6 seconds | 4 MiB |
| Stable | 1.2 / 3 seconds | 5 / 12 seconds | 8 MiB |

These are Media3 load-control targets, not guaranteed start times. The byte target takes precedence when reached. Essential mode and Android's low-RAM flag clamp it to 4 MiB. Network responses, codecs, video surfaces and the rest of Home use additional memory; these numbers do not cap total process RAM. Source segment lengths and throughput affect behaviour. The system player manages its own buffer.

### Automatic adjustments

For direct live Media3 playback, the current time target starts one third of the way from the minimum to the maximum. A slow transfer or a rebuffer opens the full target for 45 seconds. The encoded-data budget stays the same. In Balanced, switching between live channels uses a 450 ms startup threshold. Rapid presses within 300 ms leave a 120 ms window for the next selection so intermediate channels need not open.

Vela chooses a suitable variant within the same channel family, when available. It uses the active display mode and memory profile, targeting up to 720p on constrained devices, 1080p on Full HD displays and 2160p on capable 4K displays. A saved variant takes priority. Media3 can temporarily lower its resolution ceiling after repeated buffering or heavy frame loss, then restore it after a quiet minute. A single available track can exceed the preferred resolution.

### Check the signal

Press **OK**, then **Left** while the programme information is visible, and open **More**. Direct Media3 playback shows a transfer estimate in Mbps, buffered seconds, video frame rate and dropped frames. The transfer estimate uses stream traffic and excludes local timeshift. Counts are local to the current tune or decoder. A dash means information is unavailable. The open panel refreshes the network readings every two seconds.

The player compares the video frame counter with the playback clock to catch a picture that has stopped even while audio continues. Paused, audio-only and unsupported signals do not trigger this additional check. A stream that encodes identical pictures as new frames is indistinguishable from a genuine still scene.

For sports, choose **Match content frame rate → Seamless only**. A short sample of timestamps can distinguish feeds declared at 25, 29.97 or 30 fps from pictures arriving at twice that rate. Android decides whether it can honour the request. Switching display modes remains opt-in.

## Remember what works

After five seconds of actual advancing playback, Vela remembers the successful format and engine for that channel, source and local profile. At most 32 entries are kept for seven days; entries contain hashes, format, engine and time, with no raw signal URLs or credentials. **Forget working signals** clears these hints without disconnecting a source.

The preference does not pin a lower-quality variant above the normal channel-quality order. It reorders formats inside each variant. Explicit engine settings take precedence.

## Recover without looping

| What happens | How Vela responds |
| --- | --- |
| The playlist service has a temporary error | Media3 can retry an HTTP request once. If playback still fails and another signal is available, Vela moves on without reopening the failed address. |
| A live picture stops advancing | After the stall limit, Vela tries another available signal. With a single signal it allows one reconnect. Explicit pauses suspend the stall check. |
| A live source ends | Vela tries the next signal when available. Completed HLS clips and finished archives do not restart from the beginning. |
| The channel has no picture yet | When alternatives exist, the startup wait is capped at 12 seconds per attempt. |
| A resource is missing or access is denied | Missing resources advance to the next signal. An access refusal limits attempts to the remaining formats of the current variant. |
| A codec or format cannot play | Automatic mode can try the other engine after closing the first. |

Fast, Balanced and Stable use stall limits of 8, 12 and 18 seconds from the last observed progress. The check runs every five seconds or sooner when near the deadline. System players vary in the progress data they provide. The incident budget allows up to ten starts within 90 seconds. A minute of continuous playback renews it.

Live signals with an explicit `output=m3u8`, `format=hls` or equivalent query can open through Media3 even when the path has no playlist extension. Vela sends the original URL and headers to the provider.

Vela respects an HLS source's advertised live position. A behind-window failure gets one seek back to the live window before normal recovery. When a finite HLS playlist ends on a live channel, Vela tries the next available signal instead of repeating the clip. An ended archive stays ended. Quality alternatives, archives, codecs and audio tracks depend on the provider and device.

## Multiview format and buffers

Open **More → Multiview format** while watching an Xtream channel. **Automatic** uses the usual signal order. **HLS** and **MPEG-TS** prefer that format when the account offers it. Single-channel engine and buffer preferences are independent of this choice.

Each tile targets 1.2–4 seconds of buffered video, with an encoded-data target of 4 MiB for the first tile and 2 MiB for the others. If the time buffer is too short, a tile keeps loading when Android has enough memory available. Network or decoder failures affect the window that received the error. Use **OK → Try again** on a failed IPTV tile to reopen it. [Multiview controls](IPTV.md#multiview).

## Playlist compatibility and privacy

M3U imports accept allow-listed User-Agent, Referer/Referrer and Origin values from `#EXTVLCOPT`, `#EXTV-headers`, passive Kodi stream/manifest-header options and URL pipe options. Each signal retains its own headers through catalogue merging, HLS child requests and compatible local pause. Unsupported executable or DRM rules are not evaluated.

Values are bounded and control characters are rejected. Headers stay inside the encrypted source catalogue. Personal sources, keys, learned hints and signal headers are excluded from preference export/sync and release files. Provider-specific authentication not represented by these passive headers may still require a compatible source URL.

## Antenna in Full and Lite

The TV controls tuner buffering, reception and supported tracks. Vela allows one automatic retune after a connection failure or timeout. A minute of stable reception makes another retune available for a later outage. Neither mode retries while the tuner reports weak reception or a parental block. When the block clears, Vela waits for a new picture or audio signal with a timeout. Lite keeps the network player inactive.

Implementation references: [Media3 load-control targets](https://developer.android.com/reference/androidx/media3/exoplayer/DefaultLoadControl.Builder), [Media3 live windows and recovery](https://developer.android.com/media/media3/exoplayer/live-streaming).
