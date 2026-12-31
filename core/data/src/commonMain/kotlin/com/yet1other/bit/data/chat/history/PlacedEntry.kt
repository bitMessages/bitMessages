package com.yet1other.bit.data.chat.history

import com.yet1other.bit.database.message.model.MessagePlace
import com.yet1other.bit.domain.chat.model.ChatEntry

internal class PlacedEntry(val place: MessagePlace, val entry: ChatEntry)
