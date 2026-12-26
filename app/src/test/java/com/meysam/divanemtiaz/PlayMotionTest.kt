package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test

class PlayMotionTest {
    @Test fun motionIsBoundedByItsDuration() {
        assertEquals(1f,PlayMotion(0,0).fraction(0),0f)
        assertEquals(0f,PlayMotion(500,500).fraction(0),0f)
        assertEquals(.5f,PlayMotion(500,500).fraction(750),0f)
        assertEquals(1f,PlayMotion(500,500).fraction(1200),0f)
    }
}
