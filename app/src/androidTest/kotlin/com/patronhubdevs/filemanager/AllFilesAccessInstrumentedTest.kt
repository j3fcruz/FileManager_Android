package com.patronhubdevs.filemanager

import android.content.Context
import android.os.Build
import android.os.Environment
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.patronhubdevs.filemanager.core.filesystem.fullaccess.AllFilesAccess
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs on a device/emulator (`./gradlew :app:connectedDebugAndroidTest`). NOT executed in the authoring sandbox.
 * Toggling the real permission needs the Settings UI, so those steps are in docs/STORAGE_ACCESS_TEST_PLAN.md.
 */
@RunWith(AndroidJUnit4::class)
class AllFilesAccessInstrumentedTest {
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @After fun cleanPrefs() { ctx.getSharedPreferences("phd_storage_access", Context.MODE_PRIVATE).edit().clear().commit() }

    @Test fun reportedStateMatchesTheOperatingSystem() {
        val a = AllFilesAccess(ctx)
        a.refresh()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) assertEquals(Environment.isExternalStorageManager(), a.state.value.granted)
    }

    @Test fun settingsIntentsAlwaysEndWithAppDetails() {
        val intents = AllFilesAccess(ctx).settingsIntents()
        assertTrue(intents.isNotEmpty())
        assertEquals(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intents.last().action)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            assertEquals(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, intents.first().action)
        }
    }

    @Test fun onboardingIsShownOnlyOnceAcrossProcessRestarts() {
        val first = AllFilesAccess(ctx)
        first.refresh()
        val wasGranted = first.state.value.granted
        if (!wasGranted) assertTrue(first.state.value.showOnboarding)
        first.markPromptShown()
        val afterRestart = AllFilesAccess(ctx) // new instance reads the persisted flag, like a new process
        assertFalse(afterRestart.state.value.showOnboarding)
    }

    @Test fun revocationIsDetectedFromPersistedGrant() {
        ctx.getSharedPreferences("phd_storage_access", Context.MODE_PRIVATE).edit().putBoolean("all_files_granted", true).commit()
        val a = AllFilesAccess(ctx)
        val event = a.refresh()
        if (!a.state.value.granted) {
            assertEquals(com.patronhubdevs.filemanager.core.filesystem.fullaccess.AccessEvent.REVOKED, event)
            assertTrue(a.state.value.revokedNotice)
        }
    }
}
