package dev.victorc.sunup.core.sync

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import kotlin.test.Test

class SupabaseConfigTest {

    @Test
    fun blankValuesAreNotConfigured() {
        assertThat(SupabaseSettings("", "").isConfigured).isFalse()
        assertThat(SupabaseSettings("https://x.supabase.co", " ").isConfigured).isFalse()
        assertThat(SupabaseSettings("https://", "sb_publishable_abc").isConfigured).isFalse()
    }

    @Test
    fun httpsUrlAndKeyAreConfigured() {
        assertThat(SupabaseSettings("https://x.supabase.co", "sb_publishable_abc").isConfigured).isTrue()
    }

    @Test
    fun plainHttpIsNotConfigured() {
        assertThat(SupabaseSettings("http://x.supabase.co", "sb_publishable_abc").isConfigured).isFalse()
    }

    @Test
    fun notConfiguredMeansNoClient() {
        assertThat(createSupabase(SupabaseSettings("", ""))).isNull()
    }
}
