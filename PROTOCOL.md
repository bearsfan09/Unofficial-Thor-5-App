# Thor 5 Wi-Fi commands used by this app

Everything here is plain, unencrypted traffic on the scope's own Wi-Fi network.
Seen on a Thor 5 XD LRF 4-40x, firmware 5.3.11.1193. Other ATN 5-series scopes that
use the Connect 5 app probably behave the same, but that is untested.

## Getting on the network
- On the scope: Wireless > Wifi Mode = AP. The network name stays hidden until then.
- The scope is at `192.168.42.1`. Default Wi-Fi password: `atnsmarthd`.
- The network has no internet, so Android prefers mobile data. An app has to bind its
  sockets to the Wi-Fi network (see `bindWifi()` in `MainActivity.java`).

## Open ports
| Port | What it is | Used by this app |
|------|------------|------------------|
| 80   | Web server: the scope's settings page, and recorded files under `/managerfile/` | yes |
| 554  | RTSP (live video stream) | no |
| 3450 | Gallery service (list / delete recordings) | yes |
| 3451 | Reticles service | no |
| 3425 | Control service (settings by numbered message) | **no, see warning** |
| 53   | DNS | no |

## Gallery service, TCP 3450
One request per connection. Connect, send one message, read one reply, close.

Message framing, both directions:
1. 32 bytes: `0x00 0x01 0x02 ... 0x1F`
2. 4 bytes: length of the JSON, big-endian
3. the JSON, UTF-8

### List recordings
Request:
```json
{"skip":0,"count":1000,"action":"GALLERY_GET_LIST"}
```
Reply (pretty-printed by the scope):
```json
{
  "items": [
    {
      "name": "ATNX0009.MP4",
      "path": "http://192.168.42.1/managerfile/DCIM/100MEDIA/ATNX0009.MP4",
      "pathThumb": "http://192.168.42.1/managerfile/DCIM/100MEDIA/ATNX0009.THM",
      "size": 53354164,
      "timestamp": 1657507620,
      "type": "VIDEO"
    }
  ],
  "result": "OK"
}
```
`timestamp` is Unix seconds from the scope's clock. Items may also carry `fps` and `duration`.

### Download
Plain HTTP GET of `path` (video) or `pathThumb` (JPEG thumbnail). `Range` requests work,
so downloads can resume.

### Delete a recording
```json
{"names":["ATNX0009.MP4"],"action":"GALLERY_DELETE"}
```
`names` is a list of file names exactly as returned by the list. This app sends one name
per request and only after the user confirms. **Deleting is permanent.**

## Settings page, port 80
`http://192.168.42.1/` is the scope's built-in settings and firmware page. The app's
Controls tab simply shows that page.

## Warning: control port 3425
Port 3425 takes numbered JSON messages (`{"msg_id":N,...}`). Message 57 only reads the
firmware version, but **message 7 erases the SD card** and other low numbers reset or
overwrite things. This app never opens port 3425. If you extend the project, do not
guess message numbers.

## Be gentle
The scope froze once during testing when it was probed quickly. Use one connection at a
time, close it cleanly, and don't poll. If the scope locks up, hold Power for 15 seconds.

## Live view (RTSP, port 554)

The scope serves its live picture as a standard RTSP 1.0 stream at `rtsp://192.168.42.1/live`.
The app asks for it the usual way: `OPTIONS`, `DESCRIBE`, `SETUP rtsp://192.168.42.1/live/track1` with
`Transport: RTP/AVP/TCP;unicast;interleaved=0-1`, then `PLAY`. Video is H.264 sent as RTP packets inside the same
TCP connection. `track2` is AAC audio (`mpeg4-generic`), set up the same way with `interleaved=2-3`. Any RTSP player (VLC, ffplay) should open the same address.
