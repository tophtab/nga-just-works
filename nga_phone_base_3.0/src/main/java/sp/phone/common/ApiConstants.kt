package sp.phone.common

object ApiConstants {

    /**
     * 板块图标。经 Coil 直接加载，不走解码链，因此 `NgaImageHost.normalizeLegacyHosts` 碰不到它，
     * 必须写对域名。
     *
     * 路径族在 `img4` 上（同表情），不是 `/attachments/`，故不能用附件主机——
     * 见 `NgaImageHost` 类注释。2026-08-06 实测 http/https 均 200。
     */
    const val URL_BOARD_ICON: String = "https://img4.nga.cn/ngabbs/nga_classic/f/app/%s.png"

    /**
     * 合集板块（stid）图标，同样经 Coil 直接加载。
     *
     * 2026-08-06 实测 200（取 `assets/board_list.json` 里的真实 stid 复测五个，
     * 返回体 2.4–3.1KB 的 PNG，各不相同）。
     *
     * 验证这条时别拿 1、2、100 之类的小数字当 stid——真实 stid 是 8 位数，
     * 小数字一律 404（那是「无此合集」，不是「路径已废」），足以把人误导成域名换了也没用。
     */
    const val URL_BOARD_ICON_STID: String = "https://img4.nga.cn/proxy/cache_attach/ficon/%sv.png"

    const val NGA_NOTIFICATION_TYPE_TOPIC_REPLY: Int = 1

    const val NGA_NOTIFICATION_TYPE_REPLY_REPLY: Int = 2

    const val NGA_NOTIFICATION_TYPE_TOPIC_COMMENT: Int = 3

    const val NGA_NOTIFICATION_TYPE_REPLY_COMMENT: Int = 4

    const val NGA_NOTIFICATION_TYPE_TOPIC_AT: Int = 7

    const val NGA_NOTIFICATION_TYPE_REPLY_AT: Int = 8

    const val NGA_NOTIFICATION_TYPE_NEW_MESSAGE: Int = 10

    const val NGA_NOTIFICATION_TYPE_MESSAGE_REPLY: Int = 11

    const val MASK_FONT_RED: Int = 1

    const val MASK_FONT_BLUE: Int = 2

    const val MASK_FONT_GREEN: Int = 4

    const val MASK_FONT_ORANGE: Int = 8

    const val MASK_FONT_SILVER: Int = 16

    const val MASK_FONT_BOLD: Int = 32

    const val MASK_FONT_ITALIC: Int = 64

    const val MASK_FONT_UNDERLINE: Int = 128

    // 主题被锁定 2^10
    const val MASK_TYPE_LOCK: Int = 1024

    // 主题中有附件 2^13
    const val MASK_TYPE_ATTACHMENT: Int = 8192

    // 合集 2^15
    const val MASK_TYPE_ASSEMBLE: Int = 32768
}
