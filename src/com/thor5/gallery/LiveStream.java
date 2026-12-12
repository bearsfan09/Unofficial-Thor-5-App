package com.thor5.gallery;

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.os.Build;
import android.view.Surface;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * A small RTSP player for the scope's live view (rtsp://192.168.42.1/live).
 * Standard RTSP 1.0 with H.264 video carried as RTP over the same TCP connection
 * (interleaved), decoded with the phone's hardware decoder onto a Surface. AAC audio is played when the scope offers it.
 */
class LiveStream implements Runnable {
    interface Listener {
        void onState(String text, boolean playing);
        void onSize(int width, int height);
    }

    static final String HOST = "192.168.42.1";
    static final int PORT = 554;
    static final String URL = "rtsp://" + HOST + "/live";
    static final byte[] START = {0, 0, 0, 1};

    final Surface surface;
    final Listener listener;
    volatile boolean stop;
    Socket sock;
    DataInputStream in;
    OutputStream out;
    int cseq = 1;
    String session;
    MediaCodec codec;
    final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    byte[] sps, pps;
    final ByteArrayOutputStream frame = new ByteArrayOutputStream(256 * 1024);
    final ByteArrayOutputStream fu = new ByteArrayOutputStream(256 * 1024);
    boolean frameHasKey, started, fuOk;
    long frames;
    // Audio (optional): AAC sent as "mpeg4-generic" RTP on channel 2.
    String audioTrack;
    int aRate, aChannels = 1, aSizeBits = 13, aIndexBits = 3;
    byte[] aConfig;
    boolean audioOn;
    MediaCodec aCodec;
    android.media.AudioTrack speaker;
    final MediaCodec.BufferInfo aInfo = new MediaCodec.BufferInfo();

    LiveStream(Surface surface, Listener listener) {
        this.surface = surface;
        this.listener = listener;
    }

    void start() { new Thread(this, "live-stream").start(); }

    void stop() {
        stop = true;
        try { if (sock != null) sock.close(); } catch (Exception ignored) {}
    }

    @Override
    public void run() {
        String end = "Live view stopped.";
        try {
            listener.onState("Connecting to the scope's live view…", false);
            sock = new Socket();
            sock.setTcpNoDelay(true);
            sock.connect(new InetSocketAddress(HOST, PORT), 5000);
            sock.setSoTimeout(8000);
            in = new DataInputStream(new java.io.BufferedInputStream(sock.getInputStream(), 64 * 1024));
            out = sock.getOutputStream();

            request("OPTIONS", URL, "");
            String[] d = request("DESCRIBE", URL, "Accept: application/sdp\r\n");
            String track = parseSdp(d[1]);
            String[] s = request("SETUP", track, "Transport: RTP/AVP/TCP;unicast;interleaved=0-1\r\n");
            session = header(s[0], "Session");
            if (session == null) throw new IOException("The scope did not open a stream session.");
            int semi = session.indexOf(';');
            if (semi > 0) session = session.substring(0, semi);
            if (audioTrack != null) {
                // Sound is a bonus: if anything about it fails, carry on with the picture alone.
                try {
                    send("SETUP", audioTrack, "Transport: RTP/AVP/TCP;unicast;interleaved=2-3\r\n");
                    String st = line();
                    while (st.isEmpty()) st = line();
                    int len = 0;
                    for (String l = line(); !l.isEmpty(); l = line())
                        if (l.toLowerCase().startsWith("content-length:")) len = Integer.parseInt(l.substring(15).trim());
                    if (len > 0) in.readFully(new byte[len]);
                    if (st.contains(" 200")) startAudio();
                } catch (IOException e) { throw e; } catch (Exception e) { audioOn = false; }
            }
            request("PLAY", URL, "Range: npt=0.000-\r\n");
            listener.onState("Waiting for the first picture…", false);

            long lastPing = System.currentTimeMillis();
            while (!stop) {
                int b = in.readUnsignedByte();
                if (b == '$') {
                    int channel = in.readUnsignedByte();
                    int len = in.readUnsignedShort();
                    byte[] p = new byte[len];
                    in.readFully(p);
                    if (channel == 0) rtp(p);
                    else if (channel == 2 && audioOn) { try { audio(p); } catch (Exception e) { audioOn = false; } }
                } else {
                    skipReply(b); // an answer to a keep-alive
                }
                drain();
                long now = System.currentTimeMillis();
                if (now - lastPing > 15000) { lastPing = now; send("OPTIONS", URL, ""); }
            }
        } catch (Exception e) {
            if (!stop) end = "Live view stopped: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        } finally {
            try { if (out != null && session != null && !sock.isClosed()) send("TEARDOWN", URL, ""); } catch (Exception ignored) {}
            try { if (sock != null) sock.close(); } catch (Exception ignored) {}
            try { if (codec != null) { codec.stop(); codec.release(); } } catch (Exception ignored) {}
            codec = null;
            try { if (aCodec != null) { aCodec.stop(); aCodec.release(); } } catch (Exception ignored) {}
            try { if (speaker != null) { speaker.pause(); speaker.flush(); speaker.release(); } } catch (Exception ignored) {}
            listener.onState(end, false);
        }
    }

    // ---------------------------------------------------------------- RTSP

    void send(String method, String url, String extra) throws IOException {
        String r = method + " " + url + " RTSP/1.0\r\nCSeq: " + (cseq++) + "\r\nUser-Agent: UT5A\r\n"
                + (session != null ? "Session: " + session + "\r\n" : "") + extra + "\r\n";
        out.write(r.getBytes(StandardCharsets.US_ASCII));
        out.flush();
    }

    /** Sends a request and returns {headers, body}. Only used before PLAY, when no video is flowing yet. */
    String[] request(String method, String url, String extra) throws IOException {
        send(method, url, extra);
        String status = "";
        while (status.isEmpty()) {
            int first = in.readUnsignedByte();
            if (first == '$') { // video can start arriving before the answer to PLAY
                int channel = in.readUnsignedByte();
                byte[] p = new byte[in.readUnsignedShort()];
                in.readFully(p);
                if (channel == 0) rtp(p);
                continue;
            }
            status = (first == '\n' || first == '\r') ? "" : (char) first + line();
        }
        StringBuilder h = new StringBuilder(status).append('\n');
        int len = 0;
        for (String l = line(); !l.isEmpty(); l = line()) {
            h.append(l).append('\n');
            if (l.toLowerCase().startsWith("content-length:")) len = Integer.parseInt(l.substring(15).trim());
        }
        byte[] body = new byte[len];
        in.readFully(body);
        if (!status.contains(" 200")) throw new IOException("The scope answered " + method + " with: " + status);
        return new String[]{h.toString(), new String(body, StandardCharsets.UTF_8)};
    }

    String line() throws IOException {
        StringBuilder sb = new StringBuilder();
        for (int c = in.readUnsignedByte(); c != '\n'; c = in.readUnsignedByte()) {
            if (c != '\r') sb.append((char) c);
            if (sb.length() > 8192) throw new IOException("Unexpected data from the scope.");
        }
        return sb.toString();
    }

    void skipReply(int first) throws IOException {
        int len = 0;
        String l = (char) first + line();
        while (!l.isEmpty()) {
            if (l.toLowerCase().startsWith("content-length:")) len = Integer.parseInt(l.substring(15).trim());
            l = line();
        }
        if (len > 0) in.readFully(new byte[len]);
    }

    static String header(String headers, String name) {
        for (String l : headers.split("\n"))
            if (l.toLowerCase().startsWith(name.toLowerCase() + ":")) return l.substring(name.length() + 1).trim();
        return null;
    }

    /** Finds the video track's control URL and, when given, its SPS/PPS. */
    String parseSdp(String sdp) throws IOException {
        boolean video = false, audio = false;
        String control = null;
        for (String l : sdp.split("\r?\n")) {
            if (l.startsWith("m=")) { video = l.startsWith("m=video"); audio = l.startsWith("m=audio"); }
            if (audio) { sdpAudio(l); continue; }
            if (!video) continue;
            if (l.startsWith("a=rtpmap:") && !l.toUpperCase().contains("H264"))
                throw new IOException("This scope streams " + l.substring(l.indexOf(' ') + 1) + ", which this app can't show yet.");
            if (l.startsWith("a=control:")) control = l.substring(10).trim();
            int i = l.indexOf("sprop-parameter-sets=");
            if (i >= 0) {
                String v = l.substring(i + 21);
                int e = v.indexOf(';');
                if (e >= 0) v = v.substring(0, e);
                String[] parts = v.trim().split(",");
                try {
                    if (parts.length > 0) sps = Base64.getDecoder().decode(parts[0].trim());
                    if (parts.length > 1) pps = Base64.getDecoder().decode(parts[1].trim());
                } catch (Exception ignored) { sps = null; pps = null; }
            }
        }
        if (control == null) control = "track1";
        if (control.startsWith("rtsp://")) return control;
        if (control.equals("*")) return URL;
        return URL + "/" + control;
    }

    // ---------------------------------------------------------------- audio

    void sdpAudio(String l) {
        try {
            if (l.startsWith("a=rtpmap:")) {
                String[] f = l.substring(l.indexOf(' ') + 1).trim().split("/");
                if (f[0].equalsIgnoreCase("mpeg4-generic") && f.length > 1) {
                    aRate = Integer.parseInt(f[1]);
                    if (f.length > 2) aChannels = Integer.parseInt(f[2]);
                }
            } else if (l.startsWith("a=control:")) {
                String c = l.substring(10).trim();
                audioTrack = c.startsWith("rtsp://") ? c : URL + "/" + c;
            } else if (l.startsWith("a=fmtp:")) {
                for (String kv : l.substring(l.indexOf(' ') + 1).split(";")) {
                    String[] p = kv.trim().split("=", 2);
                    if (p.length < 2) continue;
                    String k = p[0].toLowerCase(), v = p[1].trim();
                    if (k.equals("sizelength")) aSizeBits = Integer.parseInt(v);
                    else if (k.equals("indexlength")) aIndexBits = Integer.parseInt(v);
                    else if (k.equals("config") && v.length() >= 4 && v.length() % 2 == 0) {
                        aConfig = new byte[v.length() / 2];
                        for (int i = 0; i < aConfig.length; i++) aConfig[i] = (byte) Integer.parseInt(v.substring(2 * i, 2 * i + 2), 16);
                    }
                }
            }
        } catch (Exception ignored) {}
    }

    void startAudio() throws Exception {
        if (aRate <= 0) return; // not the AAC format this app understands
        if (aConfig == null) { // describe plain AAC-LC ourselves
            int[] rates = {96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350};
            int idx = 4;
            for (int i = 0; i < rates.length; i++) if (rates[i] == aRate) idx = i;
            aConfig = new byte[]{(byte) ((2 << 3) | (idx >> 1)), (byte) (((idx & 1) << 7) | (aChannels << 3))};
        }
        MediaFormat f = MediaFormat.createAudioFormat("audio/mp4a-latm", aRate, aChannels);
        f.setByteBuffer("csd-0", ByteBuffer.wrap(aConfig));
        aCodec = MediaCodec.createDecoderByType("audio/mp4a-latm");
        aCodec.configure(f, null, null, 0);
        aCodec.start();
        audioOn = true;
    }

    /** One RTP packet holds a small table of sizes followed by that many AAC frames. */
    void audio(byte[] p) {
        if (p.length < 12) return;
        int cc = p[0] & 0x0F;
        boolean ext = (p[0] & 0x10) != 0, pad = (p[0] & 0x20) != 0;
        long ts = ((p[4] & 0xFFL) << 24) | ((p[5] & 0xFFL) << 16) | ((p[6] & 0xFFL) << 8) | (p[7] & 0xFFL);
        int off = 12 + cc * 4;
        if (ext) { if (off + 4 > p.length) return; off += 4 + 4 * (((p[off + 2] & 0xFF) << 8) | (p[off + 3] & 0xFF)); }
        int end = p.length - (pad ? (p[p.length - 1] & 0xFF) : 0);
        if (off + 2 > end) return;
        int headerBits = ((p[off] & 0xFF) << 8) | (p[off + 1] & 0xFF);
        int each = aSizeBits + aIndexBits;
        if (each <= 0 || each > 24) return;
        int count = headerBits / each;
        int table = off + 2, data = table + (headerBits + 7) / 8;
        for (int n = 0; n < count && data < end; n++) {
            int bit = n * each, size = 0;
            for (int k = 0; k < aSizeBits; k++) {
                int b = bit + k, idx = table + b / 8;
                if (idx >= end) return;
                size = (size << 1) | ((p[idx] >> (7 - b % 8)) & 1);
            }
            if (size <= 0 || data + size > end) return;
            int i = aCodec.dequeueInputBuffer(0);
            if (i >= 0) {
                ByteBuffer buf = aCodec.getInputBuffer(i);
                if (buf != null && buf.capacity() >= size) {
                    buf.clear();
                    buf.put(p, data, size);
                    aCodec.queueInputBuffer(i, 0, size, (ts + n * 1024L) * 1000000L / aRate, 0);
                } else aCodec.queueInputBuffer(i, 0, 0, 0, 0);
            }
            data += size;
        }
    }

    void drainAudio() {
        if (aCodec == null || !audioOn) return;
        try {
            for (int n = 0; n < 8; n++) {
                int o = aCodec.dequeueOutputBuffer(aInfo, 0);
                if (o >= 0) {
                    ByteBuffer pcm = aCodec.getOutputBuffer(o);
                    if (pcm != null && aInfo.size > 0) {
                        if (speaker == null) {
                            MediaFormat of = aCodec.getOutputFormat();
                            int rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE), ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                            int mask = ch >= 2 ? android.media.AudioFormat.CHANNEL_OUT_STEREO : android.media.AudioFormat.CHANNEL_OUT_MONO;
                            int min = android.media.AudioTrack.getMinBufferSize(rate, mask, android.media.AudioFormat.ENCODING_PCM_16BIT);
                            speaker = new android.media.AudioTrack.Builder()
                                    .setAudioAttributes(new android.media.AudioAttributes.Builder()
                                            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE).build())
                                    .setAudioFormat(new android.media.AudioFormat.Builder()
                                            .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(mask).build())
                                    .setBufferSizeInBytes(Math.max(min, 1) * 4)
                                    .setTransferMode(android.media.AudioTrack.MODE_STREAM).build();
                            speaker.play();
                        }
                        pcm.position(aInfo.offset).limit(aInfo.offset + aInfo.size);
                        // Never wait on the speaker: a full buffer drops sound rather than stalling the picture.
                        speaker.write(pcm, aInfo.size, android.media.AudioTrack.WRITE_NON_BLOCKING);
                    }
                    aCodec.releaseOutputBuffer(o, false);
                } else if (o != MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) break;
            }
        } catch (Exception e) { audioOn = false; }
    }

    // ---------------------------------------------------------------- RTP + H.264

    void rtp(byte[] p) throws IOException {
        if (p.length < 12) return;
        int cc = p[0] & 0x0F;
        boolean ext = (p[0] & 0x10) != 0, pad = (p[0] & 0x20) != 0, marker = (p[1] & 0x80) != 0;
        long ts = ((p[4] & 0xFFL) << 24) | ((p[5] & 0xFFL) << 16) | ((p[6] & 0xFFL) << 8) | (p[7] & 0xFFL);
        int off = 12 + cc * 4;
        if (ext) { if (off + 4 > p.length) return; off += 4 + 4 * (((p[off + 2] & 0xFF) << 8) | (p[off + 3] & 0xFF)); }
        int end = p.length - (pad ? (p[p.length - 1] & 0xFF) : 0);
        if (off >= end) return;
        int type = p[off] & 0x1F;
        if (type >= 1 && type <= 23) {
            nal(p, off, end - off);
        } else if (type == 24) { // STAP-A: several small units in one packet
            int i = off + 1;
            while (i + 2 <= end) {
                int n = ((p[i] & 0xFF) << 8) | (p[i + 1] & 0xFF);
                i += 2;
                if (n == 0 || i + n > end) break;
                nal(p, i, n);
                i += n;
            }
        } else if (type == 28 && off + 2 <= end) { // FU-A: one big unit split over packets
            int fh = p[off + 1] & 0xFF;
            if ((fh & 0x80) != 0) { fu.reset(); fu.write((p[off] & 0xE0) | (fh & 0x1F)); fuOk = true; }
            if (fuOk) fu.write(p, off + 2, end - off - 2);
            if ((fh & 0x40) != 0 && fuOk) { byte[] u = fu.toByteArray(); fuOk = false; nal(u, 0, u.length); }
        }
        if (marker) flush(ts);
    }

    void nal(byte[] b, int off, int len) {
        int type = b[off] & 0x1F;
        if (type == 7) { sps = java.util.Arrays.copyOfRange(b, off, off + len); return; }
        if (type == 8) { pps = java.util.Arrays.copyOfRange(b, off, off + len); return; }
        if (type == 5) frameHasKey = true;
        if (type != 1 && type != 5) return; // picture data only
        frame.write(START, 0, 4);
        frame.write(b, off, len);
    }

    void flush(long ts) throws IOException {
        byte[] f = frame.toByteArray();
        boolean key = frameHasKey;
        frame.reset();
        frameHasKey = false;
        if (f.length == 0 || sps == null || pps == null) return;
        if (!started && !key) return; // wait for a full picture to start from
        if (codec == null) {
            MediaFormat fmt = MediaFormat.createVideoFormat("video/avc", 1280, 960);
            fmt.setByteBuffer("csd-0", ByteBuffer.wrap(join(START, sps)));
            fmt.setByteBuffer("csd-1", ByteBuffer.wrap(join(START, pps)));
            if (Build.VERSION.SDK_INT >= 30) fmt.setInteger(MediaFormat.KEY_LOW_LATENCY, 1);
            codec = MediaCodec.createDecoderByType("video/avc");
            codec.configure(fmt, surface, null, 0);
            codec.start();
        }
        if (key) f = join(join(START, sps), join(join(START, pps), f));
        int i = codec.dequeueInputBuffer(key ? 200000 : 20000);
        if (i < 0) { if (key) return; started = false; return; } // decoder is behind: skip ahead to the next full picture
        ByteBuffer buf = codec.getInputBuffer(i);
        if (buf == null || buf.capacity() < f.length) { codec.queueInputBuffer(i, 0, 0, 0, 0); started = false; return; }
        buf.clear();
        buf.put(f);
        codec.queueInputBuffer(i, 0, f.length, ts * 1000L / 90L, 0);
        started = true;
    }

    void drain() {
        drainAudio();
        if (codec == null) return;
        for (int n = 0; n < 8; n++) {
            int o = codec.dequeueOutputBuffer(info, 0);
            if (o >= 0) {
                codec.releaseOutputBuffer(o, true);
                if (frames++ == 0) listener.onState("", true);
            } else if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                MediaFormat f = codec.getOutputFormat();
                int w = f.getInteger(MediaFormat.KEY_WIDTH), h = f.getInteger(MediaFormat.KEY_HEIGHT);
                if (f.containsKey("crop-right") && f.containsKey("crop-left")) w = f.getInteger("crop-right") - f.getInteger("crop-left") + 1;
                if (f.containsKey("crop-bottom") && f.containsKey("crop-top")) h = f.getInteger("crop-bottom") - f.getInteger("crop-top") + 1;
                listener.onSize(w, h);
            } else break;
        }
    }

    static byte[] join(byte[] a, byte[] b) {
        byte[] r = new byte[a.length + b.length];
        System.arraycopy(a, 0, r, 0, a.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }
}
