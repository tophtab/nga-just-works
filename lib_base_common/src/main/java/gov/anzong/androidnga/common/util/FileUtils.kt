package gov.anzong.androidnga.common.util

import gov.anzong.androidnga.base.util.ContextUtils
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * @author yangyihang
 */
object FileUtils {

    @JvmStatic
    fun readAssetToString(path: String): String {
        val assetManager = ContextUtils.getContext().assets
        return try {
            assetManager.open(path).use { inputStream ->
                val length = inputStream.available()
                val buffer = ByteArray(length)
                inputStream.read(buffer)
                String(buffer, StandardCharsets.UTF_8)
            }
        } catch (e: IOException) {
            e.printStackTrace()
            ""
        }
    }

    @JvmStatic
    fun zipFiles(scrPath: String, destPath: String): Boolean {
        val destFile = File(destPath)
        destFile.parentFile?.mkdirs()
        try {
            ZipOutputStream(FileOutputStream(destFile.absolutePath)).use { outZip ->
                // 压缩
                zipFiles(scrPath, null, outZip)
                return true
            }
        } catch (e: IOException) {
            LogUtils.print(e)
        }
        return false
    }

    @Throws(IOException::class)
    private fun zipFiles(srcPath: String, destZipPath: String?, zos: ZipOutputStream?) {
        if (zos == null) {
            return
        }
        val prefix = destZipPath ?: ""
        val scrFile = File(srcPath)
        val fileName = scrFile.name
        if (scrFile.isFile) {
            FileInputStream(scrFile).use { inputStream ->
                val zipEntry = ZipEntry(prefix + fileName)
                zos.putNextEntry(zipEntry)
                val buffer = ByteArray(1024)
                var len: Int
                while (inputStream.read(buffer).also { len = it } != -1) {
                    zos.write(buffer, 0, len)
                }
                zos.closeEntry()
            }
        } else {
            // 文件夹
            val fileList = scrFile.list() ?: return
            val currentZipDir = prefix + fileName + File.separator
            val zipEntry = ZipEntry(currentZipDir)
            zos.putNextEntry(zipEntry)
            zos.closeEntry()
            // 子文件和递归
            for (child in fileList) {
                zipFiles(srcPath + File.separator + child, currentZipDir, zos)
            }
        }
    }

    @JvmStatic
    fun unzip(scrZip: String, destPath: String) {
        try {
            ZipInputStream(FileInputStream(File(scrZip))).use { zis ->
                ZipFile(scrZip).use { zipFile ->
                    var zipEntry: ZipEntry?
                    while (zis.nextEntry.also { zipEntry = it } != null) {
                        val entry = zipEntry!!
                        val outputPath = destPath + File.separator + entry.name
                        val outputFile = File(outputPath)
                        if (entry.isDirectory) {
                            outputFile.mkdirs()
                        } else {
                            val buffer = ByteArray(1024)
                            FileOutputStream(outputFile).use { os ->
                                // 通过ZipFile的getInputStream方法拿到具体的ZipEntry的输入流
                                zipFile.getInputStream(entry).use { inputStream ->
                                    var len: Int
                                    while (inputStream.read(buffer).also { len = it } != -1) {
                                        os.write(buffer, 0, len)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: IOException) {
            LogUtils.print(e)
        }
    }
}
