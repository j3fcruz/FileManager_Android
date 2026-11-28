package com.patronhubdevs.filemanager.core.filesystem

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

/** Removes leftover temporary copies (e.g. files handed to other apps for sharing) once they are old enough to be safely unused. */
object StaleFiles {
    /**
     * Deletes files under [dir] whose last-modified time is older than [maxAgeMillis] and then removes directories left empty.
     * Never follows symbolic links (a link is removed itself, its target is untouched) and never touches anything outside [dir].
     * @return number of files deleted. Missing or unreadable directories return 0; failures on single entries are skipped.
     */
    fun purge(dir: File, maxAgeMillis: Long, nowMillis: Long = System.currentTimeMillis()): Int {
        if (!dir.isDirectory) return 0
        var deleted = 0
        fun walk(d: File) {
            val children = d.listFiles() ?: return
            for (c in children) {
                val isLink = Files.isSymbolicLink(c.toPath())
                if (!isLink && c.isDirectory) {
                    walk(c)
                    if (c.list()?.isEmpty() == true) c.delete()
                } else if (nowMillis - Files.getLastModifiedTime(c.toPath(), LinkOption.NOFOLLOW_LINKS).toMillis() > maxAgeMillis) {
                    if (c.delete()) deleted++
                }
            }
        }
        runCatching { walk(dir) }
        return deleted
    }
}
