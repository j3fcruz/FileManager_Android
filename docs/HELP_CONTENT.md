# Help content maintenance
`feature/settings/.../HowToContent.kt` is the only source of the How to use text. Rules:
1. Describe only behavior that exists in the code today. When a feature changes, update the text in the same commit.
2. No security superlatives and no promises about unsupported protocols (SFTP/FTP/cloud are mentioned only as "not available"; `HowToContentTest` enforces this).
3. Known accuracy notes: the private folder has no PIN of its own (App lock gates opening the app); category views delete permanently.
4. The support link is `AppAbout.PRODUCT_WEBSITE`, validated by `AboutLinks.isSafeHttps` and opened in the external browser only (no WebView).
