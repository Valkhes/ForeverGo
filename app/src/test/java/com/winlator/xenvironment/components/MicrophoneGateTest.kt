package com.winlator.xenvironment.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MicrophoneGateTest {
    private val gate = MicrophoneComponent.Gate()
    private var released = 0

    @Test fun endOfDictationKeepsTheMicrophoneClosedInTheBackground() {
        gate.startDictation { released++ }
        assertFalse(gate.claim(false))
        gate.endDictation()
        assertFalse(gate.claim(false))
        assertTrue(gate.claim(true))

        gate.setSuspended(true)
        gate.startDictation { released++ }
        gate.endDictation()
        assertFalse(gate.claim(true))
        gate.setSuspended(false)
        assertTrue(gate.claim(true))
    }

    @Test fun comingBackKeepsTheMicrophoneClosedDuringDictation() {
        gate.setSuspended(true)
        gate.startDictation { released++ }
        gate.setSuspended(false)
        assertFalse(gate.claim(true))
        gate.endDictation()
        assertTrue(gate.claim(true))
    }

    @Test fun dictationWaitsForTheRecorderToClose() {
        assertTrue(gate.claim(true))
        gate.startDictation { released++ }
        assertEquals(0, released)
        assertFalse(gate.claim(true))
        gate.released()
        assertEquals(1, released)
        gate.released()
        assertEquals(1, released)
    }

    @Test fun dictationStartsAtOnceWhenTheRecorderIsClosed() {
        gate.startDictation { released++ }
        assertEquals(1, released)
    }

    @Test fun dictationThatEndedWhileWaitingIsNotStarted() {
        assertTrue(gate.claim(true))
        gate.startDictation { released++ }
        gate.endDictation()
        gate.released()
        assertEquals(0, released)
    }
}
