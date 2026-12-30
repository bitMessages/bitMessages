package com.yet1other.bit.ui.screens.tab.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runComposeUiTest
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.tab.settings.main.PreviewSettingsComponent
import com.yet1other.bit.feature.tab.settings.page.network.PreviewNetworkComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.PreviewPrivacyComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.PrivacyComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.settings_near_nobody
import com.yet1other.bit.resources.settings_none
import com.yet1other.bit.ui.screens.tab.settings.main.SettingsContent
import com.yet1other.bit.ui.screens.tab.settings.page.network.NetworkContent
import com.yet1other.bit.ui.screens.tab.settings.page.privacy.PrivacyContent
import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

/** What is not known is left out: it is neither "None" nor "Nobody near you". */
@OptIn(ExperimentalTestApi::class)
class NotKnownYetTest {

    private fun without(words: StringResource, content: @Composable () -> Unit) = runComposeUiTest {
        val text = runBlocking { getString(words) }
        setContent { AppTheme(darkTheme = false, reduceMotion = true) { content() } }
        waitForIdle()
        onAllNodesWithText(text, substring = true).assertCountEquals(0)
    }

    @Test
    fun theCountsOfPrivacy() =
        without(Res.string.settings_none) {
            val known = PreviewPrivacyComponent()
            PrivacyContent(
                object : PrivacyComponent by known {
                    override val model: Value<PrivacyComponent.Model> =
                        MutableValue(known.model.value.copy(blocked = null, verified = null))
                },
            )
        }

    @Test
    fun whoIsNearOnTheList() =
        without(Res.string.settings_near_nobody) { SettingsContent(PreviewSettingsComponent(near = null)) }

    @Test
    fun whoIsNearOnNetwork() =
        without(Res.string.settings_near_nobody) { NetworkContent(PreviewNetworkComponent(now = null)) }
}
