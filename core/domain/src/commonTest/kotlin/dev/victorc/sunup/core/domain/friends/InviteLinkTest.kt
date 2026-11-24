package dev.victorc.sunup.core.domain.friends

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import kotlin.test.Test

class InviteLinkTest {

    @Test
    fun aCodeBecomesALink() {
        assertThat(InviteLink.linkFor("SUN-4K7Q9M")).isEqualTo("sunup://invite/SUN-4K7Q9M")
    }

    @Test
    fun aLinkGivesItsCodeBack() {
        assertThat(InviteLink.codeIn("sunup://invite/SUN-4K7Q9M")).isEqualTo("SUN-4K7Q9M")
        assertThat(InviteLink.codeIn("sunup://invite/sun-4k7q9m")).isEqualTo("SUN-4K7Q9M")
    }

    @Test
    fun otherLinksAreNotInvites() {
        assertThat(InviteLink.codeIn("sunup://login#access_token=x")).isNull()
        assertThat(InviteLink.codeIn("https://x.com/invite/SUN-4K7Q9M")).isNull()
        assertThat(InviteLink.codeIn("sunup://invite/")).isNull()
    }

    @Test
    fun aTypedCodeIsCleaned() {
        assertThat(InviteLink.cleanCode(" sun 4k7q9m ")).isEqualTo("SUN-4K7Q9M")
        assertThat(InviteLink.cleanCode("sun-4k7q9m")).isEqualTo("SUN-4K7Q9M")
        assertThat(InviteLink.cleanCode("4K7Q9M")).isEqualTo("SUN-4K7Q9M")
    }

    @Test
    fun somethingThatCantBeACodeIsNot() {
        assertThat(InviteLink.cleanCode("SUN-4K7Q9")).isNull()
        // O, 0, I and 1 are never in a code: they look alike.
        assertThat(InviteLink.cleanCode("SUN-4K7Q9O")).isNull()
        assertThat(InviteLink.cleanCode("alex.sunrise")).isNull()
        assertThat(InviteLink.cleanCode("")).isNull()
    }

    @Test
    fun aCodeInTheSearchNeedsItsDash() {
        assertThat(InviteLink.typedCode("sun-4k7q9m")).isEqualTo("SUN-4K7Q9M")
        assertThat(InviteLink.typedCode(" SUN 4K7Q9M ")).isEqualTo("SUN-4K7Q9M")
        // A username that happens to look like a code stays a search.
        assertThat(InviteLink.typedCode("sunbeam234")).isNull()
        assertThat(InviteLink.typedCode("4k7q9m")).isNull()
        assertThat(InviteLink.typedCode("sun")).isNull()
    }

    @Test
    fun theShareMessage() {
        assertThat(InviteLink.shareText("SUN-4K7Q9M"))
            .isEqualTo("Wake up with me on Sunup! Code SUN-4K7Q9M · sunup://invite/SUN-4K7Q9M")
    }
}
