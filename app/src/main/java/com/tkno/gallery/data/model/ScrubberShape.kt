package com.tkno.gallery.data.model

enum class ScrubberShape(val key: String) {
    CIRCLE("circle"),
    STAR("star"),
    TRIANGLE("triangle"),
    SQUARE("square");

    companion object {
        fun fromKey(key: String?): ScrubberShape {
            return entries.find { it.key.equals(key, ignoreCase = true) } ?: CIRCLE
        }
    }
}
