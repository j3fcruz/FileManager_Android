package com.patronhubdevs.filemanager.feature.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HowToHintPolicyTest {
    @Test fun shownOnceWhenNotDismissedAndNothingElsePending() {
        assertTrue(HowToHintPolicy.shouldShow(dismissed = false, loadingVolumes = false, showOnboarding = false))
    }

    @Test fun neverShownAfterDismissal() {
        assertFalse(HowToHintPolicy.shouldShow(dismissed = true, loadingVolumes = false, showOnboarding = false))
    }

    @Test fun hiddenUntilStoredValueIsKnown() {
        assertFalse(HowToHintPolicy.shouldShow(dismissed = null, loadingVolumes = false, showOnboarding = false))
    }

    @Test fun hiddenWhileLoadingVolumes() {
        assertFalse(HowToHintPolicy.shouldShow(dismissed = false, loadingVolumes = true, showOnboarding = false))
    }

    @Test fun doesNotStackWithStorageOnboarding() {
        assertFalse(HowToHintPolicy.shouldShow(dismissed = false, loadingVolumes = false, showOnboarding = true))
    }

    @Test fun exhaustiveTruthTable() {
        for (d in listOf(null, false, true)) for (l in listOf(false, true)) for (o in listOf(false, true)) {
            assertTrue("d=$d l=$l o=$o", HowToHintPolicy.shouldShow(d, l, o) == (d == false && !l && !o))
        }
    }
}
