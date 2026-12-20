package com.theveloper.pixelplay.data.model

/** How the Songs tab of the library lays out its tracks. Stored in the user preferences. */
enum class SongListStyle(val key: String) {
    /** One row per track with a 50 dp cover (the default). */
    List("list"),

    /** Tighter rows with a small cover, to see more tracks at once. */
    Compact("compact"),

    /** Each track on its own raised card with a larger cover. */
    Cards("cards"),

    /** A grid of covers with the title and artist underneath. */
    Grid("grid");

    companion object {
        /** The style stored under [key], or [List] for a missing or unknown value. */
        fun fromKey(key: String?): SongListStyle = entries.firstOrNull { it.key == key } ?: List
    }
}
