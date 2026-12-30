package com.yet1other.bit.database.group.model

/** What was inside a packet that opened. */
sealed interface GroupContent {
    class Text(val text: NewGroupText) : GroupContent

    /**
     * One of [count] parts of a text; their counters follow each other. [whole] makes the text of all of them, in
     * order, once they are here; null: together they are no text.
     */
    class Part(val index: Int, val count: Int, val body: ByteArray, val whole: (List<ByteArray>) -> NewGroupText?) :
        GroupContent

    class Joined(val line: NewGroupLine) : GroupContent

    class Left(val line: NewGroupLine) : GroupContent

    /** Counted as had, and nothing to show. */
    data object Nothing : GroupContent
}
