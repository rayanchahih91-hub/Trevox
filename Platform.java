package com.terravox.core;

import java.io.File;
import java.util.function.Consumer;

/** Services supplied by the host application. */
public interface Platform {
    File saveDir();

    void saveSettings(String text);

    void sound(String name, float volume);

    /** Shows a text prompt; the callback runs on the game thread and only if confirmed. */
    void askText(String title, String initial, Consumer<String> done);

    void background(Runnable work);

    /** Runs work later on the game thread. */
    void post(Runnable work);

    String localAddress();

    void exit();
}
