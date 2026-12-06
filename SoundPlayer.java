package com.terravox.android;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.util.Log;

import com.terravox.core.Sounds;

import java.util.HashMap;
import java.util.Map;

/** Plays the synthesised effects from preloaded static tracks. */
final class SoundPlayer {
    private final Map<String, AudioTrack> tracks = new HashMap<>();

    SoundPlayer() {
        for (String name : Sounds.NAMES) {
            short[] pcm = Sounds.make(name);
            try {
                AudioTrack track = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_GAME)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(Sounds.RATE)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .setBufferSizeInBytes(pcm.length * 2)
                        .build();
                track.write(pcm, 0, pcm.length);
                tracks.put(name, track);
            } catch (IllegalArgumentException | UnsupportedOperationException e) {
                Log.w("Terravox", "Sound unavailable: " + name, e);
            }
        }
    }

    synchronized void play(String name, float volume) {
        AudioTrack track = tracks.get(name);
        if (track == null || volume <= 0) return;
        try {
            track.stop();
            track.reloadStaticData();
            track.setVolume(volume);
            track.play();
        } catch (IllegalStateException e) {
            Log.w("Terravox", "Could not play " + name, e);
        }
    }

    synchronized void release() {
        for (AudioTrack t : tracks.values()) t.release();
        tracks.clear();
    }
}
