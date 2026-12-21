package com.foldledger.app.ui.designpreview.redesign

import androidx.compose.ui.geometry.Rect
import com.foldledger.app.ui.components.FoldLedgerMotion
import org.junit.Assert.*
import org.junit.Test

class AiFlightTest {
    @Test fun endpointsUseFreshBoundsAndCurveCannotOvershoot() {
        val hero = Rect(50.4f,100.7f,130.4f,180.7f)
        val center = Rect(510f,206f,706f,402f)
        val folded = Rect(4f,40.5f,60f,96.5f)
        assertEquals(hero,arc(hero,center,0f))
        assertEquals(center,arc(hero,center,1f))
        assertEquals(folded,arc(folded,center,0f))
        val points = (0..100).map { FoldLedgerMotion.flightCurve.transform(it/100f) }
        assertTrue(points.zipWithNext().all { (a,b) -> a<=b && a>=0f && b<=1f })
        assertTrue(points[10]<.1f && points[90]>.9f)
        assertTrue(arc(hero,center,.5f).center.y < (hero.center.y+center.center.y)/2f)
    }
}
