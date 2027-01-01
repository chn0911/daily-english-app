package com.chn0911.dailyenglish;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileInputStream;

/**
 * Main-thread player. Range changes and seek operations are serialized, so a
 * callback from an old seek (or an old file) never resumes the wrong sentence.
 */
final class StudyAudio {
    private final AudioManager manager;
    private final AudioAttributes attributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    private final AudioFocusRequest focus;
    private final Runnable updated;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable boundaryCheck = this::checkBoundary;
    private MediaPlayer player;
    private Runnable failure;
    private boolean prepared;
    private boolean playWhenReady;
    private boolean seeking;
    private int inFlightSeek;
    private Integer pendingSeek;
    private PlaybackRange range = PlaybackRange.NONE;
    private boolean repeatAll;
    private float speed = 1f;

    StudyAudio(Context context, Runnable updated) {
        this.updated = updated;
        manager = context.getSystemService(AudioManager.class);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes)
                .setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener(change -> {
                    if (change < AudioManager.AUDIOFOCUS_GAIN) pause();
                }).build();
    }

    void load(File file, Runnable failed) {
        release();
        failure = failed;
        playWhenReady = true;
        MediaPlayer next = new MediaPlayer();
        player = next;
        try (FileInputStream input = new FileInputStream(file)) {
            next.setAudioAttributes(attributes);
            next.setDataSource(input.getFD());
            next.setOnPreparedListener(ready -> {
                if (player != ready) return;
                prepared = true;
                range = PlaybackRange.of(range.start, range.end, range.repeat, duration());
                if (pendingSeek != null || range.active()) {
                    int target = pendingSeek == null ? range.start : pendingSeek;
                    pendingSeek = null;
                    requestSeek(target);
                } else if (playWhenReady) {
                    if (!startAfterSeek()) failCurrent();
                } else updated.run();
            });
            next.setOnSeekCompleteListener(source -> {
                if (player != source || !seeking) return;
                seeking = false;
                Integer nextTarget = pendingSeek;
                pendingSeek = null;
                if (nextTarget != null) {
                    requestSeek(nextTarget);
                } else if (playWhenReady && !startAfterSeek()) {
                    failCurrent();
                } else updated.run();
            });
            next.setOnErrorListener((source, what, extra) -> {
                if (player == source) failCurrent();
                return true;
            });
            next.setOnCompletionListener(source -> {
                if (player != source || seeking) return;
                handler.removeCallbacks(boundaryCheck);
                if (playWhenReady && (range.active() ? range.repeat : repeatAll)) {
                    requestSeek(range.active() ? range.start : 0);
                } else {
                    playWhenReady = false;
                    manager.abandonAudioFocusRequest(focus);
                    if (!range.active()) requestSeek(0);
                    updated.run();
                }
            });
            next.prepareAsync();
        } catch (Exception error) {
            failCurrent();
        }
    }

    boolean ready() { return prepared; }
    boolean playing() { return prepared && player.isPlaying(); }
    boolean playRequested() { return player != null && playWhenReady; }
    int duration() { return prepared ? player.getDuration() : 0; }
    int position() {
        if (!prepared) return 0;
        if (pendingSeek != null) return pendingSeek;
        if (seeking) return inFlightSeek;
        return player.getCurrentPosition();
    }

    boolean play() {
        if (player == null) return false;
        playWhenReady = true;
        if (!prepared || seeking) return true;
        int restart = range.restart(position());
        if (restart != position() || position() >= duration()) {
            requestSeek(position() >= duration() ? (range.active() ? range.start : 0) : restart);
            return true;
        }
        boolean started = startAfterSeek();
        if (!started) playWhenReady = false;
        return started;
    }

    void pause() {
        playWhenReady = false;
        handler.removeCallbacks(boundaryCheck);
        if (playing()) player.pause();
        manager.abandonAudioFocusRequest(focus);
        updated.run();
    }

    void seek(int position) {
        if (player == null) return;
        requestSeek(position);
    }

    /** Select and immediately play a sentence or custom clip. */
    boolean playRange(int startMs, int endMs, boolean repeat) {
        if (player == null) return false;
        PlaybackRange newRange = PlaybackRange.of(startMs, endMs, repeat, duration());
        if (!newRange.active()) return false;
        range = newRange;
        playWhenReady = true;
        requestSeek(range.start);
        return true;
    }

    /** Select an A/B range, preserving the existing paused/playing intent. */
    void setRange(int startMs, int endMs, boolean repeat) {
        range = PlaybackRange.of(startMs, endMs, repeat, duration());
        if (player != null && range.active() && (!prepared
                || position() < range.start || range.reached(position()))) {
            requestSeek(range.start);
        } else {
            scheduleBoundary();
            updated.run();
        }
    }

    void clearRange() {
        range = PlaybackRange.NONE;
        handler.removeCallbacks(boundaryCheck);
        updated.run();
    }

    int rangeStart() { return range.active() ? range.start : -1; }
    int rangeEnd() { return range.active() ? range.end : -1; }
    boolean rangeRepeating() { return range.active() && range.repeat; }
    void setRepeatAll(boolean repeat) { repeatAll = repeat; updated.run(); }
    boolean repeatAll() { return repeatAll; }

    void setSpeed(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return;
        speed = Math.max(0.5f, Math.min(1.5f, value));
        if (playing()) {
            try {
                player.setPlaybackParams(player.getPlaybackParams().setSpeed(speed).setPitch(1f));
            } catch (IllegalArgumentException | IllegalStateException unsupported) {
                speed = 1f;
            }
        }
        updated.run();
    }

    float speed() { return speed; }

    private boolean startAfterSeek() {
        if (!prepared || player == null || !playWhenReady || seeking) return false;
        try {
            if (manager.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false;
            player.start();
            try {
                player.setPlaybackParams(player.getPlaybackParams().setSpeed(speed).setPitch(1f));
            } catch (IllegalArgumentException | IllegalStateException unsupported) {
                speed = 1f;
            }
            scheduleBoundary();
            updated.run();
            return true;
        } catch (IllegalStateException error) {
            return false;
        }
    }

    private void requestSeek(int position) {
        if (player == null) return;
        if (!prepared) {
            pendingSeek = Math.max(0, position);
            return;
        }
        int target = range.clamp(position, duration());
        if (seeking) {
            pendingSeek = target;
            updated.run();
            return;
        }
        try {
            handler.removeCallbacks(boundaryCheck);
            if (playing()) player.pause();
            seeking = true;
            inFlightSeek = target;
            player.seekTo(target, MediaPlayer.SEEK_CLOSEST);
            updated.run();
        } catch (IllegalStateException error) {
            failCurrent();
        }
    }

    private void scheduleBoundary() {
        handler.removeCallbacks(boundaryCheck);
        if (range.active() && playing() && !seeking) handler.postDelayed(boundaryCheck, 25);
    }

    private void checkBoundary() {
        if (!prepared || !range.active() || seeking || !playWhenReady) return;
        if (range.reached(position())) {
            if (range.repeat) {
                requestSeek(range.start);
            } else {
                pause();
                // Pin the seek bar to the selected endpoint, not trailing
                // silence or the first sound of the next sentence.
                requestSeek(range.end);
            }
        } else scheduleBoundary();
    }

    private void failCurrent() {
        Runnable failed = failure;
        release();
        if (failed != null) failed.run();
    }

    void release() {
        handler.removeCallbacks(boundaryCheck);
        if (player != null) player.release();
        player = null;
        failure = null;
        prepared = false;
        playWhenReady = false;
        seeking = false;
        pendingSeek = null;
        range = PlaybackRange.NONE;
        manager.abandonAudioFocusRequest(focus);
        updated.run();
    }
}
