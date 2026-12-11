package com.thor5.gallery;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;

import java.io.FileDescriptor;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Reads a video's specs, rewraps it (no re-encode), or re-encodes it with the phone's hardware codecs. */
class Transcoder {
    interface Progress {
        void on(long posUs, long durUs);
        boolean cancelled();
    }

    static class Spec {
        String vMime = "", aMime = "";
        int w, h, rot, aRate, aCh;
        double fps;
        long durUs, bitrate, size;

        static String codecName(String mime) {
            if (mime == null || mime.isEmpty()) return "none";
            switch (mime) {
                case "video/avc": return "H.264";
                case "video/hevc": return "HEVC (H.265)";
                case "video/mp4v-es": return "MPEG-4";
                case "video/mjpeg": return "Motion JPEG";
                case "audio/mp4a-latm": return "AAC";
                case "audio/raw": return "PCM";
                case "audio/g711-alaw": case "audio/g711-mlaw": return "G.711";
                default: return mime.substring(mime.indexOf('/') + 1);
            }
        }

        String describe() {
            String s = codecName(vMime) + ", " + w + "x" + h;
            if (fps > 0) s += String.format(Locale.US, ", %.4g fps", fps);
            if (bitrate > 0) s += String.format(Locale.US, ", %.1f Mbps", bitrate / 1e6);
            if (durUs > 0) s += String.format(Locale.US, ", %d:%02d", durUs / 60000000, (durUs / 1000000) % 60);
            if (size > 0) s += String.format(Locale.US, ", %.1f MB", size / 1048576.0);
            s += "\nAudio: " + (aMime.isEmpty() ? "none" : codecName(aMime) + (aRate > 0 ? " " + aRate / 1000 + " kHz" : "") + (aCh > 0 ? (aCh == 1 ? " mono" : " " + aCh + "ch") : ""));
            return s;
        }
    }

    static Spec probe(Context ctx, Uri src, long size) throws IOException {
        Spec s = new Spec();
        s.size = size;
        MediaExtractor ex = new MediaExtractor();
        try {
            ex.setDataSource(ctx, src, null);
            int v = -1;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String m = f.getString(MediaFormat.KEY_MIME);
                if (m == null) continue;
                if (m.startsWith("video/") && v < 0) {
                    v = i;
                    s.vMime = m;
                    s.w = f.containsKey(MediaFormat.KEY_WIDTH) ? f.getInteger(MediaFormat.KEY_WIDTH) : 0;
                    s.h = f.containsKey(MediaFormat.KEY_HEIGHT) ? f.getInteger(MediaFormat.KEY_HEIGHT) : 0;
                    if (f.containsKey(MediaFormat.KEY_ROTATION)) s.rot = f.getInteger(MediaFormat.KEY_ROTATION);
                    if (f.containsKey(MediaFormat.KEY_DURATION)) s.durUs = f.getLong(MediaFormat.KEY_DURATION);
                } else if (m.startsWith("audio/") && s.aMime.isEmpty()) {
                    s.aMime = m;
                    if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) s.aRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) s.aCh = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                }
            }
            if (v < 0) throw new IOException("no video track found");
            // Measure the real frame rate from the first frames' timestamps.
            ex.selectTrack(v);
            long min = Long.MAX_VALUE, max = Long.MIN_VALUE;
            int n = 0;
            while (n < 90) {
                long t = ex.getSampleTime();
                if (t < 0) break;
                min = Math.min(min, t);
                max = Math.max(max, t);
                n++;
                if (!ex.advance()) break;
            }
            if (n > 1 && max > min) s.fps = (n - 1) * 1e6 / (max - min);
            if (s.durUs > 0 && size > 0) s.bitrate = size * 8L * 1000000L / s.durUs;
        } finally {
            ex.release();
        }
        return s;
    }

    /** Copies the existing streams into a fresh MP4. No quality change, about as fast as a file copy. */
    static void rewrap(Context ctx, Uri src, FileDescriptor out, Progress p, List<String> dropped) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        MediaMuxer mux = null;
        boolean started = false;
        try {
            ex.setDataSource(ctx, src, null);
            mux = new MediaMuxer(out, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int n = ex.getTrackCount();
            int[] map = new int[n];
            int videos = 0, rot = 0, maxIn = 4 * 1024 * 1024;
            long dur = 0;
            for (int i = 0; i < n; i++) {
                map[i] = -1;
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime == null || !(mime.startsWith("video/") || mime.startsWith("audio/"))) continue;
                try {
                    map[i] = mux.addTrack(f);
                    ex.selectTrack(i);
                    if (mime.startsWith("video/")) {
                        videos++;
                        if (f.containsKey(MediaFormat.KEY_ROTATION)) rot = f.getInteger(MediaFormat.KEY_ROTATION);
                    }
                    if (f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) maxIn = Math.max(maxIn, f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE));
                    if (f.containsKey(MediaFormat.KEY_DURATION)) dur = Math.max(dur, f.getLong(MediaFormat.KEY_DURATION));
                } catch (Exception e) {
                    dropped.add(Spec.codecName(mime));
                }
            }
            if (videos == 0) throw new IOException("this video's format can't be rewrapped, use H.264 instead");
            if (rot != 0) mux.setOrientationHint(rot);
            mux.start();
            started = true;
            ByteBuffer buf = ByteBuffer.allocateDirect(maxIn);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            while (true) {
                if (p.cancelled()) throw new IOException("stopped");
                int t = ex.getSampleTrackIndex();
                if (t < 0) break;
                buf.clear();
                int sz = ex.readSampleData(buf, 0);
                if (sz < 0) break;
                if (map[t] >= 0) {
                    info.set(0, sz, ex.getSampleTime(),
                            (ex.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
                    mux.writeSampleData(map[t], buf, info);
                }
                p.on(ex.getSampleTime(), dur);
                ex.advance();
            }
            mux.stop();
            started = false;
        } finally {
            try { if (started) mux.stop(); } catch (Exception ignored) {}
            try { if (mux != null) mux.release(); } catch (Exception ignored) {}
            ex.release();
        }
    }

    /**
     * Re-encodes the video with the phone's hardware encoder. Audio is copied as-is when MP4 can hold it.
     * @param outMime video/avc or video/hevc
     * @param fps     target frame rate, or 0 to keep the source's (frames are only ever dropped, never invented)
     */
    static void transcode(Context ctx, Uri src, FileDescriptor out, String outMime, int fps, int bitrate,
                          Progress p, List<String> dropped) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec dec = null, enc = null;
        Surface surface = null;
        HandlerThread ht = new HandlerThread("thor5-enc");
        final MediaMuxer mux = new MediaMuxer(out, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        final boolean[] started = {false};
        final int[] vOut = {-1};
        final Exception[] err = {null};
        final CountDownLatch done = new CountDownLatch(1);
        try {
            ex.setDataSource(ctx, src, null);
            int vT = -1, aT = -1;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                String m = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (m == null) continue;
                if (m.startsWith("video/") && vT < 0) vT = i;
                else if (m.startsWith("audio/") && aT < 0) aT = i;
            }
            if (vT < 0) throw new IOException("no video track found");
            MediaFormat inF = ex.getTrackFormat(vT);
            String inMime = inF.getString(MediaFormat.KEY_MIME);
            int w = inF.getInteger(MediaFormat.KEY_WIDTH) & ~1, h = inF.getInteger(MediaFormat.KEY_HEIGHT) & ~1;
            int rot = inF.containsKey(MediaFormat.KEY_ROTATION) ? inF.getInteger(MediaFormat.KEY_ROTATION) : 0;
            long dur = inF.containsKey(MediaFormat.KEY_DURATION) ? inF.getLong(MediaFormat.KEY_DURATION) : 0;
            int srcFps = inF.containsKey(MediaFormat.KEY_FRAME_RATE) ? inF.getInteger(MediaFormat.KEY_FRAME_RATE) : 30;

            int aOut = -1;
            if (aT >= 0) {
                MediaFormat af = ex.getTrackFormat(aT);
                try { aOut = mux.addTrack(af); }
                catch (Exception e) { dropped.add(Spec.codecName(af.getString(MediaFormat.KEY_MIME)) + " audio"); }
            }
            if (rot != 0) mux.setOrientationHint(rot);

            MediaFormat outF = MediaFormat.createVideoFormat(outMime, w, h);
            outF.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            outF.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
            outF.setInteger(MediaFormat.KEY_FRAME_RATE, fps > 0 ? fps : Math.max(1, srcFps));
            outF.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);

            enc = MediaCodec.createEncoderByType(outMime);
            ht.start();
            enc.setCallback(new MediaCodec.Callback() {
                @Override public void onInputBufferAvailable(MediaCodec c, int i) {}
                @Override public void onOutputBufferAvailable(MediaCodec c, int i, MediaCodec.BufferInfo info) {
                    try {
                        ByteBuffer b = c.getOutputBuffer(i);
                        if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0;
                        synchronized (mux) {
                            if (info.size > 0 && started[0] && b != null) mux.writeSampleData(vOut[0], b, info);
                        }
                        c.releaseOutputBuffer(i, false);
                        if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) done.countDown();
                    } catch (Exception e) {
                        err[0] = e;
                        done.countDown();
                    }
                }
                @Override public void onError(MediaCodec c, MediaCodec.CodecException e) {
                    err[0] = e;
                    done.countDown();
                }
                @Override public void onOutputFormatChanged(MediaCodec c, MediaFormat f) {
                    synchronized (mux) {
                        if (!started[0]) {
                            vOut[0] = mux.addTrack(f);
                            mux.start();
                            started[0] = true;
                        }
                    }
                }
            }, new Handler(ht.getLooper()));
            enc.configure(outF, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            surface = enc.createInputSurface();
            enc.start();

            dec = MediaCodec.createDecoderByType(inMime);
            dec.configure(inF, surface, null, 0);
            dec.start();

            ex.selectTrack(vT);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inDone = false, outDone = false;
            long step = fps > 0 ? 1000000L / fps : 0, nextKeep = Long.MIN_VALUE;
            while (!outDone) {
                if (p.cancelled()) throw new IOException("stopped");
                if (err[0] != null) throw err[0];
                if (!inDone) {
                    int i = dec.dequeueInputBuffer(10000);
                    if (i >= 0) {
                        ByteBuffer b = dec.getInputBuffer(i);
                        int sz = ex.readSampleData(b, 0);
                        if (sz < 0) {
                            dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            dec.queueInputBuffer(i, 0, sz, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int o = dec.dequeueOutputBuffer(info, 10000);
                if (o >= 0) {
                    boolean eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    boolean render = info.size > 0;
                    long pts = info.presentationTimeUs;
                    if (render && step > 0) {
                        if (nextKeep == Long.MIN_VALUE) nextKeep = pts;
                        if (pts >= nextKeep - 1000) {
                            nextKeep += step;
                            if (nextKeep < pts) nextKeep = pts + step;
                        } else render = false;
                    }
                    if (render) dec.releaseOutputBuffer(o, pts * 1000L);
                    else dec.releaseOutputBuffer(o, false);
                    p.on(pts, dur);
                    if (eos) {
                        enc.signalEndOfInputStream();
                        outDone = true;
                    }
                }
            }
            for (int i = 0; i < 120 && !done.await(500, TimeUnit.MILLISECONDS); i++)
                if (p.cancelled()) throw new IOException("stopped");
            if (err[0] != null) throw err[0];
            if (!started[0]) throw new IOException("the encoder produced no video");

            if (aOut >= 0) {
                ex.unselectTrack(vT);
                ex.selectTrack(aT);
                ex.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
                ByteBuffer buf = ByteBuffer.allocateDirect(1024 * 1024);
                MediaCodec.BufferInfo ai = new MediaCodec.BufferInfo();
                while (true) {
                    if (p.cancelled()) throw new IOException("stopped");
                    buf.clear();
                    int sz = ex.readSampleData(buf, 0);
                    if (sz < 0) break;
                    ai.set(0, sz, ex.getSampleTime(), MediaCodec.BUFFER_FLAG_KEY_FRAME);
                    synchronized (mux) { mux.writeSampleData(aOut, buf, ai); }
                    ex.advance();
                }
            }
            synchronized (mux) {
                mux.stop();
                started[0] = false;
            }
        } finally {
            try { if (dec != null) { dec.stop(); dec.release(); } } catch (Exception ignored) {}
            try { if (enc != null) { enc.stop(); enc.release(); } } catch (Exception ignored) {}
            try { if (surface != null) surface.release(); } catch (Exception ignored) {}
            ht.quitSafely();
            synchronized (mux) {
                try { if (started[0]) mux.stop(); } catch (Exception ignored) {}
                try { mux.release(); } catch (Exception ignored) {}
            }
            ex.release();
        }
    }
}
