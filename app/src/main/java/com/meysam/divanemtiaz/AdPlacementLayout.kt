package com.meysam.divanemtiaz

/** The placement determines how much of the surrounding page an ad can use. */
internal enum class AdPlacementLayout(val width: Int, val height: Int) {
    STRIP(360, 56),
    STICKY(360, 54),
    NATIVE(360, 88),
    LANDSCAPE(360, 130),
    PORTRAIT(192, 256),
    RESULT(320, 180),
    FULLSCREEN(0, 0);

    fun frame(configured: AdSize?): AdSize {
        if (configured == null) return AdSize(width, height)
        if (this == PORTRAIT || this == RESULT) {
            val fittedWidth = minOf(width, configured.width)
            return AdSize(fittedWidth, fittedWidth * height / width)
        }
        return configured.fit(width, height)
    }

    companion object {
        fun forKey(key: String) = when (key) {
            "sticky_top", "sticky_bottom" -> STICKY
            "home_bottom", "settings_bottom", "referee_idle" -> STRIP
            "history_inline", "ranking_inline" -> NATIVE
            "home_corner", "hub_inline" -> PORTRAIT
            "result_bottom" -> RESULT
            "between_games", "rewarded_offer" -> FULLSCREEN
            else -> LANDSCAPE
        }
    }
}
