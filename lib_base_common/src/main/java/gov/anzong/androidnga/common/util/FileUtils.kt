package gov.anzong.androidnga.common.util

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * @author yangyihang
 */
object FileUtils {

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
            NLog.print(e)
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
}
