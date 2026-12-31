package com.yet1other.bit.domain.settings.model

/**
 * C10 Data and storage, "Live area history" (architecture §6.4). Either way every Live row older than one day goes;
 * [ClearOnLeave] (the default) also clears the history when you enter an area after a while out of one.
 */
enum class LiveHistory {
    /** "Clear when I leave the area". */
    ClearOnLeave,

    /** "Keep for 1 day", across areas. */
    OneDay,
}
