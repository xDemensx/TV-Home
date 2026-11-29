package com.gathin.tvhome;

/** A backdrop owns resources only while its Home or saver scene is active. */
abstract class SceneBackdrop {
    abstract void start();
    abstract void stop();
    abstract void close();
}
