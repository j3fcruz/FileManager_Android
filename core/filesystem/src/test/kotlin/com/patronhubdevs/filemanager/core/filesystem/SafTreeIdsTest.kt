package com.patronhubdevs.filemanager.core.filesystem

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafTreeIdsTest {
    @Test fun `volume root detection`() {
        assertTrue(SafTreeIds.isVolumeRoot("A1B2-C3D4:"))
        assertTrue(SafTreeIds.isVolumeRoot("primary:"))
        assertFalse(SafTreeIds.isVolumeRoot("primary:DCIM"))
        assertFalse(SafTreeIds.isVolumeRoot("no-colon"))
    }
    @Test fun `volume matching never confuses volumes`() {
        assertEquals("A1B2-C3D4", SafTreeIds.volumeOf("A1B2-C3D4:Music/Rock"))
        assertTrue(SafTreeIds.isOnVolume("primary:Documents", SafTreeIds.PRIMARY))
        assertFalse(SafTreeIds.isOnVolume("A1B2-C3D4:", SafTreeIds.PRIMARY))
        assertFalse(SafTreeIds.isOnVolume("primary:A1B2-C3D4:x", "A1B2-C3D4"))
    }
    @Test fun `root hint id`() = assertEquals("A1B2-C3D4:", SafTreeIds.rootDocId("A1B2-C3D4"))
}
