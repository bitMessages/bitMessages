package com.yet1other.bit.crypto

class HandshakeResult(val remoteStatic: ByteArray, val keys: TransportKeys, val handshakeHash: ByteArray)
