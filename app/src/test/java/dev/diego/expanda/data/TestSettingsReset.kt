package dev.diego.expanda.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout

/**
 * DataStore instances are process-wide, so a linked folder or a finished legacy migration saved
 * by one Robolectric test leaks into the next. Contract tests start from fresh settings.
 */
internal suspend fun SettingsRepository.resetLinkedFolderForTest() {
    clearAllForTest()
    withTimeout(5_000) {
        settings.first { it.espansoFolderUri == null && !it.legacyMigrationCompleted }
    }
}
