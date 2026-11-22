package dev.victorc.sunup.core.domain.account

/**
 * The address the link in the sign-in email opens: "sunup://login". The phone hands it to the
 * app (Android: MainActivity's intent filter; iOS: the URL scheme in Info.plist), and the app
 * hands it to [AccountRepository.openSignInLink].
 *
 * The same address has to be listed in Supabase under Authentication, URL Configuration,
 * Redirect URLs (docs/SUPABASE.md), and written in those two platform files.
 */
object SignInLink {
    const val SCHEME = "sunup"
    const val HOST = "login"

    fun matches(link: String): Boolean = link.startsWith("$SCHEME://$HOST")
}
