package com.yet1other.bit.feature.chat.viewer

enum class SaveResult {
    Saved,

    /** The user did not let the app add photos to the library. */
    NotAllowed,
    Failed,
}
