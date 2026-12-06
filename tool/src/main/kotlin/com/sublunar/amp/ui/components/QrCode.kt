package com.sublunar.amp.ui.components

import kotlin.math.abs

/**
 * A QR code for a short text such as a web address, so another phone's camera
 * can open what a tool can't: byte mode, error correction level M, versions 1
 * to 6 (up to 106 bytes of UTF-8). [get] is true for a dark module.
 */
class QrCode private constructor(val size: Int, private val dark: Array<BooleanArray>) {

    operator fun get(x: Int, y: Int): Boolean = dark[y][x]

    companion object {

        fun encode(text: String): QrCode {
            val bytes = text.encodeToByteArray()
            val version = VERSIONS.firstOrNull { 4 + 8 + bytes.size * 8 <= it.dataCodewords * 8 }
                ?: throw IllegalArgumentException("${bytes.size} bytes is more than a version 6 QR code holds")
            val codewords = withErrorCorrection(dataCodewords(bytes, version), version)
            return Grid(version).apply { place(codewords) }.withBestMask()
        }

        /** Mode, count, the bytes, then the terminator and padding the version's capacity asks for. */
        private fun dataCodewords(bytes: ByteArray, version: Version): IntArray {
            val bits = BitList()
            bits.append(0b0100, 4)
            bits.append(bytes.size, 8)
            bytes.forEach { bits.append(it.toInt() and 0xFF, 8) }
            val capacity = version.dataCodewords * 8
            bits.append(0, minOf(4, capacity - bits.size))
            bits.append(0, (8 - bits.size % 8) % 8)
            val out = IntArray(version.dataCodewords)
            for (i in 0 until bits.size / 8) out[i] = bits.byteAt(i)
            for (i in bits.size / 8 until out.size) out[i] = if ((i - bits.size / 8) % 2 == 0) 0xEC else 0x11
            return out
        }

        /** The data split into the version's blocks, each followed by its Reed–Solomon codewords, interleaved. */
        private fun withErrorCorrection(data: IntArray, version: Version): IntArray {
            val perBlock = data.size / version.blocks
            val divisor = reedSolomonDivisor(version.eccPerBlock)
            val blocks = (0 until version.blocks).map { data.copyOfRange(it * perBlock, (it + 1) * perBlock) }
            val ecc = blocks.map { reedSolomonRemainder(it, divisor) }
            val out = ArrayList<Int>(version.totalCodewords)
            for (i in 0 until perBlock) blocks.forEach { out += it[i] }
            for (i in 0 until version.eccPerBlock) ecc.forEach { out += it[i] }
            return out.toIntArray()
        }

        private fun gfMultiply(x: Int, y: Int): Int {
            var z = 0
            for (i in 7 downTo 0) {
                z = (z shl 1) xor ((z ushr 7) * 0x11D)
                z = z xor (((y ushr i) and 1) * x)
            }
            return z
        }

        /** The generator polynomial's coefficients, highest power first, its leading 1 left out. */
        private fun reedSolomonDivisor(degree: Int): IntArray {
            val result = IntArray(degree).also { it[degree - 1] = 1 }
            var root = 1
            repeat(degree) {
                for (j in 0 until degree) {
                    result[j] = gfMultiply(result[j], root)
                    if (j + 1 < degree) result[j] = result[j] xor result[j + 1]
                }
                root = gfMultiply(root, 0x02)
            }
            return result
        }

        private fun reedSolomonRemainder(data: IntArray, divisor: IntArray): IntArray {
            val result = IntArray(divisor.size)
            for (b in data) {
                val factor = b xor result[0]
                System.arraycopy(result, 1, result, 0, result.size - 1)
                result[result.size - 1] = 0
                for (i in result.indices) result[i] = result[i] xor gfMultiply(divisor[i], factor)
            }
            return result
        }

        /** Level M's blocks for versions 1 to 6: every block the same length at these sizes. */
        private val VERSIONS = listOf(
            Version(1, totalCodewords = 26, eccPerBlock = 10, blocks = 1, alignment = null),
            Version(2, totalCodewords = 44, eccPerBlock = 16, blocks = 1, alignment = 18),
            Version(3, totalCodewords = 70, eccPerBlock = 26, blocks = 1, alignment = 22),
            Version(4, totalCodewords = 100, eccPerBlock = 18, blocks = 2, alignment = 26),
            Version(5, totalCodewords = 134, eccPerBlock = 24, blocks = 2, alignment = 30),
            Version(6, totalCodewords = 172, eccPerBlock = 16, blocks = 4, alignment = 34),
        )
    }

    private class Version(
        val number: Int,
        val totalCodewords: Int,
        val eccPerBlock: Int,
        val blocks: Int,
        /** Where the one alignment pattern these versions have is centred, on both axes. */
        val alignment: Int?,
    ) {
        val dataCodewords get() = totalCodewords - eccPerBlock * blocks
        val size get() = 17 + 4 * number
    }

    private class BitList {
        private val bits = ArrayList<Boolean>()
        val size get() = bits.size

        fun append(value: Int, count: Int) {
            for (i in count - 1 downTo 0) bits += (value ushr i) and 1 == 1
        }

        fun byteAt(index: Int): Int = (0 until 8).fold(0) { acc, i -> (acc shl 1) or (if (bits[index * 8 + i]) 1 else 0) }
    }

    /** The module grid while it is built: which modules are fixed patterns, and the data laid around them. */
    private class Grid(private val version: Version) {
        val size = version.size
        val dark = Array(size) { BooleanArray(size) }
        val fixed = Array(size) { BooleanArray(size) }

        init {
            for (i in 0 until size) {
                set(6, i, i % 2 == 0)
                set(i, 6, i % 2 == 0)
            }
            finder(3, 3)
            finder(size - 4, 3)
            finder(3, size - 4)
            version.alignment?.let { alignment(it, it) }
            // Reserved now, written once the mask is chosen.
            format(0)
        }

        private fun set(x: Int, y: Int, isDark: Boolean) {
            dark[y][x] = isDark
            fixed[y][x] = true
        }

        /** A finder centred at ([cx], [cy]) with its light separator, clipped at the edges. */
        private fun finder(cx: Int, cy: Int) {
            for (dy in -4..4) for (dx in -4..4) {
                val x = cx + dx
                val y = cy + dy
                if (x !in 0 until size || y !in 0 until size) continue
                val ring = maxOf(abs(dx), abs(dy))
                set(x, y, ring != 2 && ring != 4)
            }
        }

        private fun alignment(cx: Int, cy: Int) {
            for (dy in -2..2) for (dx in -2..2) set(cx + dx, cy + dy, maxOf(abs(dx), abs(dy)) != 1)
        }

        /** The 15 format bits for level M and [mask], in both copies, and the dark module. */
        fun format(mask: Int) {
            val data = (0b00 shl 3) or mask
            var rem = data
            repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
            val bits = ((data shl 10) or rem) xor 0x5412
            fun bit(i: Int) = (bits ushr i) and 1 == 1
            for (i in 0..5) set(8, i, bit(i))
            set(8, 7, bit(6))
            set(8, 8, bit(7))
            set(7, 8, bit(8))
            for (i in 9..14) set(14 - i, 8, bit(i))
            for (i in 0..7) set(size - 1 - i, 8, bit(i))
            for (i in 8..14) set(8, size - 15 + i, bit(i))
            set(8, size - 8, true)
        }

        /** The codewords, two columns at a time from the bottom right, up then down, around the fixed patterns. */
        fun place(codewords: IntArray) {
            var i = 0
            var right = size - 1
            while (right >= 1) {
                if (right == 6) right = 5
                val upward = (right + 1) and 2 == 0
                for (step in 0 until size) {
                    val y = if (upward) size - 1 - step else step
                    for (x in listOf(right, right - 1)) {
                        if (fixed[y][x] || i >= codewords.size * 8) continue
                        dark[y][x] = (codewords[i ushr 3] ushr (7 - (i and 7))) and 1 == 1
                        i++
                    }
                }
                right -= 2
            }
        }

        fun withBestMask(): QrCode {
            val best = (0..7).minBy { mask ->
                applyMask(mask)
                format(mask)
                penalty().also { applyMask(mask) }
            }
            applyMask(best)
            format(best)
            return QrCode(size, dark)
        }

        /** XORs the mask over the data modules: applied twice, it is undone. */
        private fun applyMask(mask: Int) {
            for (y in 0 until size) for (x in 0 until size) {
                if (fixed[y][x]) continue
                val flip = when (mask) {
                    0 -> (x + y) % 2 == 0
                    1 -> y % 2 == 0
                    2 -> x % 3 == 0
                    3 -> (x + y) % 3 == 0
                    4 -> (x / 3 + y / 2) % 2 == 0
                    5 -> x * y % 2 + x * y % 3 == 0
                    6 -> (x * y % 2 + x * y % 3) % 2 == 0
                    else -> ((x + y) % 2 + x * y % 3) % 2 == 0
                }
                if (flip) dark[y][x] = !dark[y][x]
            }
        }

        /** The standard's four penalty rules: long runs, 2×2 blocks, finder look-alikes, and dark-light balance. */
        private fun penalty(): Int {
            var score = 0
            fun line(get: (Int) -> Boolean) {
                var run = 1
                for (i in 1 until size) {
                    if (get(i) == get(i - 1)) {
                        run++
                    } else {
                        if (run >= 5) score += run - 2
                        run = 1
                    }
                }
                if (run >= 5) score += run - 2
                for (i in 0..size - 11) {
                    val window = (0 until 11).map { get(i + it) }
                    if (window == FINDER_LIKE || window == FINDER_LIKE.asReversed()) score += 40
                }
            }
            for (y in 0 until size) line { dark[y][it] }
            for (x in 0 until size) line { dark[it][x] }
            for (y in 0 until size - 1) for (x in 0 until size - 1) {
                val c = dark[y][x]
                if (dark[y][x + 1] == c && dark[y + 1][x] == c && dark[y + 1][x + 1] == c) score += 3
            }
            val total = size * size
            val darkCount = dark.sumOf { row -> row.count { it } }
            score += ((abs(darkCount * 20 - total * 10) + total - 1) / total - 1) * 10
            return score
        }
    }
}

private val FINDER_LIKE = listOf(true, false, true, true, true, false, true, false, false, false, false)
