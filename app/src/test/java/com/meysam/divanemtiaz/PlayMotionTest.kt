package com.meysam.divanemtiaz

import org.junit.Assert.*
import org.junit.Test

class PlayMotionTest {
    @Test fun upperFaceAlwaysMatchesTheSavedRoll() {
        for(n in 1..6) {
            val dots=Die.dots[n-1]
            assertEquals(n,dots.distinct().size)
            assertEquals(Die.normals[n-1].z,-Die.normals[6-n].z,0f)
            for(side in listOf(1f,-1f)) {
                val pose=Die.Pose(n,1f,side)
                val faces=Die.normals.map { pose.rotate(it).z }
                assertEquals(n,faces.indexOf(faces.max())+1)
                assertTrue(faces[n-1]>.95f)
                for(step in 0..100) {
                    val f=Die.Pose(n,step/100f,side)
                    assertTrue(Die.normals.count { f.rotate(it).z>0 } in 1..3)
                }
            }
        }
    }
    @Test fun pointerAndWinnerCoincideEvenOnLastSlice() {
        for(n in 2..16) for(src in 0 until n) for(dst in 0 until n) {
            val a=PlayMotion.rotation(n,src,dst,1f)
            assertEquals(1080f,a+dst*360f/n,.001f)
        }
        assertEquals(1f,PlayMotion(0,0).fraction(0),0f)
        assertEquals(0f,PlayMotion(500,500).fraction(0),0f)
        assertEquals(.5f,PlayMotion(500,500).fraction(750),0f)
        assertEquals(1f,PlayMotion(500,500).fraction(1200),0f)
    }
}
