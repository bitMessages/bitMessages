package com.yet1other.bit.feature.tab.chats.sheet.newchat.message.mapper

import com.yet1other.bit.domain.peer.model.Person
import com.yet1other.bit.feature.groups.person.PersonReach
import com.yet1other.bit.feature.groups.person.matches
import com.yet1other.bit.feature.groups.person.personOrder
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Bluetooth
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.NewMessageComponent
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.NewMessageComponent.Empty
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.store.NewMessageStore
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

/**
 * Without Bluetooth nobody is nearby, whatever the repository still says: verified people stay, as "Seen", and the rest
 * are not shown.
 */
internal fun NewMessageStore.State.toModel(
    bluetooth: Bluetooth,
    zone: TimeZone,
    now: Instant,
): NewMessageComponent.Model {
    val on = bluetooth == Bluetooth.On
    val searching = query.isNotBlank()
    val shown = people.orEmpty().filter { it.peer.verified || (on && it.chat in met) }
    val order = personOrder<Person>(near = { on && it.nearby }, peer = { it.peer })
    val rows =
        shown
            .filter { it.peer.name.matches(query.trim()) }
            .sortedWith(order)
            .map {
                NewMessageComponent.Person(
                    it.chat,
                    it.peer.name,
                    it.peer.avatar,
                    it.peer.verified,
                    PersonReach.of(it.peer, on && it.nearby, zone, now),
                )
            }
    return NewMessageComponent.Model(
        query = query,
        hasActions = !searching,
        verified = rows.filter { it.verified },
        inArea = rows.filterNot { it.verified },
        bluetooth = bluetooth.takeIf { !on && !searching },
        empty =
            when {
                people == null || rows.isNotEmpty() -> null
                searching -> Empty.NoResults
                on -> Empty.NoOne
                else -> null // The note on Bluetooth says it.
            },
    )
}
