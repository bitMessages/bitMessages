package com.yet1other.bit

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.database.driver.DatabaseOpening
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.domain.wipe.WipeStep
import com.yet1other.bit.feature.wipe.WipeComponent
import com.yet1other.bit.wipe.DatabaseSwitch
import com.yet1other.bit.wipe.DefaultWipeService
import com.yet1other.bit.wipe.RadioSwitch
import com.yet1other.bit.wipe.StoreCalls
import com.yet1other.bit.wipe.WipeMarker
import com.yet1other.bit.wipe.WipeSteps
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.fail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

/**
 * A wipe resumed at launch that fails again, on both platforms: only C11, no graph, and no way past it but a hold that
 * finishes the wipe (review of the saved-wipe fixes, finding 1).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class UnfinishedWipeLaunchTest {

    private val marker =
        object : WipeMarker {
            var present = true

            override fun exists() = present

            override fun earlierLeft() = false

            override fun write(earlierLeft: Boolean) {
                present = true
            }

            override fun delete() {
                present = false
            }
        }
    private val databases = DatabaseSwitch()
    private val radios = RadioSwitch({ fail("no radio without a graph") }, TestScope())
    private var filesFail = true
    private val steps =
        object : WipeSteps {
            override suspend fun stopRuntime() {
                radios.fence()
                databases.seal()
            }

            override suspend fun eraseKeys() = Unit

            override suspend fun eraseDatabase() = Unit

            override suspend fun eraseFiles() = check(!filesFail) { "a folder that cannot be emptied" }

            override suspend fun clearSystemTraces() = Unit
        }
    private var finished = 0

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.service() =
        DefaultWipeService(marker, steps, backgroundScope, MonotonicClock { testScheduler.currentTime }) { finished++ }

    private suspend fun TestScope.launchWithoutGraph(service: DefaultWipeService): AppStart.WipeUnfinished =
        assertIs(
            AppLauncher(
                    service,
                    radios,
                    databases,
                    StoreCalls(),
                    backgroundScope,
                    open = { fail("the database must not be looked at") },
                    databaseExists = { fail("nothing is closed") },
                    check = { fail("nothing is damaged") },
                    stopApp = { fail("nothing runs") },
                    createGraph = { fail("no graph after a wipe that failed") },
                )
                .answered(),
        )

    @Test
    fun a_resumed_wipe_that_fails_shows_only_C11_until_a_hold_finishes_it() = runTest {
        val service = service()
        val radio = radios.current()
        val start = launchWithoutGraph(service)
        assertSame(radio, radios.current(), "the radio stays fenced")

        val outputs = mutableListOf<WipeComponent.Output>()
        val lifecycle = LifecycleRegistry()
        val wipe = start.wipe(DefaultComponentContext(lifecycle)) { outputs += it }
        lifecycle.resume()
        assertEquals(WipeComponent.State.Failed, wipe.model.value.state)
        wipe.onCloseClicked()
        assertEquals(emptyList(), outputs)

        // Fails once more: the same screen.
        wipe.onHoldStarted()
        service.state.first { it == WipeState.Failed(WipeStep.Files) }
        assertEquals(WipeComponent.State.Failed, wipe.model.value.state)
        assertEquals(false, wipe.model.value.canLeave)
        assertEquals(0, finished)
        assertEquals(true, marker.exists())

        filesFail = false
        wipe.onHoldStarted()
        service.state.first { it == WipeState.Idle }
        assertEquals(1, finished)
        assertEquals(false, marker.exists())
    }

    @Test
    fun a_relaunch_does_not_get_past_the_unfinished_wipe_until_it_finishes() = runTest {
        launchWithoutGraph(service())
        launchWithoutGraph(service())

        filesFail = false
        val fenced = radios.current()
        var checked = 0
        val start =
            AppLauncher(
                    service(),
                    radios,
                    databases,
                    StoreCalls(),
                    backgroundScope,
                    open = {
                        checked++
                        DatabaseOpening.Newer(stored = 8, supported = 7)
                    },
                    databaseExists = { fail("nothing is closed") },
                    check = { fail("nothing is damaged") },
                    stopApp = { fail("nothing runs") },
                    createGraph = { fail("the check said no") },
                )
                .answered()

        assertIs<AppStart.DatabaseNewer>(start)
        assertEquals(1, checked, "the normal start follows")
        assertNotSame(fenced, radios.current(), "with a radio that works")
        assertEquals(0, finished, "a resume needs no restart")
    }
}
