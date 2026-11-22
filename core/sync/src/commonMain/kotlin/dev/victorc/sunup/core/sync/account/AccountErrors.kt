package dev.victorc.sunup.core.sync.account

import dev.victorc.sunup.core.domain.account.AccountError
import dev.victorc.sunup.core.domain.account.AccountState
import io.github.jan.supabase.auth.exception.AuthRestException
import io.github.jan.supabase.auth.exception.TokenExpiredException
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.exception.PostgrestRestException

/**
 * Turns what Supabase Auth (signing in) or an Edge Function answered into something the
 * screens can explain.
 *
 * @param code Supabase Auth's error code, e.g. "otp_expired"
 * @param noInternet the request never got an answer
 */
internal fun accountErrorFor(code: String?, httpStatus: Int?, noInternet: Boolean): AccountError = when {
    noInternet -> AccountError.NO_INTERNET
    // Supabase answers "otp_expired" for a wrong code too; the screen's text covers both.
    code == "otp_expired" -> AccountError.CODE_EXPIRED
    code == "over_email_send_rate_limit" || code == "over_request_rate_limit" || httpStatus == 429 -> AccountError.TOO_MANY_TRIES
    code == "email_address_invalid" || code == "validation_failed" -> AccountError.INVALID_EMAIL
    code == "email_address_not_authorized" -> AccountError.EMAIL_NOT_ALLOWED
    code == "invalid_credentials" || httpStatus == 403 -> AccountError.WRONG_CODE
    httpStatus == 401 -> AccountError.NOT_SIGNED_IN
    else -> AccountError.UNKNOWN
}

/**
 * The same for the database (the `profiles` table). A refusal here (403: a missing grant or a
 * Row Level Security rule) has nothing to do with sign-in codes, so it isn't "wrong code".
 *
 * @param code Postgres' error code, e.g. "23505"
 */
internal fun databaseErrorFor(code: String?, httpStatus: Int?): AccountError = when {
    // Unique violation. The only unique column people choose is the username.
    code == "23505" -> AccountError.USERNAME_TAKEN
    httpStatus == 429 -> AccountError.TOO_MANY_TRIES
    httpStatus == 401 -> AccountError.NOT_SIGNED_IN
    else -> AccountError.UNKNOWN
}

internal fun Throwable.toAccountError(): AccountError = when (this) {
    is AuthRestException -> accountErrorFor(errorCode?.value ?: error, statusCode, noInternet = false)
    is PostgrestRestException -> databaseErrorFor(code, statusCode)
    is RestException -> accountErrorFor(error, statusCode, noInternet = false)
    is HttpRequestException -> AccountError.NO_INTERNET
    // The session ran out and renewing it failed: in practice, no internet.
    is TokenExpiredException -> AccountError.NO_INTERNET
    // Ktor's own timeout; matched by name so this module needn't depend on Ktor's API.
    else -> if (this::class.simpleName == "HttpRequestTimeoutException") AccountError.NO_INTERNET else AccountError.UNKNOWN
}

/**
 * Why a sign-in link can't be used, read from the link itself: an expired or already used link
 * comes back with "error_code=otp_expired" instead of a session. Null when it carries no error.
 */
internal fun linkError(link: String): AccountError? {
    val parameters = linkParameters(link)
    val code = parameters["error_code"] ?: parameters["error"] ?: return null
    return if (code == "otp_expired") AccountError.CODE_EXPIRED else AccountError.UNKNOWN
}

/** The "key=value" pairs after the "?" and after the "#" of [link]. */
internal fun linkParameters(link: String): Map<String, String> {
    val query = link.substringAfter('?', "").substringBefore('#')
    val fragment = link.substringAfter('#', "")
    return (query.split('&') + fragment.split('&'))
        .filter { it.contains('=') }
        .associate { it.substringBefore('=') to it.substringAfter('=') }
}

/** What the account looks like for a signed-in user and the profile row found for them, if any. */
internal fun accountState(userId: String?, email: String?, row: ProfileRow?): AccountState = when {
    userId == null -> AccountState.SignedOut
    row == null -> AccountState.NeedsProfile(userId = userId, email = email.orEmpty())
    else -> AccountState.SignedIn(profile = row.toProfile(), email = email.orEmpty())
}
