package com.meysam.divanemtiaz

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AdSizeTest {
    @Test fun fitsAvailableWidthOrHeightWithoutStretchingOrUpscaling() {
        val banner = AdSize(360, 180)
        assertEquals(banner, banner.fit(420, 400))
        assertEquals(AdSize(260, 130), banner.fit(260, 400))
        assertEquals(AdSize(140, 70), banner.fit(260, 70))
    }

    @Test fun ignoresInvalidOrMissingConfig() {
        assertNull(AdSize.from(null))
        assertNull(AdSize.from(JSONObject().put("width", 0).put("height", 40)))
        assertEquals(AdSize(360, 180), AdSize.from(JSONObject().put("width", 360).put("height", 180)))
    }
    @Test fun advertisedPlacementsHaveDifferentBoundsAndRetainPortraitRatio() {
        assertEquals(AdSize(360, 56), AdPlacementLayout.forKey("referee_idle").frame(null))
        assertEquals(AdSize(360, 88), AdPlacementLayout.forKey("history_inline").frame(null))
        assertEquals(AdSize(192, 256), AdPlacementLayout.forKey("hub_inline").frame(null))
        assertEquals(AdSize(150, 200), AdPlacementLayout.forKey("home_corner").frame(AdSize(150, 100)))
        assertEquals(AdPlacementLayout.FULLSCREEN, AdPlacementLayout.forKey("between_games"))
        assertEquals(AdPlacementLayout.FULLSCREEN, AdPlacementLayout.forKey("rewarded_offer"))
    }
}
