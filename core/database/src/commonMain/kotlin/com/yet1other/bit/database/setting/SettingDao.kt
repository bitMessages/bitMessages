package com.yet1other.bit.database.setting

import kotlinx.coroutines.flow.Flow

/** The `setting` table: one text value per key (architecture §6.1). */
interface SettingDao {
    fun value(key: String): Flow<String?>

    suspend fun put(key: String, value: String)
}
