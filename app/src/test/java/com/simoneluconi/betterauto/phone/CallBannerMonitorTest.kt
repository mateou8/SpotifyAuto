package com.simoneluconi.betterauto.phone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CallBannerMonitorTest {

    @Test
    fun formatsCallDurationSecondsMinutesAndHours() {
        assertEquals("00:00", CallBannerMonitor.formatCallDuration(0L))
        assertEquals("00:09", CallBannerMonitor.formatCallDuration(9_400L))
        assertEquals("01:23", CallBannerMonitor.formatCallDuration(83_000L))
        assertEquals("1:02:05", CallBannerMonitor.formatCallDuration(3_725_000L))
    }

    @Test
    fun extractsInitialsCleanly() {
        assertEquals("JK", CallBannerMonitor.initialsFor("Jan Kowalski"))
        assertEquals("MA", CallBannerMonitor.initialsFor("Marek"))
        assertEquals("?", CallBannerMonitor.initialsFor("   "))
    }

    @Test
    fun classifiesCallStyleIncomingAndOngoing() {
        assertEquals(
            CallBannerPhase.RINGING,
            CallBannerMonitor.classifyCallPhase(
                isCallStyle = true,
                isCallCategory = true,
                isKnownVoip = true,
                isOngoing = true,
                hasFullScreen = true,
                usesChronometer = false,
                callType = 1,
                hasAnswerIntent = true,
                actionTitles = listOf("Answer", "Decline"),
                title = "Anna",
                text = "Incoming voice call",
            ),
        )
        assertEquals(
            CallBannerPhase.ACTIVE,
            CallBannerMonitor.classifyCallPhase(
                isCallStyle = true,
                isCallCategory = true,
                isKnownVoip = true,
                isOngoing = true,
                hasFullScreen = false,
                usesChronometer = true,
                callType = 2,
                hasAnswerIntent = false,
                actionTitles = listOf("Hang up"),
                title = "Anna",
                text = "Ongoing call",
            ),
        )
    }

    @Test
    fun classifiesMessengerOngoingWithoutCallStyleAndIgnoresMissedCall() {
        assertEquals(
            CallBannerPhase.ACTIVE,
            CallBannerMonitor.classifyCallPhase(
                isCallStyle = false,
                isCallCategory = false,
                isKnownVoip = true,
                isOngoing = true,
                hasFullScreen = false,
                usesChronometer = true,
                callType = -1,
                hasAnswerIntent = false,
                actionTitles = listOf("Wycisz", "Rozłącz"),
                title = "Kuba",
                text = "Połączenie głosowe",
            ),
        )
        assertNull(
            CallBannerMonitor.classifyCallPhase(
                isCallStyle = false,
                isCallCategory = true,
                isKnownVoip = true,
                isOngoing = false,
                hasFullScreen = false,
                usesChronometer = false,
                callType = -1,
                hasAnswerIntent = false,
                actionTitles = emptyList(),
                title = "Kuba",
                text = "Nieodebrane połączenie",
            ),
        )
    }

    @Test
    fun keepsRingingCallsInRingingPhaseBeforePickupEvenWhenOngoing() {
        // Incoming call with FLAG_ONGOING_EVENT=true and fullScreenIntent=true (no chronometer yet) MUST stay RINGING
        assertEquals(
            CallBannerPhase.RINGING,
            CallBannerMonitor.classifyCallPhase(
                isCallStyle = true,
                isCallCategory = true,
                isKnownVoip = true,
                isOngoing = true,
                hasFullScreen = true,
                usesChronometer = false,
                callType = -1,
                hasAnswerIntent = false,
                actionTitles = emptyList(),
                title = "Marek",
                text = "Połączenie przychodzące",
            ),
        )
        // Outgoing dialing call saying "Dzwonienie..." before pickup MUST stay RINGING (no timer yet)
        assertEquals(
            CallBannerPhase.RINGING,
            CallBannerMonitor.classifyCallPhase(
                isCallStyle = true,
                isCallCategory = true,
                isKnownVoip = false,
                isOngoing = true,
                hasFullScreen = false,
                usesChronometer = false,
                callType = 2,
                hasAnswerIntent = false,
                actionTitles = listOf("Rozłącz"),
                title = "Marek",
                text = "Dzwonienie…",
            ),
        )
        // Picked up Messenger call that keeps fullScreenIntent and has no chronometer MUST become ACTIVE via MODE_IN_COMMUNICATION
        assertEquals(
            CallBannerPhase.ACTIVE,
            CallBannerMonitor.classifyCallPhase(
                isCallStyle = false,
                isCallCategory = true,
                isKnownVoip = true,
                isOngoing = true,
                hasFullScreen = true,
                usesChronometer = false,
                callType = -1,
                hasAnswerIntent = false,
                audioMode = 3, // AudioManager.MODE_IN_COMMUNICATION
                actionTitles = listOf("Rozłącz"),
                title = "Marek",
                text = "Połączenie głosowe",
            ),
        )
    }
}
