package com.yet1other.bit.wipe

import com.yet1other.bit.database.driver.DatabaseDriverFactory
import com.yet1other.bit.database.driver.DatabaseGate
import kotlin.concurrent.Volatile

/**
 * The database side of the wipe's runtime stop (architecture §6.6 step 1), beside [RadioSwitch]: each graph gets its
 * driver through the current [DatabaseGate]. [seal] cuts the current graph off before its files are deleted, so a
 * pool connection it opens later can never create a new `app.db` with its data (review of PR 13, finding 1). [next]
 * starts a fresh gate for the graph built after a wipe: iOS after its reset, both platforms after a launch resume.
 */
internal class DatabaseSwitch {

    @Volatile
    private var gate = DatabaseGate()

    /** [factory] behind the current gate: what the graph built now gets as its driver factory. */
    fun current(factory: DatabaseDriverFactory): DatabaseDriverFactory = gate.wrap(factory)

    fun seal() = gate.seal()

    /** After [seal]: returns once nothing that passed the gate before it still runs. */
    suspend fun awaitIdle() = gate.awaitIdle()

    /** The current gate is sealed and a new one takes its place. */
    fun next() {
        gate.seal()
        gate = DatabaseGate()
    }
}
