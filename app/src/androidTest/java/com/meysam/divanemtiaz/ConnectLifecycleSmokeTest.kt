package com.meysam.divanemtiaz

import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConnectLifecycleSmokeTest {
    private class Room(host: MainActivity) : ConnectGameScreen(host) {
        var closed = 0
        public override var ongoingRoom = false
        override fun build() = View(host)
        override fun onHide() { closed++ }
    }

    @Test fun roomSurvivesBackgroundAndClosesOnNavigationOrDestruction() {
        val previousTransport = Api.transport
        Api.transport = { _, _, _, _ -> JSONObject().put("ok", true).put("data", JSONObject()) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var room: Room
                scenario.onActivity { host ->
                    room = Room(host)
                    host.push(room)
                    assertSame(room, host.current)
                }

                scenario.moveToState(Lifecycle.State.CREATED)
                scenario.moveToState(Lifecycle.State.RESUMED)
                scenario.onActivity { host ->
                    assertSame(room, host.current)
                    assertEquals(0, room.closed)
                    room.ongoingRoom = true
                    host.onBackPressedCompat()
                    assertTrue(host.kit.hasOpenDialogs())
                    host.kit.dismissDialogs()
                    assertSame(room, host.current)
                    assertEquals(0, room.closed)
                    room.ongoingRoom = false
                    assertFalse(room.onBack())
                    host.onBackPressedCompat()
                    assertEquals(1, room.closed)
                    room = Room(host)
                    host.push(room)
                }

                scenario.moveToState(Lifecycle.State.DESTROYED)
                assertEquals(1, room.closed)
            }
        } finally {
            Api.transport = previousTransport
        }
    }
}
