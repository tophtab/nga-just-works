package sp.phone.util

import java.security.MessageDigest
import java.security.NoSuchAlgorithmException

object MD5Util {

    @JvmStatic
    fun MD5(plainText: String?): String {
        val text = plainText ?: return ""
        val buf = StringBuffer("")
        try {
            val md = MessageDigest.getInstance("MD5")
            md.update(text.toByteArray())
            val b = md.digest()
            for (byte in b) {
                var i = byte.toInt()
                if (i < 0) i += 256
                if (i < 16) {
                    buf.append("0")
                }
                buf.append(Integer.toHexString(i))
            }
        } catch (e: NoSuchAlgorithmException) {
            e.printStackTrace()
        }
        return buf.toString()
    }
}
