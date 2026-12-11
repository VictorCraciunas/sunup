package dev.victorc.sunup.core.sync.backup

import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.backup.BackupError
import dev.victorc.sunup.core.domain.backup.BackupSummary
import dev.victorc.sunup.core.domain.backup.RestoreRepository
import dev.victorc.sunup.core.domain.wakeup.WakeAlarm

/** For a build without a Supabase project: there is nothing to restore. */
internal class UnavailableRestoreRepository : RestoreRepository {
    override suspend fun find(): Result<BackupSummary?, BackupError> = Result.Error(BackupError.NOT_SIGNED_IN)

    override suspend fun thisPhone(): Result<BackupSummary, BackupError> = Result.Error(BackupError.NOT_SIGNED_IN)

    override suspend fun restore(
        rebuildMap: suspend (packId: String) -> Unit,
        replace: Boolean,
    ): Result<List<WakeAlarm>, BackupError> = Result.Error(BackupError.NOT_SIGNED_IN)

    override suspend fun adopt(sendAll: Boolean) = Unit

    override suspend fun forget(): EmptyResult<BackupError> = Result.Error(BackupError.NOT_SIGNED_IN)
}
