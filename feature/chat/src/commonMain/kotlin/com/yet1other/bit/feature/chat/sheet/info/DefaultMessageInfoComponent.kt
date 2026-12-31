package com.yet1other.bit.feature.chat.sheet.info

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.feature.chat.sheet.info.mapper.toModel
import com.yet1other.bit.feature.chat.sheet.info.store.MessageInfoStoreFactory
import dev.zacsweers.metro.Inject
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

internal class DefaultMessageInfoComponent(
    componentContext: ComponentContext,
    storeFactory: MessageInfoStoreFactory,
    wallClock: WallClock,
    chat: ChatId,
    key: MessageKey,
    private val onDismissedCallback: () -> Unit,
) : MessageInfoComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create(chat, key) }
    private val zone
        get() = TimeZone.currentSystemDefault()

    override val model: Value<MessageInfoComponent.Model> =
        store.asValue().map { it.toModel(zone, Instant.fromEpochMilliseconds(wallClock.nowEpochMs())) }

    override fun onDismissed() = onDismissedCallback()
}

@Inject
internal class DefaultMessageInfoComponentFactory(
    private val storeFactory: MessageInfoStoreFactory,
    private val wallClock: WallClock,
) : MessageInfoComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        chat: ChatId,
        key: MessageKey,
        onDismissed: () -> Unit,
    ): MessageInfoComponent =
        DefaultMessageInfoComponent(componentContext, storeFactory, wallClock, chat, key, onDismissed)
}
