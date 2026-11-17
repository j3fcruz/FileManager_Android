package com.patronhubdevs.filemanager.core.common

import java.util.Base64

/**
 * Route arguments (paths, content URIs) can contain '/', '%', '?' etc. URL-safe Base64 survives
 * any number of encode/decode passes by the navigation library, unlike percent-encoding.
 */
object NavArg {
    fun encode(value: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(Charsets.UTF_8))

    fun decode(value: String): String =
        String(Base64.getUrlDecoder().decode(value), Charsets.UTF_8)
}
