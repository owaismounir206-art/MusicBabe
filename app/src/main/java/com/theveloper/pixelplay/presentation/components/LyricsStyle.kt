package com.theveloper.pixelplay.presentation.components

/**
 * How synced and plain lyrics are drawn. The choice is stored under [LyricsStylePreferenceKey] in
 * the app DataStore and picked in the lyrics "more" sheet.
 */
enum class LyricsStyle(val key: String) {
    /** The active line grows into the display face and its words light up with a small pop. */
    Scena("scena"),

    /**
     * The active line sits on a tinted band and the word being sung fills from its start to its
     * end. Lines without word timings light up all at once: timings are never invented.
     */
    Fill("fill"),

    /** Every line keeps one size: the active one turns bold, the others fade with distance. */
    Minimal("minimal"),

    /** Every line sits in a chat bubble on the side of its voice; the active bubble is tinted. */
    Bubbles("bubbles");

    companion object {
        /** The style stored under [key], or [Scena] for a missing or unknown value. */
        fun fromKey(key: String?): LyricsStyle = entries.firstOrNull { it.key == key } ?: Scena
    }
}

/** DataStore key of the chosen [LyricsStyle]. */
const val LyricsStylePreferenceKey = "lyrics_style"
