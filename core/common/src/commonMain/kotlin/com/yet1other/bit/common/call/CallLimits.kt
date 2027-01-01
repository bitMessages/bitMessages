package com.yet1other.bit.common.call

/**
 * Every number of the calls that a test with phones may change, in one place. How many people fit, the codec rates, the
 * buffers and the hops of Live are proposals until then.
 */
object CallLimits {
    // --- sound -------------------------------------------------------------------------------------------

    /** Of one person in a call: 30 bytes each 20 ms. */
    const val CALL_BIT_RATE = 12_000

    /** Of the one who speaks in Live: 24 bytes each 20 ms, so that a signed packet fits one segment of a link. */
    const val LIVE_BIT_RATE = 9_600

    /** Codec frames of 20 ms in one packet. */
    const val FRAMES_PER_PACKET = 3
    const val PACKET_MS = 20 * FRAMES_PER_PACKET

    const val JITTER_START_MS = 120
    const val JITTER_MIN_MS = 60
    const val JITTER_MAX_MS = 240

    /** Live goes over more hops than a call. */
    const val LIVE_JITTER_START_MS = 200
    const val LIVE_JITTER_MAX_MS = 400

    /** A gap is filled with the last sound, which fades to silence in this time. */
    const val FADE_MS = 60

    // --- the queue of a link -----------------------------------------------------------------------------

    /** Packets of one talk that wait on a link. The next one drops the oldest: late sound is worth nothing. */
    const val SPEECH_QUEUE = 3

    /** A text that waited this long goes before the sound. */
    const val TEXT_WAITS_MS = 1_000L

    /** Photos and files stop on a link that carried sound less than this ago. */
    const val SPEECH_QUIET_MS = 500L

    // --- calls -------------------------------------------------------------------------------------------

    /** An offer rings this long. */
    const val RING_MS = 30_000L

    /** After the answer, the first sound has this long to come. */
    const val CONNECT_MS = 10_000L
    const val WEAK_MS = 3_000L
    const val LOST_MS = 10_000L

    /** The app asks whether somebody is still talking, and ends the call when nobody answers. */
    const val STILL_TALKING_MS = 60 * 60_000L
    const val STILL_TALKING_ANSWER_MS = 60_000L

    /** "Call ended" stays on the screen this long. */
    const val ENDED_MS = 1_500L

    // --- group calls -------------------------------------------------------------------------------------

    /** The host included, whose phone mixes the sound. */
    const val GROUP_PEOPLE = 6

    /** A phone that joins waits this long for a link to the host. */
    const val FIND_HOST_MS = 20_000L

    /** After an offer that did not go, it asks again. */
    const val ASK_HOST_AGAIN_MS = 1_000L

    /** The host says to the group how the call goes, this often and soon after somebody comes or goes. */
    const val GROUP_WORD_MS = 20_000L
    const val GROUP_WORD_SOON_MS = 300L

    /** A call that its host says nothing of for this long is over. */
    const val GROUP_WORD_KEPT_MS = 60_000L

    /** Below this much battery the app warns whoever wants to host. */
    const val HOST_BATTERY_PERCENT = 15

    /** With more than this share of the packets dropped in the window, the host takes nobody else. */
    const val HOST_MAX_LOSS_PERCENT = 3
    const val HOST_LOSS_WINDOW_MS = 5_000L

    /** Louder than this (the RMS of 20 ms of 16-bit sound) is speech. */
    const val SPEAKING_LEVEL = 500

    /** Somebody still counts as speaking this long after the last loud sound. */
    const val SPEAKING_HOLD_MS = 600L

    // --- Live -------------------------------------------------------------------------------------------

    const val LIVE_TURN_MS = 60_000L

    /** After a turn others go first. */
    const val LIVE_PAUSE_MS = 5_000L

    /** What one sender may talk in [LIVE_SHARE_WINDOW_MS]. */
    const val LIVE_SHARE_MS = 3 * 60_000L
    const val LIVE_SHARE_WINDOW_MS = 10 * 60_000L

    /** The sound goes over at most this many links in a row, and from one phone over this many at once. */
    const val LIVE_HOPS = 3
    const val LIVE_LINKS = 4

    const val LIVE_PACKETS_PER_SECOND = 17
    const val LIVE_PACKETS_BURST = 6

    /** Without sound for this long a listener asks another neighbor. */
    const val LIVE_ASK_NEXT_MS = 300L

    /** A phone that drops more than this share of the packets in the window stops passing the sound on. */
    const val LIVE_MAX_LOSS_PERCENT = 5
    const val LIVE_LOSS_WINDOW_MS = 3_000L

    /** A phone that misses more of the sound than this over [LIVE_LOSS_WINDOW_MS] tells its user so. */
    const val LIVE_WEAK_LOSS_PERCENT = 10

    /** Two talks that start within this time started together. */
    const val LIVE_TOGETHER_MS = 1_000L

    /** What others add to a turn and take from a pause: words and sound take their time over the hops. */
    const val LIVE_SLACK_MS = 3_000L

    /** A talk id counts once in this time. */
    const val LIVE_ID_KEPT_MS = 30 * 60_000L

    /** After this many wrong signatures in a row the sound of a neighbor is not taken for [LIVE_DISTRUST_MS]. */
    const val LIVE_BAD_SIGNATURES = 5
    const val LIVE_DISTRUST_MS = 60_000L
}
