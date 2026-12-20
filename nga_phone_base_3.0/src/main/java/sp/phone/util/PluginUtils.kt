package sp.phone.util

import android.content.Context
import android.os.Build
import dalvik.system.DexClassLoader
import gov.anzong.androidnga.base.util.ContextUtils
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipInputStream

/**
 * Created by Justwen on 2018/8/22.
 */
object PluginUtils {

    @JvmStatic
    fun createClassLoader(name: String?): ClassLoader {
        val context = ContextUtils.getContext()
        val extractFile = context.getFileStreamPath(name)
        val dexPath = extractFile.path
        val libPath = unzipLibraryFile(dexPath, extractFile.parent)
        val fileRelease = context.getDir("dex", Context.MODE_PRIVATE)
        return DexClassLoader(dexPath, fileRelease.absolutePath, libPath, context.classLoader)
    }

    @JvmStatic
    fun extractPlugin() {
        val context = ContextUtils.getContext()
        try {
            val fileNames = context.assets.list("plugin") ?: return
            for (file in fileNames) {
                val extractFile = context.getFileStreamPath(file)
                context.assets.open("plugin/$file").use { input ->
                    FileOutputStream(extractFile).use { fos ->
                        val buffer = ByteArray(1024)
                        var count: Int
                        while (input.read(buffer).also { count = it } > 0) {
                            fos.write(buffer, 0, count)
                        }
                        fos.flush()
                    }
                }
            }
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    @JvmStatic
    fun unzipLibraryFile(zipFile: String?, targetDir: String?): String? {
        if (zipFile == null) return null
        val builder = StringBuilder()
        val cpu = "/${Build.SUPPORTED_ABIS[0]}/"
        val buffer = 4096 // 这里缓冲区我们使用4KB，

        try {
            FileInputStream(zipFile).use { fis ->
                ZipInputStream(BufferedInputStream(fis)).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val data = ByteArray(buffer)
                        val strEntry = entry.name

                        if (strEntry.endsWith(".so") && strEntry.contains(cpu)) {
                            val entryFile = File("$targetDir$strEntry")
                            val entryDir = entryFile.parentFile
                            if (entryDir != null) {
                                if (!entryDir.exists()) {
                                    entryDir.mkdirs()
                                }
                                FileOutputStream(entryFile).use { fos ->
                                    BufferedOutputStream(fos, buffer).use { dest ->
                                        var count: Int
                                        while (zis.read(data, 0, buffer).also { count = it } != -1) {
                                            dest.write(data, 0, count)
                                        }
                                        dest.flush()
                                        builder.append(entryDir.absolutePath)
                                        builder.append(",")
                                    }
                                }
                            }
                        }
                        entry = zis.nextEntry
                    }
                    builder.deleteCharAt(builder.length - 1)
                    return builder.toString()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }
}
