package com.yet1other.bit

import com.yet1other.bit.database.driver.DatabaseVersionCheck
import com.yet1other.bit.di.AppGraph
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.fail

/**
 * The launch gate of package A. Everything that can reach the database, the identity, Bluetooth or
 * MeshServiceController hangs off the graph, so a launch without a graph starts none of them.
 */
class AppStartTest {

    @Test
    fun aNewerDatabaseCreatesNoGraph() {
        val start = startApp(DatabaseVersionCheck.NewerThanApp(stored = 8, supported = 7)) {
            fail("the graph must not be created over a newer database")
        }

        assertEquals(AppStart.DatabaseNewer, start)
    }

    @Test
    fun anOpenableDatabaseCreatesTheGraphOnce() {
        val graph = unusedGraph()
        var created = 0

        val start = startApp(DatabaseVersionCheck.CanOpen) { created++; graph }

        assertSame(graph, assertIs<AppStart.Ready>(start).graph)
        assertEquals(1, created)
    }

    /** A stand-in nobody calls: the gate only hands it on. */
    private fun unusedGraph(): AppGraph = java.lang.reflect.Proxy.newProxyInstance(
        AppGraph::class.java.classLoader,
        arrayOf(AppGraph::class.java),
    ) { _, method, _ -> fail("the gate must not use the graph (${method.name})") } as AppGraph
}
