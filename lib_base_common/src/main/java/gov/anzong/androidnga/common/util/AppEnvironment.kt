package gov.anzong.androidnga.common.util

import android.os.Environment

object AppEnvironment {

    @Suppress("DEPRECATION")
    @JvmStatic
    fun getExternalStoragePictureDirectory(): String {
        return Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES).absolutePath
    }
}
