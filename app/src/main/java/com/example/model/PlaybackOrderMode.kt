package com.example.model

enum class PlaybackOrderMode {
    NORMAL,
    SHUFFLE,
    REPEAT_ONE;

    fun next(): PlaybackOrderMode = when (this) {
        NORMAL -> SHUFFLE
        SHUFFLE -> REPEAT_ONE
        REPEAT_ONE -> NORMAL
    }
}
