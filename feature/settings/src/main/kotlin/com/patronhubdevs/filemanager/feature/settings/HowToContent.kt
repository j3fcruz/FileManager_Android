package com.patronhubdevs.filemanager.feature.settings

/** One block on the How to use screen. Plain data so the text can be checked by JVM tests. */
data class HowToSection(val title: String, val intro: String, val points: List<String>)

/**
 * Beginner-friendly help text. Every statement here describes behavior that exists in the app today;
 * keep this file in step with the code when features change (see docs/HELP_CONTENT.md).
 */
object HowToContent {
    val sections: List<HowToSection> = listOf(
        HowToSection(
            "Browsing files and folders",
            "Home shows your storage. Tap a storage card or a category to open it.",
            listOf(
                "Tap a folder to open it. Tap a file to preview it or open it with another app.",
                "Use the back arrow or the Android back gesture to go up one step.",
                "Search is the magnifier on Home and in a folder. It looks for names in that folder and its subfolders.",
                "Recent and Favorites are in the bottom bar (or the side rail on tablets). To star something, select it, then choose More > Add favorite.",
            ),
        ),
        HowToSection(
            "Selecting files",
            "Every row has a checkbox, so you never need to guess.",
            listOf(
                "Tick the checkbox to select one item. Tick more to select several.",
                "Long-press a row to start selecting with that item already ticked. Once you are selecting, a tap toggles an item.",
                "The top bar shows how many are selected. Use Select all, or the X to clear the selection.",
            ),
        ),
        HowToSection(
            "Copy, move, rename and delete",
            "Select items, then use the top bar.",
            listOf(
                "Copy or Move: choose the action, open the destination folder, then tap Paste here.",
                "If a name already exists you can choose Replace, Keep both or Skip.",
                "Rename: select exactly one item, then More > Rename.",
                "Delete moves items to Trash, where you can restore them. More > Delete permanently removes them for good.",
                "In the Images, Videos and Audio category views, Delete removes the file permanently (it does not go to Trash), and Move, Rename and Create ZIP are not offered.",
                "Select a ZIP file and choose More > Extract here, or select items and choose More > Create ZIP.",
                "Tap an APK file to see its details, then tap Install. Android asks you to confirm, and the first time you must allow installs from File Manager in Android settings. Install only apps you trust.",
            ),
        ),
        HowToSection(
            "Full storage access or folder access",
            "Android offers two ways for a file manager to reach your files. The app works with either.",
            listOf(
                "All files access is optional. Turn it on to browse your whole storage directly. You grant it in Android's settings, and you can turn it off there any time.",
                "Folder access works without that permission. You pick a folder and Android remembers it for this app. Open Settings > Storage access to see and remove these.",
                "Android never lets a file manager open other apps' private folders (Android/data and Android/obb on recent versions), even with All files access. The app does not try to get around this.",
            ),
        ),
        HowToSection(
            "Private folder",
            "The private folder stores files in encrypted form inside the app.",
            listOf(
                "Open it from Home. Add a file with the + button.",
                "Opening the private folder does not ask for a separate PIN. To require a PIN (and optionally fingerprint or face) when the app opens, set an App lock in Settings > Security. Save the 10 backup codes shown when you set the PIN: each one resets a forgotten PIN once (Forgot PIN? on the unlock screen).",
                "Private-folder files are kept only inside the app. Uninstalling the app or clearing its data permanently deletes them, so keep a copy of anything you cannot lose.",
            ),
        ),
        HowToSection(
            "SMB network storage",
            "SMB is the file-sharing protocol used by Windows PCs, NAS devices and many routers.",
            listOf(
                "Add a connection in Settings > SMB connections: server address, share name, user name and password. The password is stored encrypted on the device.",
                "In a connection you can browse, create folders, upload a file and download a file to a folder you choose.",
                "Only SMB is supported. SFTP, FTP and cloud services are not available.",
                "Network folders are opened from the Network screen and are separate from your device folders. You need to be on a network that can reach the server.",
            ),
        ),
    )
}
