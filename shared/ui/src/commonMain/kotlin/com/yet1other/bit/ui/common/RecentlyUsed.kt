package com.yet1other.bit.ui.common

/**
 * The [limit] values asked for last, so that what takes long to make outlives the screen it was made for. Only from the
 * main thread.
 */
internal class RecentlyUsed<K : Any, V : Any>(private val limit: Int) {
    /** The one asked for last stands at the end. */
    private val values = LinkedHashMap<K, V>()

    fun getOrMake(key: K, make: () -> V): V {
        val value = values.remove(key) ?: make()
        values[key] = value
        if (values.size > limit) values.remove(values.keys.first())
        return value
    }
}
