package com.yet1other.bit.ui.common

/** C1 and C10 copy differs between Android and iOS (permission names, settings button). */
internal expect val isApplePlatform: Boolean

/** The system shows its own notice when an app puts text on the clipboard: Android 13 and later, not iOS. */
internal expect val systemShowsCopiedNotice: Boolean
