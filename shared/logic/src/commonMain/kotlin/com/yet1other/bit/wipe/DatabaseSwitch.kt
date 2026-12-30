package com.yet1other.bit.wipe

import com.yet1other.bit.database.driver.DatabaseDriverFactory
import com.yet1other.bit.database.driver.DatabaseGate
import com.yet1other.bit.database.health.DatabaseCheck
import com.yet1other.bit.database.health.DatabaseHealth
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first

/**
 * The database side of the wipe's runtime stop (architecture §6.6 step 1), beside [RadioSwitch]: each graph gets its
 * driver through the current [DatabaseGate]. [seal] cuts the current graph off before its files are deleted, so a pool
 * connection it opens later can never create a new `app.db` with its data (review of PR 13, finding 1). [next] starts a
 * fresh gate for the graph built after a wipe: iOS after its reset, both platforms after a launch resume.
 *
 * Beside the gate is the [DatabaseHealth] of the same database (ADR-006): it finds a damaged file while the app runs. A
 * seal ends it, with a check that is running, and waits for neither, so it never holds up a wipe.
 */
internal class DatabaseSwitch(private val dispatcher: CoroutineDispatcher = Dispatchers.Default) {

    private inner class Opening {
        val gate = DatabaseGate()
        val checks = CoroutineScope(SupervisorJob() + dispatcher)

        /** Null until a graph gets the database. */
        @Volatile var health: DatabaseHealth? = null

        fun seal() {
            gate.seal()
            checks.cancel()
        }
    }

    @Volatile private var opening = Opening()

    /**
     * [factory] behind the current gate: what the graph built now gets as its driver factory. [check] reads the same
     * file when a statement meets a damaged page.
     */
    fun current(factory: DatabaseDriverFactory, check: DatabaseCheck): DatabaseDriverFactory = opening.run {
        gate.wrap(factory, DatabaseHealth(checks, check).also { health = it })
    }

    /**
     * Returns when the database of the graph that was built last is found damaged for good. Never after a [seal] that
     * came first.
     */
    suspend fun awaitDamage() {
        val health = opening.health ?: awaitCancellation()
        health.isDamaged.first { it }
    }

    fun seal() = opening.seal()

    /** After [seal]: returns once nothing that passed the gate before it still runs. */
    suspend fun awaitIdle() = opening.gate.awaitIdle()

    /** The current gate is sealed and a new one takes its place. */
    fun next() {
        opening.seal()
        opening = Opening()
    }
}
