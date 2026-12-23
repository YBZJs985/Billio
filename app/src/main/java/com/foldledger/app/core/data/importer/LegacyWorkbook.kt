package com.foldledger.app.core.data.importer

import java.nio.ByteBuffer
import java.nio.ByteOrder.LITTLE_ENDIAN

/** Bounded BIFF8 subset for local statement exports. Never reads unused OLE streams or runs formulas. */
internal object LegacyWorkbook {
    fun matches(data: ByteArray) = data.size >= 8 &&
        ByteBuffer.wrap(data).order(LITTLE_ENDIAN).long == 0xe11ab1a1e011cfd0UL.toLong()

    private fun ByteBuffer.u8() = get().toInt() and 255
    private fun ByteBuffer.u16() = short.toInt() and 65535
    private fun ByteBuffer.part(offset: Int, size: Int): ByteBuffer {
        require(offset >= 0 && size >= 0 && offset <= limit() - size)
        val b = duplicate()
        b.position(offset)
        b.limit(offset + size)
        return b.slice().order(LITTLE_ENDIAN)
    }

    // OLE2 regular FAT chains, including external DIFAT sectors for exports over 7 MB.
    private fun workbook(data: ByteArray): ByteBuffer {
        require(data.size in 512..(24 * 1024 * 1024) && matches(data))
        val file = ByteBuffer.wrap(data).order(LITTLE_ENDIAN)
        val shift = file.getShort(30).toInt()
        require(shift == 9 || shift == 12)
        val size = 1 shl shift
        val count = data.size / size - 1
        fun sector(n: Int): ByteBuffer {
            require(n in 0 until count)
            return file.part((n + 1) * size, size)
        }
        val nFat = file.getInt(44)
        require(nFat in 1..(count / (size / 4) + 2))
        val fat = mutableListOf<ByteBuffer>()
        var difat = file.part(76, 436)
        var next = file.getInt(68)
        while (fat.size < nFat) {
            if (!difat.hasRemaining()) {
                val block = sector(next)
                next = block.getInt(size - 4)
                difat = block.part(0, size - 4)
            }
            fat += sector(difat.int)
        }
        val visited = BooleanArray(count)
        fun chain(head: Int) = sequence {
            var s = head
            while (s != -2) {
                require(s in visited.indices && !visited[s])
                visited[s] = true
                yield(sector(s))
                s = fat[s / (size / 4)].getInt(s % (size / 4) * 4)
            }
        }
        for (dir in chain(file.getInt(48))) {
            for (p in 0 until size step 128) {
                val len = dir.getShort(p + 64).toInt()
                if (dir.get(p + 66).toInt() != 2 || len !in 4..64) continue
                val name = Charsets.UTF_16LE.decode(dir.part(p, len - 2)).toString()
                if (name != "Workbook") continue
                val length = dir.getInt(p + 120)
                require(length in 4096..data.size)
                val result = ByteBuffer.allocate(length).order(LITTLE_ENDIAN)
                for (b in chain(dir.getInt(p + 116))) {
                    require(result.hasRemaining())
                    result.put(b.part(0, minOf(b.remaining(), result.remaining())))
                }
                require(!result.hasRemaining())
                result.rewind()
                return result
            }
        }
        error("Missing Workbook")
    }

    private fun ByteBuffer.records(offset: Int) = sequence {
        val input = part(offset, limit() - offset)
        while (true) {
            val code = input.u16()
            val n = input.u16()
            if (code == 0x0a) break
            require(n <= 8224)
            yield(code to input.part(input.position(), n))
            input.position(input.position() + n)
        }
    }

    // A CONTINUE record carries a new encoding flag only when splitting character data.
    private fun strings(parts: List<ByteBuffer>): List<String> {
        var index = 0
        var b = parts.first()
        b.int
        val count = b.int
        require(count in 0..250_000)
        fun byte(): Int {
            if (!b.hasRemaining()) b = parts[++index]
            return b.u8()
        }
        fun word() = byte() or (byte() shl 8)
        return List(count) {
            val n = word()
            val flags = byte()
            val runs = if (flags and 8 != 0) word() else 0
            val ext = if (flags and 4 != 0) word() or (word() shl 16) else 0
            require(ext in 0..1_000_000)
            var wide = flags and 1 != 0
            val value = buildString {
                repeat(n) {
                    if (!b.hasRemaining()) {
                        b = parts[++index]
                        wide = b.u8() and 1 != 0
                    }
                    append((if (wide) b.u16() else b.u8()).toChar())
                }
            }
            repeat(runs * 4 + ext) { byte() }
            value
        }
    }

    private fun rk(bits: Int): Double {
        val value = if (bits and 2 != 0) (bits shr 2).toDouble()
            else Double.fromBits((bits.toLong() and -4L) shl 32)
        return if (bits and 1 == 0) value else value / 100
    }

    fun sheets(data: ByteArray): Map<String, List<Map<Int, String>>> {
        val book = workbook(data)
        val offsets = linkedMapOf<String, Int>()
        val parts = mutableListOf<ByteBuffer>()
        var collecting = false
        for ((code, b) in book.records(0)) {
            if (code != 0x3c) collecting = code == 0xfc
            if (collecting) parts += b
            when (code) {
                0x2f -> error("Encrypted")
                0x22 -> require(b.u16() == 0) // Only the 1900 date system is accepted.
                0x85 -> {
                    val offset = b.int
                    b.u8()
                    require(b.u8() == 0)
                    val n = b.u8()
                    val wide = b.u8() and 1 != 0
                    val name = buildString { repeat(n) { append((if (wide) b.u16() else b.u8()).toChar()) } }
                    require(offsets.size < 12 && offsets.put(name, offset) == null)
                }
            }
        }
        val strings = strings(parts)
        var cells = 0
        var chars = 0L
        var rows = 0
        return offsets.mapValues { (_, offset) ->
            val table = sortedMapOf<Int, MutableMap<Int, String>>()
            for ((code, b) in book.records(offset)) {
                when (code) {
                    0x06, 0x205, 0x204, 0xd6 -> error("Unsupported cell")
                    0xfd, 0x203, 0x27e, 0xbd -> {
                        val row = b.u16()
                        var col = b.u16()
                        val values = table.getOrPut(row) {
                            require(++rows <= 60000)
                            mutableMapOf()
                        }
                        do {
                            b.u16() // XF
                            val value = when (code) {
                                0xfd -> strings[b.int]
                                0x203 -> b.double.toString()
                                else -> rk(b.int).toString()
                            }
                            chars += value.length
                            require(++cells <= 800000 && chars <= 12_000_000 && col < 64)
                            require(values.put(col++, value) == null)
                        } while (code == 0xbd && b.remaining() > 2)
                        if (code == 0xbd) require(b.u16() == col - 1)
                    }
                }
            }
            table.values.toList()
        }
    }
}
