package com.chn0911.dailyenglish;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;

import java.io.File;
import java.io.FileInputStream;

final class StudyAudio {
    private final AudioManager manager;
    private final AudioAttributes attributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    private final AudioFocusRequest focus;
    private final Runnable updated;
    private MediaPlayer player;
    private boolean prepared;
    private boolean playWhenReady;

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
        playWhenReady = true;
        MediaPlayer next = new MediaPlayer();
        player = next;
        try (FileInputStream input = new FileInputStream(file)) {
            next.setAudioAttributes(attributes);
            next.setDataSource(input.getFD());
            next.setOnPreparedListener(ready -> {
                if (player != ready) return;
                prepared = true;
                if (!playWhenReady) {
                    updated.run();
                } else if (!play()) {
                    release();
                    failed.run();
                }
            });
            next.setOnErrorListener((source, what, extra) -> {
                if (player == source) {
                    release();
                    failed.run();
                }
                return true;
            });
            next.setOnCompletionListener(source -> {
                if (player == source) {
                    source.seekTo(0);
                    manager.abandonAudioFocusRequest(focus);
                    updated.run();
                }
            });
            next.prepareAsync();
        } catch (Exception error) {
            release();
            failed.run();
        }
    }

    boolean ready() { return prepared; }
    boolean playing() { return prepared && player.isPlaying(); }
    int duration() { return prepared ? player.getDuration() : 0; }
    int position() { return prepared ? player.getCurrentPosition() : 0; }

    boolean play() {
        if (!prepared || manager.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false;
        player.start();
        updated.run();
        return true;
    }

    void pause() {
        playWhenReady = false;
        if (playing()) player.pause();
        manager.abandonAudioFocusRequest(focus);
        updated.run();
    }

    void seek(int position) {
        if (prepared) player.seekTo(Math.max(0, Math.min(position, duration())), MediaPlayer.SEEK_CLOSEST);
    }

    void release() {
        if (player != null) player.release();
        player = null;
        prepared = false;
        manager.abandonAudioFocusRequest(focus);
        updated.run();
    }
}
