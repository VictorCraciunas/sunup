package dev.victorc.sunup.core.domain.account

enum class UsernameProblem { TOO_SHORT, TOO_LONG, BAD_CHARACTERS, BAD_START_OR_END, DOUBLE_DOT }

/**
 * What a username may look like: 3 to 20 characters, lowercase letters, digits, "." and "_",
 * starting and ending with a letter or digit, no "..". The database checks the same rule
 * (supabase/migrations, `profiles.username`); change both together.
 */
object UsernameRules {
    const val MIN = 3
    const val MAX = 20

    /** What the user typed, as it would be saved: no spaces around it, no "@", lowercase. */
    fun clean(raw: String): String = raw.trim().removePrefix("@").trim().lowercase()

    /** The first thing wrong with an already [clean]ed username, or null when it's fine. */
    fun problem(username: String): UsernameProblem? = when {
        username.length < MIN -> UsernameProblem.TOO_SHORT
        username.length > MAX -> UsernameProblem.TOO_LONG
        !username.all { it.isAllowed() } -> UsernameProblem.BAD_CHARACTERS
        !username.first().isLetterOrDigitAscii() || !username.last().isLetterOrDigitAscii() -> UsernameProblem.BAD_START_OR_END
        ".." in username -> UsernameProblem.DOUBLE_DOT
        else -> null
    }

    private fun Char.isLetterOrDigitAscii() = this in 'a'..'z' || this in '0'..'9'

    private fun Char.isAllowed() = isLetterOrDigitAscii() || this == '.' || this == '_'
}

object EmailRules {
    /** A light check before asking the server: something@something.something, no spaces. */
    fun looksValid(email: String): Boolean {
        val text = email.trim()
        if (text.any { it.isWhitespace() }) return false
        val at = text.indexOf('@')
        if (at <= 0 || at != text.lastIndexOf('@')) return false
        val domain = text.substring(at + 1)
        val dot = domain.lastIndexOf('.')
        return dot > 0 && dot < domain.length - 1
    }
}
