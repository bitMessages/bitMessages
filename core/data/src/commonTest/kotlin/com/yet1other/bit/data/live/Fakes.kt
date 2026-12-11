package com.yet1other.bit.data.live

import com.yet1other.bit.database.LiveEntries
import com.yet1other.bit.database.live.LiveDao
import com.yet1other.bit.database.live.NewLiveEntry
import com.yet1other.bit.database.setting.SettingDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** The Live rows in memory, in the order of Live.sq (sort key, then id). */
internal class FakeLiveDao : LiveDao {
    val rows = MutableStateFlow(emptyList<LiveEntries>())

    /** Seen ids (hex) and when; outlives the rows, as live_seen does. */
    val seen = HashMap<String, Long>()

    override fun entries(): Flow<List<LiveEntries>> = rows

    override suspend fun insert(entry: NewLiveEntry, seenAtMs: Long): Boolean {
        if (entry.messageId.toHexKey() in seen) return false
        if (rows.value.any { it.message_id.contentEquals(entry.messageId) }) return false
        seen[entry.messageId.toHexKey()] = seenAtMs
        val row = LiveEntries(entry.messageId, entry.sender, entry.senderName, entry.kind, entry.body, entry.replyTo, entry.atMs)
        rows.value = (rows.value + row).sortedWith(compareBy<LiveEntries> { it.sort_key }.thenBy { it.message_id.toHexKey() })
        return true
    }

    override suspend fun forgetSeenBefore(cutMs: Long) {
        seen.values.removeAll { it < cutMs }
    }

    override suspend fun deleteBefore(cutMs: Long) {
        rows.value = rows.value.filter { it.sort_key >= cutMs }
    }

    override suspend fun deleteAll() {
        rows.value = emptyList()
    }

    private fun ByteArray.toHexKey() = joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
}

internal class FakeSettingDao : SettingDao {
    private val values = MutableStateFlow(emptyMap<String, String>())

    override fun value(key: String): Flow<String?> = values.map { it[key] }

    override suspend fun put(key: String, value: String) {
        values.value += key to value
    }
}
