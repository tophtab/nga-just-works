package gov.anzong.androidnga

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import gov.anzong.androidnga.common.util.ForumUtils
import java.io.File

/**
 * Created by liuboyu on 2015/8/25.
 */
object Utils {

    private const val DOMAIN = "bbs.ngacn.cc"

    @JvmStatic
    fun getNGAHost(): String = "${ForumUtils.getAvailableDomain()}/"

    @JvmStatic
    fun getNGADomain(): String = DOMAIN

    /**
     * 保存图片成功后，更新系统图库
     */
    @JvmStatic
    fun updateSystemGallery(context: Context?, file: File?) {
        if (context == null || file == null) return
        try { // 其次把文件插入到系统图库
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.insertImage(
                context.contentResolver,
                file.absolutePath,
                file.name,
                null,
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
        try {
            // 最后通知图库更新
            @Suppress("DEPRECATION")
            val intent = Intent(
                Intent.ACTION_MEDIA_SCANNER_SCAN_FILE,
                Uri.parse("file://${file.absolutePath}"),
            )
            intent.putExtra("is_system_broadcast", true)
            context.sendBroadcast(intent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
