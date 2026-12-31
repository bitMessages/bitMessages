package com.yet1other.bit.transport

/**
 * The neighbor on [link] acknowledged [packetIds] (LINK_ACK, ADR-028). [epoch]: the session in which the recipient
 * opened them (first 4 bytes of its handshake hash); 0 = custody only (a relay, M3).
 */
class HopAck(val link: LinkId, val packetIds: List<Long>, val epoch: Int)
