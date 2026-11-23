package dev.victorc.sunup.feature.account.presentation

import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.backup.BackupError
import dev.victorc.sunup.core.domain.backup.BackupRepository
import dev.victorc.sunup.core.domain.backup.BackupState
import kotlinx.coroutines.flow.MutableStateFlow

class FakeBackupRepository(initial: BackupState = BackupState.On(lastBackupAt = null)) : BackupRepository {
    override val state = MutableStateFlow(initial)
    var requests = 0
    var backUpNows = 0

    override fun request() {
        requests++
    }

    override suspend fun backUpNow(): EmptyResult<BackupError> {
        backUpNows++
        return Result.Success(Unit)
    }
}
