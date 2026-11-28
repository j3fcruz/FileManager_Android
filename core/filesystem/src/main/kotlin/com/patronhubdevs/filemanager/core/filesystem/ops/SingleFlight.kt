package com.patronhubdevs.filemanager.core.filesystem.ops

import java.util.concurrent.atomic.AtomicBoolean

/** Atomic "one job at a time" guard: exactly one caller wins [tryAcquire] until [release], even when called from several threads. */
class SingleFlight {
    private val busy = AtomicBoolean(false)
    val isActive: Boolean get() = busy.get()
    fun tryAcquire(): Boolean = busy.compareAndSet(false, true)
    fun release() { busy.set(false) }
}
