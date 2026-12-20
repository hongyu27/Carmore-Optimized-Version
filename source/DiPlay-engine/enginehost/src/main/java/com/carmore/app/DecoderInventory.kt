package com.carmore.app

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import java.util.Locale

/** Only reads the regular codec list. No codecs are instantiated and no vendor names enter the report. */
internal class DecoderInventory private constructor(
    val section: HeadUnitSection,
    val avcLabel: String,
    val avcListed: Boolean?,
) {
    internal data class Codec(
        val name: String,
        val types: List<String>?,
        val encoder: Boolean = false,
        val alias: Boolean = false,
        val hardware: Boolean? = null,
        val software: Boolean? = null,
    )

    companion object {
        private const val UNKNOWN = "无法读取"
        private const val ABSENT = "系统未列出"
        private val optional = setOf("H.263", "MP3", "Vorbis", "AMR", "PCM")
        private val formats = linkedMapOf(
            "H.264" to setOf("video/avc", "video/h264", "video/x-h264"),
            "H.265" to setOf("video/hevc", "video/h265"),
            "VP8" to setOf("video/x-vnd.on2.vp8"),
            "VP9" to setOf("video/x-vnd.on2.vp9"),
            "AV1" to setOf("video/av01", "video/av1"),
            "MPEG-4" to setOf("video/mp4v-es"),
            "AAC" to setOf("audio/mp4a-latm"),
            "Opus" to setOf("audio/opus"),
            "H.263" to setOf("video/3gpp"),
            "MP3" to setOf("audio/mpeg"),
            "Vorbis" to setOf("audio/vorbis"),
            "AMR" to setOf("audio/3gpp", "audio/amr-wb"),
            "PCM" to setOf("audio/raw"),
        )

        fun regularCodecs(): Array<MediaCodecInfo>? = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        }.getOrNull()

        fun scan(codecs: Array<MediaCodecInfo>? = regularCodecs()): DecoderInventory {
            val api = Build.VERSION.SDK_INT
            val entries = runCatching {
                codecs?.map { info ->
                    runCatching {
                        val encoder = info.isEncoder
                        val alias = Build.VERSION.SDK_INT >= 29 && info.isAlias
                        val decoder = !encoder && !alias
                        Codec(
                            name = info.name,
                            types = if (decoder) runCatching { info.supportedTypes.toList() }.getOrNull() else null,
                            encoder = encoder,
                            alias = alias,
                            hardware = if (Build.VERSION.SDK_INT >= 29 && decoder) runCatching { info.isHardwareAccelerated }.getOrNull() else null,
                            software = if (Build.VERSION.SDK_INT >= 29 && decoder) runCatching { info.isSoftwareOnly }.getOrNull() else null,
                        )
                    }.getOrNull()
                }
            }.getOrNull()
            return summarize(api, entries)
        }

        internal fun summarize(api: Int, entries: List<Codec?>?): DecoderInventory {
            if (entries == null || (entries.isNotEmpty() && entries.all { it == null })) return DecoderInventory(
                HeadUnitSection("解码能力", listOf("解码器列表" to UNKNOWN)), UNKNOWN, null
            )
            val unique = entries.filterNotNull().filterNot { it.alias }.distinctBy { it.name }
            val decoders = unique.filterNot { it.encoder }
            val incompleteList = null in entries
            val partial = incompleteList || decoders.any { it.types.isNullOrEmpty() }
            val legacy = api < 29
            val rows = mutableListOf<Pair<String, String>>()
            fun breakdown(matching: List<Codec>): String {
                val hard = if (legacy) 0 else matching.count { it.hardware == true && it.software == false }
                val soft = if (legacy) matching.count {
                    it.name.startsWith("omx.google.", true) || it.name.startsWith("c2.android.", true)
                } else matching.count { it.software == true && it.hardware == false }
                val count = if (legacy) "估计软件 $soft" else "硬件 $hard / 软件 $soft"
                return "$count / 未分类 ${matching.size - hard - soft}"
            }
            var avc: Boolean? = null
            var label = UNKNOWN
            for ((format, mimes) in formats) {
                val matching = decoders.filter { codec ->
                    codec.types?.any { it.lowercase(Locale.ROOT) in mimes } == true
                }
                if (matching.isEmpty() && format in optional) continue
                val result = when {
                    matching.isNotEmpty() -> (if (partial) "部分结果，" else "") + breakdown(matching)
                    partial -> UNKNOWN
                    else -> ABSENT
                }
                rows.add(format to result)
                if (format == "H.264") {
                    avc = when {
                        matching.isNotEmpty() -> true
                        partial -> null
                        else -> false
                    }
                    label = if (avc == true) "系统已列出，$result" else result
                }
            }
            val prefix = if (incompleteList) "部分结果，" else ""
            rows.add("解码器合计" to "${prefix}${decoders.size} 个")
            rows.add("合计分类" to prefix + breakdown(decoders))
            rows.add("跳过编码器" to "${prefix}${unique.size - decoders.size} 个")
            rows.add("说明" to (if (legacy) "旧系统仅按名称估计部分软件解码器，其余未分类。" else "") +
                "一个解码器可支持多种格式，合计只算一次。实际效果请看投屏画面。")
            return DecoderInventory(HeadUnitSection("解码能力", rows), label, avc)
        }
    }
}
