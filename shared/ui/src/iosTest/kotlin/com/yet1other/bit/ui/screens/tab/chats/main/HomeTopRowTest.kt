package com.yet1other.bit.ui.screens.tab.chats.main

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Bluetooth
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.NetworkChip
import com.yet1other.bit.feature.tab.chats.main.PreviewChatsComponent
import com.yet1other.bit.feature.tab.main.search.PreviewSearchComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.home_chip_bluetooth_not_allowed
import com.yet1other.bit.resources.home_chip_bluetooth_off
import com.yet1other.bit.resources.home_chip_in_area
import com.yet1other.bit.resources.home_chip_location_off
import com.yet1other.bit.resources.home_chip_no_peers
import com.yet1other.bit.resources.home_title_label
import com.yet1other.bit.ui.screens.tab.main.search.LocalSearchInTopRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString

/** The network chip never takes the title's room. */
@OptIn(ExperimentalTestApi::class)
class HomeTopRowTest {

    private val chips =
        listOf(0, 12, 128).map { NetworkChip(Bluetooth.On, inArea = it) } +
            listOf(Bluetooth.Off, Bluetooth.NotAllowed, Bluetooth.LocationOff).map { NetworkChip(it, inArea = null) }

    private fun ComposeUiTest.show(chip: NetworkChip, fontScale: Float, rail: Boolean) {
        setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(1f, fontScale),
                LocalSearchInTopRow provides rail,
            ) {
                AppTheme(darkTheme = false) {
                    ChatsContent(PreviewChatsComponent(network = chip), search = PreviewSearchComponent())
                }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.title(): SemanticsNode =
        onNodeWithContentDescription(runBlocking { getString(Res.string.home_title_label) }).fetchSemanticsNode()

    private fun ComposeUiTest.chip(chip: NetworkChip): SemanticsNode =
        onNodeWithContentDescription(
                runBlocking {
                    when (chip.bluetooth) {
                        Bluetooth.On ->
                            chip.inArea!!.let { count ->
                                if (count == 0) getString(Res.string.home_chip_no_peers)
                                else getPluralString(Res.plurals.home_chip_in_area, count, count)
                            }
                        Bluetooth.Off -> getString(Res.string.home_chip_bluetooth_off)
                        Bluetooth.NotAllowed -> getString(Res.string.home_chip_bluetooth_not_allowed)
                        Bluetooth.LocationOff -> getString(Res.string.home_chip_location_off)
                    }
                },
            )
            .fetchSemanticsNode()

    private fun theTitleIsWhole(width: Float, rail: Boolean) {
        for (fontScale in listOf(1f, 1.3f, 2f, 3f)) for (chip in chips) {
            runSkikoComposeUiTest(size = Size(width, 700f)) {
                show(chip, fontScale, rail)
                val case = "$chip at $fontScale"
                val layouts = mutableListOf<TextLayoutResult>()
                title().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
                val text = layouts.single()
                assertFalse(text.isLineEllipsized(0), case)
                assertFalse(text.didOverflowWidth, case)
                assertTrue(title().boundsInRoot.right <= chip(chip).boundsInRoot.left, case)
            }
        }
    }

    @Test fun theTitleIsWholeOnTheSmallestPhone() = theTitleIsWhole(width = 320f, rail = false)

    @Test fun theTitleIsWholeInTheListPaneOfAFold() = theTitleIsWhole(width = 300f, rail = true)

    /** 48 dp is the icon alone. */
    @Test
    fun theChipSaysWhatIsOffOnlyWhereThereIsRoom() {
        val off = NetworkChip(Bluetooth.Off, inArea = null)
        runSkikoComposeUiTest(size = Size(412f, 700f)) {
            show(off, fontScale = 1f, rail = false)
            assertTrue(chip(off).boundsInRoot.width > 100f)
        }
        runSkikoComposeUiTest(size = Size(300f, 700f)) {
            show(off, fontScale = 1f, rail = true)
            assertEquals(48f, chip(off).boundsInRoot.width)
        }
    }
}
