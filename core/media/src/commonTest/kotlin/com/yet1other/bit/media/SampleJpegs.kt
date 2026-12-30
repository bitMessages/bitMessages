package com.yet1other.bit.media

import kotlin.io.encoding.Base64

/** Colour ramps drawn by a script and written by libjpeg, 24 x 16 px: no photo of anything. */
internal object SampleJpegs {
    /** 700 B. */
    val BASELINE: ByteArray =
        Base64.decode(
            "/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAA0JCgsKCA0LCgsODg0PEyAVExISEyccHhcgLikxMC4pLSwzOko+MzZGNywtQFdBRkxOUlNSMj5aYVpQYEpRUk//" +
                "2wBDAQ4ODhMREyYVFSZPNS01T09PT09PT09PT09PT09PT09PT09PT09PT09PT09PT09PT09PT09PT09PT09PT09PT0//wAARCAAQABgDASIAAhEBAxEB/8QA" +
                "HwAAAQUBAQEBAQEAAAAAAAAAAAECAwQFBgcICQoL/8QAtRAAAgEDAwIEAwUFBAQAAAF9AQIDAAQRBRIhMUEGE1FhByJxFDKBkaEII0KxwRVS0fAkM2JyggkK" +
                "FhcYGRolJicoKSo0NTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqDhIWGh4iJipKTlJWWl5iZmqKjpKWmp6ipqrKztLW2t7i5usLDxMXG" +
                "x8jJytLT1NXW19jZ2uHi4+Tl5ufo6erx8vP09fb3+Pn6/8QAHwEAAwEBAQEBAQEBAQAAAAAAAAECAwQFBgcICQoL/8QAtREAAgECBAQDBAcFBAQAAQJ3AAEC" +
                "AxEEBSExBhJBUQdhcRMiMoEIFEKRobHBCSMzUvAVYnLRChYkNOEl8RcYGRomJygpKjU2Nzg5OkNERUZHSElKU1RVVldYWVpjZGVmZ2hpanN0dXZ3eHl6goOE" +
                "hYaHiImKkpOUlZaXmJmaoqOkpaanqKmqsrO0tba3uLm6wsPExcbHyMnK0tPU1dbX2Nna4uPk5ebn6Onq8vP09fb3+Pn6/90ABAAB/9oADAMBAAIRAxEAPwDi" +
                "oNO6fLWjBpvT5a3bbTuny1q22mdPlrjpT9qc+EzK3U//0MyDS+ny0V2MdisZA25b0orlnPCwlyzlr6N/kj3aOZScdD//2Q==",
        )

    /** 597 B. */
    val PROGRESSIVE: ByteArray =
        Base64.decode(
            "/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAA0JCgsKCA0LCgsODg0PEyAVExISEyccHhcgLikxMC4pLSwzOko+MzZGNywtQFdBRkxOUlNSMj5aYVpQYEpRUk//" +
                "2wBDAQ4ODhMREyYVFSZPNS01T09PT09PT09PT09PT09PT09PT09PT09PT09PT09PT09PT09PT09PT09PT09PT09PT0//wgARCAAQABgDASIAAhEBAxEB/8QA" +
                "FgABAQEAAAAAAAAAAAAAAAAABAUA/8QAFgEBAQEAAAAAAAAAAAAAAAAAAwEF/9oADAMBAAIQAxAAAAGIlyxOdrOul//EABgQAAMBAQAAAAAAAAAAAAAAAAAB" +
                "AwIR/9oACAEBAAEFAlMUxSMzMzFjh//EABkRAAIDAQAAAAAAAAAAAAAAAAAEAQIDEf/aAAgBAwEBPwHJkozPD//EABkRAQACAwAAAAAAAAAAAAAAAAEAAgMR" +
                "Ev/aAAgBAgEBPwGr1FxDpZ//xAAUEAEAAAAAAAAAAAAAAAAAAAAg/9oACAEBAAY/Al//xAAYEAEBAAMAAAAAAAAAAAAAAAAAYQEhQf/aAAgBAQABPyGSaSCL" +
                "Dxt//9oADAMBAAIAAwAAABCjH//EABgRAAIDAAAAAAAAAAAAAAAAAAABESFB/9oACAEDAQE/EItGKH//xAAYEQACAwAAAAAAAAAAAAAAAAAAATFxsf/aAAgB" +
                "AgEBPxA86VN4j//EABgQAQEBAQEAAAAAAAAAAAAAAAAxASFR/9oACAEBAAE/EJkiRMmaGZ14f//Z",
        )

    /** 360 B. */
    val GRAY: ByteArray =
        Base64.decode(
            "/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDABALDA4MChAODQ4SERATGCgaGBYWGDEjJR0oOjM9PDkzODdASFxOQERXRTc4UG1RV19iZ2hnPk1xeXBkeFxlZ2P/" +
                "wAALCAAQABgBAREA/8QAHwAAAQUBAQEBAQEAAAAAAAAAAAECAwQFBgcICQoL/8QAtRAAAgEDAwIEAwUFBAQAAAF9AQIDAAQRBRIhMUEGE1FhByJxFDKBkaEI" +
                "I0KxwRVS0fAkM2JyggkKFhcYGRolJicoKSo0NTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqDhIWGh4iJipKTlJWWl5iZmqKjpKWmp6ip" +
                "qrKztLW2t7i5usLDxMXGx8jJytLT1NXW19jZ2uHi4+Tl5ufo6erx8vP09fb3+Pn6/9oACAEBAAA/AOUhsfar0Nh7Vdh072q1BY+1aMFh04q8loE425PpX//Z",
        )

    /** A WebP of one red, 40 x 20: ImageIO reads this kind and cannot write it. */
    val WEBP: ByteArray =
        Base64.decode(
            "UklGRkwAAABXRUJQVlA4IEAAAAAwAwCdASooABQAPm02l0ikIyIhJWgAgA2JZwB2AABX74bgAP7vKUf/rUyMfWQ///YO//Qd/+g7/ZTfDcBAAAAA",
        )

    fun segment(marker: Int, body: ByteArray): ByteArray =
        byteArrayOf(-1, marker.toByte(), ((body.size + 2) shr 8).toByte(), (body.size + 2).toByte()) + body

    /** [jpeg] with [bytes] right after its start marker and JFIF header, where a camera puts its EXIF. */
    fun withHeader(jpeg: ByteArray, bytes: ByteArray): ByteArray =
        jpeg.copyOf(HEADER) + bytes + jpeg.copyOfRange(HEADER, jpeg.size)

    /** Start marker (2) and the whole JFIF segment (18). */
    const val HEADER = 20

    /**
     * An EXIF segment with [orientation] (1..8), [PLACE] as the description and a GPS block that says 41 degrees north.
     */
    fun exif(orientation: Int): ByteArray {
        fun u16(value: Int) = byteArrayOf((value shr 8).toByte(), value.toByte())
        fun u32(value: Int) = u16(value shr 16) + u16(value and 0xFFFF)
        fun entry(tag: Int, type: Int, count: Int, value: ByteArray) = u16(tag) + u16(type) + u32(count) + value
        val place = PLACE.encodeToByteArray() + 0
        val textAt = 8 + 2 + 3 * 12 + 4
        val gpsAt = textAt + place.size + place.size % 2
        val latitudeAt = gpsAt + 2 + 2 * 12 + 4
        val tiff =
            "MM".encodeToByteArray() +
                u16(42) +
                u32(8) +
                u16(3) +
                entry(0x010E, 2, place.size, u32(textAt)) +
                entry(0x0112, 3, 1, u16(orientation) + u16(0)) +
                entry(0x8825, 4, 1, u32(gpsAt)) +
                u32(0) +
                place +
                ByteArray(place.size % 2) +
                u16(2) +
                entry(0x0001, 2, 2, "N".encodeToByteArray() + ByteArray(3)) +
                entry(0x0002, 5, 3, u32(latitudeAt)) +
                u32(0) +
                u32(41) +
                u32(1) +
                u32(43) +
                u32(1) +
                u32(0) +
                u32(1)
        return segment(0xE1, "Exif".encodeToByteArray() + ByteArray(2) + tiff)
    }

    const val PLACE = "NOBODY MAY SEE THIS PLACE"
}

internal fun ByteArray.contains(text: String): Boolean {
    val wanted = text.encodeToByteArray()
    return (0..size - wanted.size).any { from -> wanted.indices.all { this[from + it] == wanted[it] } }
}
