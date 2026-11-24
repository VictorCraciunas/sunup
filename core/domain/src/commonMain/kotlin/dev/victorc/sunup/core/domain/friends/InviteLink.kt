package dev.victorc.sunup.core.domain.friends

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Invite codes and links. A code is "SUN-" and 6 characters without the look-alikes O, 0, I
 * and 1 (made by the server). Until Sunup has a domain the link is "sunup://invite/SUN-4K7Q9M",
 * which opens the app when it is installed (Android: MainActivity's intent filter; iOS: the
 * URL scheme), so the message always carries the code too.
 */
object InviteLink {
    const val SCHEME = "sunup"
    const val HOST = "invite"

    private const val PREFIX = "SUN-"
    private const val ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val LENGTH = 6

    fun linkFor(code: String): String = "$SCHEME://$HOST/$code"

    /** The code in an invite link, cleaned; null when [link] isn't one. */
    fun codeIn(link: String): String? {
        val start = "$SCHEME://$HOST/"
        if (!link.startsWith(start, ignoreCase = true)) return null
        return cleanCode(link.substring(start.length).substringBefore('?').substringBefore('#'))
    }

    /** "sun 4k7q9m", "SUN-4K7Q9M" or "4k7q9m" → "SUN-4K7Q9M"; null when it can't be a code. */
    fun cleanCode(typed: String): String? {
        val letters = typed.uppercase().filter { it.isLetterOrDigit() }
        val body = if (letters.length == LENGTH + 3 && letters.startsWith("SUN")) letters.drop(3) else letters
        if (body.length != LENGTH || body.any { it !in ALPHABET }) return null
        return PREFIX + body
    }

    /**
     * A code typed where a username could be (Add a friend's search): only with "SUN" and a dash
     * or a space in front, which no username has, so "sunbeam23" stays a search.
     */
    fun typedCode(typed: String): String? {
        val trimmed = typed.trim()
        if (trimmed.length < 4 || !trimmed.startsWith("SUN", ignoreCase = true)) return null
        if (trimmed[3] != '-' && !trimmed[3].isWhitespace()) return null
        return cleanCode(trimmed)
    }

    fun shareText(code: String): String = "Wake up with me on Sunup! Code $code · ${linkFor(code)}"
}

/**
 * An invite link that opened the app, waiting for the screens to show it. Set by the platform's
 * link handling, watched by App.kt.
 */
object PendingInvite {
    private val _code = MutableStateFlow<String?>(null)
    val code: StateFlow<String?> = _code.asStateFlow()

    fun open(code: String) {
        _code.value = code
    }

    fun handled() {
        _code.value = null
    }
}
