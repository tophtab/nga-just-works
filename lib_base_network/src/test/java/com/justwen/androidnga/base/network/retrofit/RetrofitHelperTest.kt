package com.justwen.androidnga.base.network.retrofit

import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import java.util.concurrent.TimeUnit

class RetrofitHelperTest {

    @Test
    fun createRetrofitAndBuilderShareBasePoolAndDispatcherWithoutCrossPollution() {
        val helper = RetrofitHelper("https://bbs.nga.cn/")

        val r1 = helper.createRetrofit()
        val r2 = helper.createRetrofit("https://ngabbs.com/")
        val baseClient1 = r1.callFactory() as OkHttpClient
        val baseClient2 = r2.callFactory() as OkHttpClient
        assertSame(baseClient1, baseClient2)
        assertEquals(3, baseClient1.interceptors().size)
        assertEquals(1, baseClient1.networkInterceptors().size)

        val uploadBuilder = helper.createOkHttpClientBuilder().connectTimeout(5, TimeUnit.MINUTES)
        val uploadClient = helper.createRetrofit(uploadBuilder).callFactory() as OkHttpClient
        val otherDerived = helper.createOkHttpClientBuilder().build()

        assertNotSame(baseClient1, uploadClient)
        assertNotSame(baseClient1, otherDerived)
        assertSame(baseClient1.connectionPool(), uploadClient.connectionPool())
        assertSame(baseClient1.dispatcher(), uploadClient.dispatcher())
        assertSame(baseClient1.connectionPool(), otherDerived.connectionPool())
        assertSame(baseClient1.dispatcher(), otherDerived.dispatcher())

        assertEquals(300_000, uploadClient.connectTimeoutMillis())
        assertNotEquals(300_000, baseClient1.connectTimeoutMillis())
        assertEquals(baseClient1.connectTimeoutMillis(), otherDerived.connectTimeoutMillis())
        assertEquals(3, uploadClient.interceptors().size)
        assertEquals(1, uploadClient.networkInterceptors().size)
        assertEquals(3, otherDerived.interceptors().size)
        assertEquals(1, otherDerived.networkInterceptors().size)
    }

    @Test
    fun retrofitHelperPoolIsIsolatedFromNgaTransportPrimitives() {
        val helper = RetrofitHelper("https://bbs.nga.cn/")
        val helperClient = helper.createRetrofit().callFactory() as OkHttpClient
        val isolatedClient = NgaTransportPrimitives.newIsolatedClient()

        assertNotSame(helperClient.connectionPool(), isolatedClient.connectionPool())
        assertNotSame(helperClient.dispatcher(), isolatedClient.dispatcher())
    }
}
