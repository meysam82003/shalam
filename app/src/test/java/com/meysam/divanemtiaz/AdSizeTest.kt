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
}
