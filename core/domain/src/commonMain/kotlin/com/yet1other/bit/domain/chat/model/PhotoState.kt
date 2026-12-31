package com.yet1other.bit.domain.chat.model

enum class PhotoState {
    /** Parts are still missing. */
    Receiving,

    /** This phone has too little free space for the parts that are missing; they wait at the sender. */
    NoSpace,

    /** Every part is here and the photo matches its hash. */
    Complete,

    /** It did not match, is no clean JPEG, or the parts never came: nothing to show. */
    Broken,

    /** Its content was removed from this phone (ADR-063); it is not asked for again. */
    Removed,
}
