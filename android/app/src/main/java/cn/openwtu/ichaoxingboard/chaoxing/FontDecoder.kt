package cn.openwtu.ichaoxingboard.chaoxing

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import java.security.MessageDigest

/**
 * 超星章节测验/考试使用的临时字体置换解码。
 * 哈希表来源与 GPL-3.0 的 chaoxing-fanya 相同，见 THIRD_PARTY_NOTICES.md。
 */
object FontDecoder {
    private var hashToChar: Map<String, String>? = null
    private val empty = emptyMap<String, String>()
    private val radicalMap = mapOf(
        '⺠' to '民', '⻬' to '齐', '⻩' to '黄', '⻢' to '马', '⻜' to '飞', '⻅' to '见', '⺟' to '母', '⻓' to '长',
        '⼀' to '一', '⼈' to '人', '⼒' to '力', '⼝' to '口', '⼤' to '大', '⼥' to '女', '⼦' to '子', '⼨' to '寸', '⼩' to '小',
        '⼭' to '山', '⼯' to '工', '⼴' to '广', '⼼' to '心', '⼿' to '手', '⽂' to '文', '⽇' to '日', '⽉' to '月', '⽊' to '木',
        '⽔' to '水', '⽕' to '火', '⽥' to '田', '⽬' to '目', '⽯' to '石', '⽰' to '示', '⽴' to '立', '⽵' to '竹', '⽶' to '米',
        '⾃' to '自', '⾄' to '至', '⾐' to '衣', '⾦' to '金', '⾨' to '门', '⾬' to '雨', '⾳' to '音', '⾵' to '风',
    )

    fun init(context: Context) {
        if (hashToChar != null) return
        hashToChar = runCatching {
            val raw = context.assets.open("font_map_table.json").bufferedReader().use { it.readText() }
            val obj = JSONObject(raw)
            val map = mutableMapOf<String, String>()
            for (name in obj.keys()) {
                val cp = when {
                    Regex("^uni[0-9A-Fa-f]{4,6}$").matches(name) -> name.removePrefix("uni").toInt(16)
                    Regex("^u[0-9A-Fa-f]{4,6}$").matches(name) -> name.removePrefix("u").toInt(16)
                    else -> null
                } ?: continue
                val hash = obj.optString(name)
                if (!map.containsKey(hash)) map[hash] = String(Character.toChars(cp))
            }
            map
        }.getOrDefault(empty)
    }

    private fun ByteArray.u16(off: Int): Int = ((this[off].toInt() and 0xff) shl 8) or (this[off + 1].toInt() and 0xff)
    private fun ByteArray.i16(off: Int): Int = u16(off).toShort().toInt()
    private fun ByteArray.u32(off: Int): Long = (u16(off).toLong() shl 16) or u16(off + 2).toLong()

    private class Font(
        val bytes: ByteArray, val tables: Map<String, IntArray>,
        var cmap4: IntArray = intArrayOf(), var cmap12: IntArray = intArrayOf(),
        var loca: IntArray = intArrayOf(), var glyfOffset: Int = 0, val glyphCache: MutableMap<Int, String> = mutableMapOf(),
    )

    private fun parseCmap(font: Font, offset: Int) {
        val b = font.bytes
        val num = b.u16(offset + 2)
        val candidates = mutableListOf<Triple<Int, Int, Int>>()
        for (i in 0 until num) {
            val rec = offset + 4 + i * 8
            val platform = b.u16(rec); val encoding = b.u16(rec + 2)
            val sub = offset + b.u32(rec + 4).toInt()
            val format = b.u16(sub)
            if (format != 4 && format != 12) continue
            var score = 0
            if (format == 12) score += 20
            score += when {
                platform == 3 && encoding == 10 -> 30
                platform == 0 && (encoding == 4 || encoding == 6) -> 25
                platform == 3 && encoding == 1 -> 15
                else -> 0
            }
            candidates.add(Triple(format, sub, score))
        }
        for ((format, sub, _) in candidates.sortedByDescending { it.third }) {
            if (format == 4 && font.cmap4.isEmpty()) {
                val segCount = b.u16(sub + 6) / 2
                font.cmap4 = intArrayOf(segCount, sub + 14)
            }
            if (format == 12 && font.cmap12.isEmpty()) {
                font.cmap12 = intArrayOf(b.u32(sub + 12).toInt(), sub)
            }
        }
    }

    private fun lookupGlyphId(font: Font, cp: Int): Int {
        val b = font.bytes
        if (font.cmap12.isNotEmpty()) {
            val n = font.cmap12[0]; val sub = font.cmap12[1]
            var lo = 0; var hi = n - 1
            while (lo <= hi) {
                val mid = (lo + hi) shr 1
                val rec = sub + 16 + mid * 12
                val start = b.u32(rec).toInt(); val end = b.u32(rec + 4).toInt()
                when {
                    cp < start -> hi = mid - 1
                    cp > end -> lo = mid + 1
                    else -> return b.u32(rec + 8).toInt() + (cp - start)
                }
            }
        }
        if (font.cmap4.isNotEmpty() && cp <= 0xFFFF) {
            val segCount = font.cmap4[0]; val endBase = font.cmap4[1]
            val startBase = endBase + segCount * 2 + 2
            val deltaBase = startBase + segCount * 2
            val rangeBase = deltaBase + segCount * 2
            for (i in 0 until segCount) {
                val end = b.u16(endBase + i * 2); val start = b.u16(startBase + i * 2)
                if (cp < start || cp > end) continue
                val delta = b.i16(deltaBase + i * 2); val rangeOffset = b.u16(rangeBase + i * 2)
                if (rangeOffset == 0) return (cp + delta) and 0xFFFF
                val addr = rangeBase + i * 2 + rangeOffset + (cp - start) * 2
                if (addr + 2 > b.size) return 0
                var gid = b.u16(addr)
                if (gid != 0) gid = (gid + delta) and 0xFFFF
                return gid
            }
        }
        return 0
    }

    private fun buildFont(bytes: ByteArray): Font {
        val numTables = bytes.u16(4)
        val tables = mutableMapOf<String, IntArray>()
        for (i in 0 until numTables) {
            val rec = 12 + i * 16
            if (rec + 16 > bytes.size) break
            val tag = String(bytes, rec, 4, Charsets.US_ASCII)
            tables[tag] = intArrayOf(bytes.u32(rec + 8).toInt(), bytes.u32(rec + 12).toInt())
        }
        val head = tables["head"] ?: error("字体缺少 head")
        val maxp = tables["maxp"] ?: error("字体缺少 maxp")
        val cmap = tables["cmap"] ?: error("字体缺少 cmap")
        val locaTable = tables["loca"] ?: error("字体缺少 loca")
        val glyf = tables["glyf"] ?: error("字体缺少 glyf")
        val font = Font(bytes, tables, glyfOffset = glyf[0])
        parseCmap(font, cmap[0])
        val numGlyphs = bytes.u16(maxp[0] + 4)
        val longLoca = bytes.i16(head[0] + 50) != 0
        val loca = IntArray(numGlyphs + 1) { i ->
            val p = locaTable[0] + (if (longLoca) i * 4 else i * 2)
            if (p + (if (longLoca) 4 else 2) > bytes.size) 0
            else if (longLoca) bytes.u32(p).toInt() else bytes.u16(p) * 2
        }
        font.loca = loca
        return font
    }

    private fun glyphHash(font: Font, glyphId: Int): String {
        font.glyphCache[glyphId]?.let { return it }
        val b = font.bytes
        if (glyphId < 0 || glyphId + 1 >= font.loca.size) { font.glyphCache[glyphId] = ""; return "" }
        val start = font.glyfOffset + font.loca[glyphId]
        val end = font.glyfOffset + font.loca[glyphId + 1]
        if (end <= start || start + 10 > b.size) { font.glyphCache[glyphId] = ""; return "" }
        val contours = b.i16(start)
        if (contours <= 0) { font.glyphCache[glyphId] = ""; return "" }
        val endPts = IntArray(contours) { b.u16(start + 10 + it * 2) }
        val numPoints = endPts.last() + 1
        var p = start + 10 + contours * 2
        val instructionLength = b.u16(p); p += 2 + instructionLength
        val flags = mutableListOf<Int>()
        while (flags.size < numPoints && p < b.size && p < end) {
            val flag = b[p++].toInt() and 0xff
            flags.add(flag)
            if (flag and 0x08 != 0) {
                val repeat = b[p++].toInt() and 0xff
                for (r in 0 until repeat) if (flags.size < numPoints) flags.add(flag)
            }
        }
        if (flags.size != numPoints) { font.glyphCache[glyphId] = ""; return "" }
        val xs = IntArray(numPoints); var x = 0
        for (i in 0 until numPoints) {
            val f = flags[i]
            if (f and 0x02 != 0) { val dx = b[p++].toInt() and 0xff; x += if (f and 0x10 != 0) dx else -dx }
            else if (f and 0x10 == 0) { x += b.i16(p); p += 2 }
            xs[i] = x
        }
        val ys = IntArray(numPoints); var y = 0
        for (i in 0 until numPoints) {
            val f = flags[i]
            if (f and 0x04 != 0) { val dy = b[p++].toInt() and 0xff; y += if (f and 0x20 != 0) dy else -dy }
            else if (f and 0x20 == 0) { y += b.i16(p); p += 2 }
            ys[i] = y
        }
        val data = StringBuilder()
        var startPt = 0
        for (endPt in endPts) {
            for (i in startPt..endPt) if (i < numPoints) data.append(xs[i]).append(ys[i]).append(flags[i] and 1)
            startPt = endPt + 1
        }
        val hash = MessageDigest.getInstance("MD5").digest(data.toString().toByteArray()).joinToString("") { "%02x".format(it) }
        font.glyphCache[glyphId] = hash
        return hash
    }

    data class Decoded(val text: String, val changed: Boolean, val fontFound: Boolean)

    fun decode(html: String, text: String): Decoded {
        val style = Regex("<style[^>]*id=[\"']cxSecretStyle[\"'][^>]*>([\\s\\S]*?)</style>", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1) ?: ""
        val b64 = Regex("base64,([\\w+/=]+)").find(style)?.groupValues?.get(1)
        if (b64 == null) return Decoded(text, false, false)
        val font = runCatching { buildFont(Base64.decode(b64, Base64.DEFAULT)) }.getOrNull() ?: return Decoded(text, false, false)
        val table = hashToChar ?: emptyMap()
        val out = StringBuilder(); var changed = false
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val ch = String(Character.toChars(cp))
            if (cp < 0x80) { out.append(ch); i += Character.charCount(cp); continue }
            var replacement = ch
            val gid = lookupGlyphId(font, cp)
            if (gid != 0) {
                val hash = glyphHash(font, gid)
                val decoded = table[hash]
                if (decoded != null && decoded != ch) { replacement = decoded; changed = true }
            }
            out.append(radicalMap[replacement.firstOrNull()] ?: replacement)
            i += Character.charCount(cp)
        }
        return Decoded(out.toString(), changed, true)
    }
}
