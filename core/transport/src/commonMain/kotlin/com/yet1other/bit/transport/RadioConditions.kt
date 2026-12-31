package com.yet1other.bit.transport

/**
 * The app tells the radio where it is; [PowerProfiles.current] follows (ADR-041). Any thread, as often as the state
 * changes: the radio keeps its own limit on scan starts. The app never starts or stops a scan itself.
 */
interface RadioConditions {
    fun update(state: AppRadioState)
}
