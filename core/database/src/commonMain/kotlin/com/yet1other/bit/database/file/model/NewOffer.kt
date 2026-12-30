package com.yet1other.bit.database.file.model

import com.yet1other.bit.database.file.FileDao

/** [FileDao.offerAgain]: the new offer, and its payload. */
class NewOffer(val file: NewFile, val payload: ByteArray)
