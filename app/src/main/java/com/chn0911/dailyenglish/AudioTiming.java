package com.chn0911.dailyenglish;

import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

/** Local, offline cue detection. Never guess equal-length cues when media is ambiguous. */
final class AudioTiming {
    static final class Cue {
        final int startMs, endMs;
        Cue(int startMs, int endMs) { this.startMs = startMs; this.endMs = endMs; }
    }
    final List<Cue> cues;
    final int durationMs;

    private AudioTiming(AudioSilence.Alignment alignment) {
        java.util.ArrayList<Cue> result = new java.util.ArrayList<>();
        for (int[] range : alignment.ranges) result.add(new Cue(range[0], range[1]));
        cues = java.util.Collections.unmodifiableList(result);
        durationMs = alignment.durationMs;
    }

    /** Must be called off the UI thread; expected texts must be in playback order. */
    static AudioTiming read(File audio, List<String> texts, boolean shadow) throws IOException {
        if (texts == null || texts.size() < 2 || texts.size() > 100) throw new IOException("Invalid cue count");
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(audio.getAbsolutePath());
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat candidate = extractor.getTrackFormat(i);
                String mime = candidate.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    format = candidate;
                    extractor.selectTrack(i);
                    break;
                }
            }
            if (format == null) throw new IOException("Audio track is absent");
            int sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            if (sampleRate < 8000 || channels < 1 || channels > 8) throw new IOException("Unsupported PCM format");
            // Request the standard signed PCM16 decoder output.
            format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT);
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format, null, null, 0);
            codec.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            AudioSilence.Peaks peaks = new AudioSilence.Peaks(sampleRate);
            boolean inputEnded = false, outputEnded = false;
            int idle = 0;
            while (!outputEnded) {
                if (Thread.currentThread().isInterrupted()) throw new IOException("Cue detection cancelled");
                boolean progressed = false;
                if (!inputEnded) {
                    int slot = codec.dequeueInputBuffer(10_000L);
                    if (slot >= 0) {
                        ByteBuffer input = codec.getInputBuffer(slot);
                        if (input == null) throw new IOException("Decoder input absent");
                        input.clear();
                        int size = extractor.readSampleData(input, 0);
                        if (size < 0) {
                            codec.queueInputBuffer(slot, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputEnded = true;
                        } else {
                            codec.queueInputBuffer(slot, 0, size, Math.max(0, extractor.getSampleTime()), 0);
                            extractor.advance();
                        }
                        progressed = true;
                    }
                }
                int out = codec.dequeueOutputBuffer(info, 10_000L);
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat decoded = codec.getOutputFormat();
                    int newRate = decoded.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    channels = decoded.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    if (decoded.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            decoded.getInteger(MediaFormat.KEY_PCM_ENCODING) != AudioFormat.ENCODING_PCM_16BIT) {
                        throw new IOException("PCM16 unavailable");
                    }
                    if (newRate != sampleRate) {
                        if (!peaks.empty()) throw new IOException("Audio sample rate changed");
                        sampleRate = newRate;
                        peaks = new AudioSilence.Peaks(sampleRate);
                    }
                    if (channels < 1 || channels > 8) throw new IOException("Unsupported channel count");
                    progressed = true;
                } else if (out >= 0) {
                    try {
                        ByteBuffer pcm = codec.getOutputBuffer(out);
                        if (pcm != null && info.size > 0) {
                            pcm.order(ByteOrder.LITTLE_ENDIAN);
                            pcm.position(info.offset);
                            pcm.limit(info.offset + info.size);
                            while (pcm.remaining() >= 2 * channels) {
                                int peak = 0;
                                for (int c = 0; c < channels; c++) peak = Math.max(peak, Math.abs((int)pcm.getShort()));
                                peaks.add(peak);
                            }
                            if (peaks.durationMs() > 900_000) throw new IOException("Audio too long for offline cue detection");
                        }
                        outputEnded = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    } finally {
                        codec.releaseOutputBuffer(out, false);
                    }
                    progressed = true;
                }
                idle = progressed ? 0 : idle + 1;
                if (idle > 300) throw new IOException("Audio decoder stalled");
            }
            return new AudioTiming(AudioSilence.align(peaks, texts, shadow));
        } catch (IOException error) {
            throw error;
        } catch (RuntimeException error) {
            throw new IOException("Could not detect reliable sentence timings", error);
        } finally {
            if (codec != null) {
                try { codec.stop(); } catch (Exception ignored) {}
                try { codec.release(); } catch (Exception ignored) {}
            }
            extractor.release();
        }
    }

    /** During a deliberate inter-sentence pause, retain the previous visible sentence. */
    int indexAt(int positionMs) {
        for (int i = cues.size() - 1; i >= 0; i--) if (positionMs >= cues.get(i).startMs) return i;
        return 0;
    }
}
