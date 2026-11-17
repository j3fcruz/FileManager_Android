package com.patronhubdevs.filemanager.core.filesystem

/**
 * Pure helpers for ExternalStorageProvider document IDs ("<volumeId>:<relative/path>").
 * Kept free of Android types so the matching rules are unit-testable on the JVM.
 *
 * Volume IDs: "primary" for internal shared storage, the volume UUID (e.g. "A1B2-C3D4") for SD/USB.
 */
object SafTreeIds {
    const val PRIMARY = "primary"

    fun volumeOf(docId: String): String = docId.substringBefore(':')

    /** True when the grant covers a whole volume ("A1B2-C3D4:"), not just a sub-folder. */
    fun isVolumeRoot(docId: String): Boolean = docId.contains(':') && docId.substringAfter(':').isEmpty()

    /** True when [docId] lives on [volumeId] (whole volume or any folder below it). */
    fun isOnVolume(docId: String, volumeId: String): Boolean = volumeOf(docId) == volumeId

    /** Document ID of a volume's root, used as the picker's initial-location hint. */
    fun rootDocId(volumeId: String): String = "$volumeId:"
}
