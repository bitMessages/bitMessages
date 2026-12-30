package com.yet1other.bit.database.setting

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOneOrNull
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** The `setting` table: one text value per key (architecture §6.1). */
interface SettingDao {
    fun value(key: String): Flow<String?>

    suspend fun put(key: String, value: String)
}

@Inject
internal class DefaultSettingDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : SettingDao {
    override fun value(key: String): Flow<String?> =
        database.settingQueries.valueOf(key).asFlow().mapToOneOrNull(dispatchers.io)

    override suspend fun put(key: String, value: String) =
        withContext(dispatchers.io) {
            database.settingQueries.put(key, value)
            Unit
        }
}
