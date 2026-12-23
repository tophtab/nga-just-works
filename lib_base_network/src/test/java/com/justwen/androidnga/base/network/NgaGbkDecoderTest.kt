package com.justwen.androidnga.base.network

import com.justwen.androidnga.base.network.retrofit.converter.JsonStringConvertFactory
import com.justwen.androidnga.base.network.retrofit.converter.NgaGbkDecoder
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

class NgaGbkDecoderTest {

    private val gbk: Charset = Charset.forName("GBK")

    private fun mixBytes(vararg parts: ByteArray): ByteArray = ByteArrayOutputStream().apply {
        parts.forEach(::write)
    }.toByteArray()

    private fun String.gbkBytes(): ByteArray = toByteArray(gbk)
    private fun String.utf8Bytes(): ByteArray = toByteArray(Charsets.UTF_8)

    @Test
    fun decodesMixedUtf8JdataAndTjWithoutSwallowingJsonEscapes() {
        val cases = listOf(
            "手游评分版",
            "独立游戏",
            "*火影忍者-疾风传*",
            "*初音未来:缤纷舞台*",
        )
        cases.forEach { skw ->
            val raw = mixBytes(
                """{"data":{"__T":{"0":{"tid":11828336,"subject":"手游评分版","jdata":"{\"skw\": \"""".gbkBytes(),
                skw.utf8Bytes(),
                """\"}","parent":{"2":"版面镜像"},"__TJ":{"skw":"""".gbkBytes(),
                skw.utf8Bytes(),
                """"}}}}}""".gbkBytes(),
            )
            val decoded = NgaGbkDecoder.decode(raw)
            assertTrue(skw, decoded.contains(""""jdata":"{\"skw\": \"$skw\"}""""))
            assertTrue(skw, decoded.contains(""""__TJ":{"skw":"$skw"}"""))
            assertTrue(skw, decoded.contains(""""subject":"手游评分版""""))
            assertTrue(skw, decoded.contains(""""2":"版面镜像""""))
        }
    }

    @Test
    fun handlesMangledUtf8JdataWithoutBreakingSurroundingJson() {
        // Real-world fid=414 case where a trailing UTF-8 byte is missing before \* or \".
        val mangledUtf8 = byteArrayOf(
            0xE5.toByte(), 0xA4.toByte(), 0xA7.toByte(), // 大
            0xE5.toByte(), 0xB7.toByte(), 0xB4.toByte(), // 巴
            0xE6.toByte(), 0x89.toByte(), // truncated lead+cont
        )
        val raw = mixBytes(
            """{"jdata":"{\"skw\": \"""".gbkBytes(),
            mangledUtf8,
            """\"}","subject":"测试"}""".gbkBytes(),
        )
        val decoded = NgaGbkDecoder.decode(raw)
        assertTrue(decoded.contains(""""jdata":"{\"skw\": \"大巴"""))
        assertTrue(decoded.endsWith("""\"}","subject":"测试"}"""))
    }

    @Test
    fun preservesNormalGbkFieldsWithUtf8OverlapOrBackslashTrailByte() {
        // 猫 (C3 A8) is valid 2-byte UTF-8; 運 (DF 5C) and 黒 (FA 5C) end with 0x5C ('\').
        val json = """{"author":"猫","subject":"運黒版面镜像","content":"提到 \"jdata\":\"猫\" 不应误判","jdata":"運"}"""
        val decoded = NgaGbkDecoder.decode(json.gbkBytes())
        assertEquals(json, decoded)
    }

    @Test
    fun handlesSpacedKeysScriptWrapperAndJsonStringConvertFactory() {
        val raw = mixBytes(
            """window.script_muti_get_var_store={"jdata" : "{\"skw\": \"""".gbkBytes(),
            "手游评分版".utf8Bytes(),
            """\"}","title":"手机/页游讨论"};""".gbkBytes(),
        )
        val retrofit = Retrofit.Builder().baseUrl("https://bbs.nga.cn/").build()
        @Suppress("UNCHECKED_CAST")
        val converter = JsonStringConvertFactory.create()
            .responseBodyConverter(String::class.java, emptyArray(), retrofit) as retrofit2.Converter<ResponseBody, String>
        val decoded = converter.convert(ResponseBody.create(null, raw))!!
        assertTrue(decoded.contains(""""jdata" : "{\"skw\": \"手游评分版\"}""""))
        assertTrue(decoded.contains(""""title":"手机/页游讨论""""))
        assertFalse(decoded.contains("圽"))
    }
}
