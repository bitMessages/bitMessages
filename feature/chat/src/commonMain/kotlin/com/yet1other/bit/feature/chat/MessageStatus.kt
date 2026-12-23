package com.yet1other.bit.feature.chat

/**
 * The status of an own message; the UI maps each value to one icon (13-ui-coverage.md, status icon map).
 * Each comes from the domain `DeliveryStatus` 1:1; [Failed] is the Outbox time limit (a voice note after 72 h).
 */
enum class MessageStatus { Queued, Sending, Sent, Delivered, Read, Failed }
