package dev.victorc.sunup.core.sync.backup

import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.backup.BackupError
import dev.victorc.sunup.core.domain.backup.BackupRepository
import dev.victorc.sunup.core.domain.backup.BackupState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** For a build without a Supabase project: there is no backup, and nothing touches the network. */
internal class UnavailableBackupRepository : BackupRepository {
    override val state: StateFlow<BackupState> = MutableStateFlow(BackupState.Off)

    override fun request() = Unit

    override suspend fun backUpNow(): EmptyResult<BackupError> = Result.Error(BackupError.NOT_SIGNED_IN)
}
