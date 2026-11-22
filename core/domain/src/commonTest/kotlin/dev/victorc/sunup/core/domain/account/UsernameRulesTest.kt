package dev.victorc.sunup.core.domain.account

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import kotlin.test.Test

class UsernameRulesTest {

    @Test
    fun cleanLowercasesAndDropsAt() {
        assertThat(UsernameRules.clean(" @Alex.Sun ")).isEqualTo("alex.sun")
        assertThat(UsernameRules.clean("MIA")).isEqualTo("mia")
        assertThat(UsernameRules.clean("@@a")).isEqualTo("@a")
    }

    @Test
    fun acceptsValid() {
        assertThat(UsernameRules.problem("alex.sunrise")).isNull()
        assertThat(UsernameRules.problem("a_1")).isNull()
        assertThat(UsernameRules.problem("abc")).isNull()
        assertThat(UsernameRules.problem("a".repeat(20))).isNull()
        assertThat(UsernameRules.problem("a.b")).isNull()
        assertThat(UsernameRules.problem("a__b")).isNull()
    }

    @Test
    fun tooShort() {
        assertThat(UsernameRules.problem("ab")).isEqualTo(UsernameProblem.TOO_SHORT)
        assertThat(UsernameRules.problem("")).isEqualTo(UsernameProblem.TOO_SHORT)
    }

    @Test
    fun tooLong() {
        assertThat(UsernameRules.problem("a".repeat(21))).isEqualTo(UsernameProblem.TOO_LONG)
    }

    @Test
    fun badCharacters() {
        assertThat(UsernameRules.problem("alex!")).isEqualTo(UsernameProblem.BAD_CHARACTERS)
        assertThat(UsernameRules.problem("al ex")).isEqualTo(UsernameProblem.BAD_CHARACTERS)
        assertThat(UsernameRules.problem("Alex")).isEqualTo(UsernameProblem.BAD_CHARACTERS)
        assertThat(UsernameRules.problem("älex")).isEqualTo(UsernameProblem.BAD_CHARACTERS)
    }

    @Test
    fun badStartOrEnd() {
        assertThat(UsernameRules.problem(".alex")).isEqualTo(UsernameProblem.BAD_START_OR_END)
        assertThat(UsernameRules.problem("alex_")).isEqualTo(UsernameProblem.BAD_START_OR_END)
        assertThat(UsernameRules.problem("ab.")).isEqualTo(UsernameProblem.BAD_START_OR_END)
    }

    @Test
    fun doubleDot() {
        assertThat(UsernameRules.problem("al..ex")).isEqualTo(UsernameProblem.DOUBLE_DOT)
        assertThat(UsernameRules.problem("a.l.e.x")).isNull()
    }

    @Test
    fun emailLooksValid() {
        assertThat(EmailRules.looksValid("you@example.com")).isTrue()
        assertThat(EmailRules.looksValid(" you@example.com ")).isTrue()
        assertThat(EmailRules.looksValid("You@Example.COM")).isTrue()
        assertThat(EmailRules.looksValid("you@example")).isFalse()
        assertThat(EmailRules.looksValid("you example@x.com")).isFalse()
        assertThat(EmailRules.looksValid("@x.com")).isFalse()
        assertThat(EmailRules.looksValid("you@@x.com")).isFalse()
        assertThat(EmailRules.looksValid("you@x.")).isFalse()
        assertThat(EmailRules.looksValid("")).isFalse()
    }
}
