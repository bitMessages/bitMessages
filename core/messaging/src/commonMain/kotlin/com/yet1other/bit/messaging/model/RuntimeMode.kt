package com.yet1other.bit.messaging.model

/**
 * Modes of architecture §7.2 so far (Background and Wiping come with M8 and M9). [NoIdentity]: the vault or the
 * `identity` row is empty, so onboarding (C1) must run; the runtime never creates an identity (ADR-005).
 */
enum class RuntimeMode {
    Stopped,
    Starting,
    NoIdentity,
    Locked,
    Foreground,
    Failed,
}
