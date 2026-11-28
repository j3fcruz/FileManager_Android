package com.patronhubdevs.filemanager.core.filesystem

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import java.io.File

enum class VolumeKind { INTERNAL, SD_CARD, USB, OTHER }

data class StorageVolumeInfo(
    val label: String,
    val kind: VolumeKind,
    val totalBytes: Long,
    val freeBytes: Long,
    /** Directly readable app-specific directory on this volume, if any. */
    val appDir: FileRef?,
    /** True when full browsing needs the user to grant access via the SAF picker. */
    val needsSafGrant: Boolean,
    val isMounted: Boolean,
    /** Filesystem root of this volume for direct-path browsing; only usable when All files access is granted. */
    val fullRoot: FileRef? = null,
    /** ExternalStorageProvider volume id ("primary" or UUID); matches SAF tree document ids. */
    val safVolumeId: String = "",
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0)
    val usedFraction: Float get() = if (totalBytes > 0) usedBytes.toFloat() / totalBytes else 0f
}

/**
 * Discovers real volumes via StorageManager (no hard-coded paths, no deprecated
 * Environment.getExternalStorageDirectory for access decisions).
 *
 * Scoped storage: apart from app-specific directories, volumes are browsable only after the user
 * grants a tree via SAF. This class reports that honestly through [needsSafGrant].
 */
class StorageVolumes(private val context: Context) {

    fun discover(fullAccess: Boolean = false): List<StorageVolumeInfo> {
        val sm = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
        val appDirs = context.getExternalFilesDirs(null).filterNotNull()
        return sm.storageVolumes.map { vol -> describe(vol, appDirs, fullAccess) }
    }

    private fun describe(vol: StorageVolume, appDirs: List<File>, fullAccess: Boolean): StorageVolumeInfo {
        val state = vol.state
        val mounted = state == Environment.MEDIA_MOUNTED || state == Environment.MEDIA_MOUNTED_READ_ONLY
        // StorageVolume.getDirectory() exists only on API 30+. Below that we stat the volume's
        // app-specific directory, which lives on the same volume and is always readable.
        val dir: File? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) vol.directory else null
        val kind = when {
            vol.isPrimary -> VolumeKind.INTERNAL
            vol.isRemovable && vol.getDescription(context).contains("USB", ignoreCase = true) -> VolumeKind.USB
            vol.isRemovable -> VolumeKind.SD_CARD
            else -> VolumeKind.OTHER
        }
        val statDir = dir ?: appDirs.firstOrNull { vol.uuid != null && it.absolutePath.contains(vol.uuid!!) }
        var total = 0L
        var free = 0L
        if (mounted && statDir != null && statDir.exists()) {
            runCatching {
                val st = StatFs(statDir.path)
                total = st.totalBytes
                free = st.availableBytes
            }
        }
        val appDir = appDirs.firstOrNull { f ->
            if (vol.isPrimary) f.absolutePath.startsWith("/storage/emulated")
            else vol.uuid != null && f.absolutePath.contains(vol.uuid!!)
        }
        val root: File? = dir ?: if (vol.isPrimary) {
            @Suppress("DEPRECATION") Environment.getExternalStorageDirectory()
        } else appDir?.absolutePath?.substringBefore("/Android/data")?.takeIf { it.startsWith("/") }?.let(::File)
        return StorageVolumeInfo(
            label = vol.getDescription(context),
            kind = kind,
            totalBytes = total,
            freeBytes = free,
            appDir = appDir?.let { FileRef.local(it.absolutePath) },
            needsSafGrant = !fullAccess,
            isMounted = mounted,
            fullRoot = root?.takeIf { mounted }?.let { FileRef.local(it.absolutePath) },
            safVolumeId = if (vol.isPrimary) SafTreeIds.PRIMARY else vol.uuid.orEmpty(),
        )
    }

    /** App-private internal storage root (always accessible, never shared). */
    fun privateRoot(): FileRef = FileRef.local(context.filesDir.absolutePath)

    fun internalAppStats(): Pair<Long, Long> {
        val st = StatFs(context.filesDir.path)
        return st.totalBytes to st.availableBytes
    }
}
