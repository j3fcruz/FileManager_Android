package com.patronhubdevs.filemanager.feature.home

/**
 * Decides whether the first-run "How to use" hint is shown on Home. Pure so it is unit-testable.
 *
 * [dismissed] is null until the persisted value has been read: the hint must not flash for users who
 * already dismissed it, so unknown means hidden. It also stays hidden while volumes are loading and
 * while the one-time storage-access onboarding is pending, so two first-run prompts never stack.
 */
object HowToHintPolicy {
    fun shouldShow(dismissed: Boolean?, loadingVolumes: Boolean, showOnboarding: Boolean): Boolean =
        dismissed == false && !loadingVolumes && !showOnboarding
}
