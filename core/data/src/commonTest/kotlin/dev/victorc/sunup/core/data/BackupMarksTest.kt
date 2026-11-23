package dev.victorc.sunup.core.data

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotEqualTo
import kotlin.test.Test

class BackupMarksTest {

    @Test
    fun eachPersonHasTheirOwnKey() {
        // Someone else signing in on this phone starts their own backup from the beginning.
        assertThat(backupMarkKey("u1")).isEqualTo("backup_mark_u1")
        assertThat(backupMarkKey("u1")).isNotEqualTo(backupMarkKey("u2"))
    }
}
