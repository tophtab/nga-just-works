package com.justwen.androidnga.base.network.retrofit.converter

import gov.anzong.androidnga.base.logger.Logger
import okhttp3.ResponseBody
import org.apache.commons.io.IOUtils
import retrofit2.Converter
import retrofit2.Retrofit
import java.io.IOException
import java.lang.reflect.Type

/**
 * Created by Justwen on 2017/10/10.
 */
class JsonStringConvertFactory : Converter.Factory() {

    override fun responseBodyConverter(
        type: Type,
        annotations: Array<out Annotation>,
        retrofit: Retrofit,
    ): Converter<ResponseBody, *>? {
        if (type == String::class.java) {
            return JsonStringConverter
        }
        return super.responseBodyConverter(type, annotations, retrofit)
    }

    private object JsonStringConverter : Converter<ResponseBody, String> {

        override fun convert(responseBody: ResponseBody): String {
            return try {
                responseBody.byteStream().use { inputStream ->
                    val body = IOUtils.toString(inputStream, "GBK")
                    Logger.d(body)
                    body
                }
            } catch (e: IOException) {
                ""
            }
        }
    }

    companion object {
        @JvmStatic
        fun create(): JsonStringConvertFactory = JsonStringConvertFactory()
    }
}
