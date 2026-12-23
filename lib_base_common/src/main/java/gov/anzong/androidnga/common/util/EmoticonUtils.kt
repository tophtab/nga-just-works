package gov.anzong.androidnga.common.util

import org.apache.commons.io.FilenameUtils

/**
 * Created by Justwen on 2018/6/8.
 */
object EmoticonUtils {

    /** Article CSS applies the user's width setting only to the two AC families. */
    fun usesConfiguredWidth(assetPath: String?): Boolean {
        return assetPath != null && (assetPath.startsWith("ac/") || assetPath.startsWith("a2/"))
    }

    val EMOTICON_LABEL: Array<Array<String>> = arrayOf(
        arrayOf("ac", "AC娘"),
        arrayOf("a2", "新版AC娘"),
        arrayOf("ng", "NG娘"),
        arrayOf("pg", "企鹅"),
        arrayOf("pst", "潘斯特"),
        arrayOf("dt", "外域三人组"),
    )

    val EMOTICON_URL: Array<Array<Array<String>>> = arrayOf(
        arrayOf(
            arrayOf("blink", "ac0.png"),
            arrayOf("goodjob", "ac1.png"),
            arrayOf("上", "ac2.png"),
            arrayOf("中枪", "ac3.png"),
            arrayOf("偷笑", "ac4.png"),
            arrayOf("冷", "ac5.png"),
            arrayOf("凌乱", "ac6.png"),
            arrayOf("吓", "ac8.png"),
            arrayOf("吻", "ac9.png"),
            arrayOf("呆", "ac10.png"),
            arrayOf("咦", "ac11.png"),
            arrayOf("哦", "ac12.png"),
            arrayOf("哭", "ac13.png"),
            arrayOf("哭1", "ac14.png"),
            arrayOf("哭笑", "ac15.png"),
            arrayOf("喘", "ac17.png"),
            arrayOf("心", "ac23.png"),
            arrayOf("囧", "ac21.png"),
            arrayOf("晕", "ac33.png"),
            arrayOf("汗", "ac34.png"),
            arrayOf("瞎", "ac35.png"),
            arrayOf("羞", "ac36.png"),
            arrayOf("羡慕", "ac37.png"),
            arrayOf("委屈", "ac22.png"),
            arrayOf("忧伤", "ac24.png"),
            arrayOf("怒", "ac25.png"),
            arrayOf("怕", "ac26.png"),
            arrayOf("惊", "ac27.png"),
            arrayOf("愁", "ac28.png"),
            arrayOf("抓狂", "ac29.png"),
            arrayOf("哼", "ac16.png"),
            arrayOf("喷", "ac18.png"),
            arrayOf("嘲笑", "ac19.png"),
            arrayOf("嘲笑1", "ac20.png"),
            arrayOf("抠鼻", "ac30.png"),
            arrayOf("无语", "ac32.png"),
            arrayOf("衰", "ac40.png"),
            arrayOf("黑枪", "ac44.png"),
            arrayOf("花痴", "ac38.png"),
            arrayOf("闪光", "ac43.png"),
            arrayOf("擦汗", "ac31.png"),
            arrayOf("茶", "ac39.png"),
            arrayOf("计划通", "ac41.png"),
            arrayOf("反对", "ac7.png"),
            arrayOf("赞同", "ac42.png"),
        ),
        // 论坛新版AC娘
        arrayOf(
            arrayOf("goodjob", "a2_02.png"),
            arrayOf("诶嘿", "a2_05.png"),
            arrayOf("偷笑", "a2_03.png"),
            arrayOf("怒", "a2_04.png"),
            arrayOf("笑", "a2_07.png"),
            arrayOf("那个…", "a2_08.png"),
            arrayOf("哦嗬嗬嗬", "a2_09.png"),
            arrayOf("舔", "a2_10.png"),
            arrayOf("鬼脸", "a2_14.png"),
            arrayOf("冷", "a2_16.png"),
            arrayOf("大哭", "a2_15.png"),
            arrayOf("哭", "a2_17.png"),
            arrayOf("恨", "a2_21.png"),
            arrayOf("中枪", "a2_23.png"),
            arrayOf("囧", "a2_24.png"),
            arrayOf("你看看你", "a2_25.png"),
            arrayOf("doge", "a2_27.png"),
            arrayOf("自戳双目", "a2_28.png"),
            arrayOf("偷吃", "a2_30.png"),
            arrayOf("冷笑", "a2_31.png"),
            arrayOf("壁咚", "a2_32.png"),
            arrayOf("不活了", "a2_33.png"),
            arrayOf("不明觉厉", "a2_36.png"),
            arrayOf("是在下输了", "a2_51.png"),
            arrayOf("你为猴这么", "a2_53.png"),
            arrayOf("干杯", "a2_54.png"),
            arrayOf("干杯2", "a2_55.png"),
            arrayOf("异议", "a2_47.png"),
            arrayOf("认真", "a2_48.png"),
            arrayOf("你已经死了", "a2_45.png"),
            arrayOf("你这种人…", "a2_49.png"),
            arrayOf("妮可妮可妮", "a2_18.png"),
            arrayOf("惊", "a2_19.png"),
            arrayOf("抢镜头", "a2_52.png"),
            arrayOf("yes", "a2_26.png"),
            arrayOf("有何贵干", "a2_11.png"),
            arrayOf("病娇", "a2_12.png"),
            arrayOf("lucky", "a2_13.png"),
            arrayOf("poi", "a2_20.png"),
            arrayOf("囧2", "a2_22.png"),
            arrayOf("威吓", "a2_42.png"),
            arrayOf("jojo立", "a2_37.png"),
            arrayOf("jojo立2", "a2_38.png"),
            arrayOf("jojo立3", "a2_39.png"),
            arrayOf("jojo立4", "a2_41.png"),
            arrayOf("jojo立5", "a2_40.png"),
        ),
        // NG娘
        arrayOf(
            arrayOf("呲牙笑", "ng_1.png"),
            arrayOf("奸笑", "ng_2.png"),
            arrayOf("问号", "ng_3.png"),
            arrayOf("茶", "ng_4.png"),
            arrayOf("笑指", "ng_5.png"),
            arrayOf("燃尽", "ng_6.png"),
            arrayOf("晕", "ng_7.png"),
            arrayOf("扇笑", "ng_8.png"),
            arrayOf("寄", "ng_9.png"),
            arrayOf("别急", "ng_10.png"),
            arrayOf("doge", "ng_11.png"),
            arrayOf("丧", "ng_12.png"),
            arrayOf("汗", "ng_13.png"),
            arrayOf("叹气", "ng_15.png"),
            arrayOf("吃饼", "ng_16.png"),
            arrayOf("吃瓜", "ng_17.png"),
            arrayOf("吐舌", "ng_18.png"),
            arrayOf("哭", "ng_19.png"),
            arrayOf("喘", "ng_20.png"),
            arrayOf("心", "ng_21.png"),
            arrayOf("喷", "ng_22.png"),
            arrayOf("困", "ng_24.png"),
            arrayOf("大哭", "ng_25.png"),
            arrayOf("大惊", "ng_26.png"),
            arrayOf("害怕", "ng_27.png"),
            arrayOf("惊", "ng_28.png"),
            arrayOf("暴怒", "ng_30.png"),
            arrayOf("气愤", "ng_31.png"),
            arrayOf("热", "ng_32.png"),
            arrayOf("瓜不熟", "ng_33.png"),
            arrayOf("瞎", "ng_34.png"),
            arrayOf("色", "ng_35.png"),
            arrayOf("斜眼", "ng_37.png"),
            arrayOf("问号大", "ng_38.png"),
        ),
        // 企鹅
        arrayOf(
            arrayOf("战斗力", "pg01.png"),
            arrayOf("哈啤", "pg02.png"),
            arrayOf("满分", "pg03.png"),
            arrayOf("衰", "pg04.png"),
            arrayOf("拒绝", "pg05.png"),
            arrayOf("心", "pg06.png"),
            arrayOf("严肃", "pg07.png"),
            arrayOf("吃瓜", "pg08.png"),
            arrayOf("嘣", "pg09.png"),
            arrayOf("嘣2", "pg10.png"),
            arrayOf("冻", "pg11.png"),
            arrayOf("谢", "pg12.png"),
            arrayOf("哭", "pg13.png"),
            arrayOf("响指", "pg14.png"),
            arrayOf("转身", "pg15.png"),
        ),
        // 潘斯特
        arrayOf(
            arrayOf("举手", "pt00.png"),
            arrayOf("亲", "pt01.png"),
            arrayOf("偷笑", "pt02.png"),
            arrayOf("偷笑2", "pt03.png"),
            arrayOf("偷笑3", "pt04.png"),
            arrayOf("傻眼", "pt05.png"),
            arrayOf("傻眼2", "pt06.png"),
            arrayOf("兔子", "pt07.png"),
            arrayOf("发光", "pt08.png"),
            arrayOf("呆", "pt09.png"),
            arrayOf("呆2", "pt10.png"),
            arrayOf("呆3", "pt11.png"),
            arrayOf("呕", "pt12.png"),
            arrayOf("呵欠", "pt13.png"),
            arrayOf("哭", "pt14.png"),
            arrayOf("哭2", "pt15.png"),
            arrayOf("哭3", "pt16.png"),
            arrayOf("嘲笑", "pt17.png"),
            arrayOf("基", "pt18.png"),
            arrayOf("宅", "pt19.png"),
            arrayOf("安慰", "pt20.png"),
            arrayOf("幸福", "pt21.png"),
            arrayOf("开心", "pt22.png"),
            arrayOf("开心2", "pt23.png"),
            arrayOf("开心3", "pt24.png"),
            arrayOf("怀疑", "pt25.png"),
            arrayOf("怒", "pt26.png"),
            arrayOf("怒2", "pt27.png"),
            arrayOf("怨", "pt28.png"),
            arrayOf("惊吓", "pt29.png"),
            arrayOf("惊吓2", "pt30.png"),
            arrayOf("惊呆", "pt31.png"),
            arrayOf("惊呆2", "pt32.png"),
            arrayOf("惊呆3", "pt33.png"),
            arrayOf("惨", "pt34.png"),
            arrayOf("斜眼", "pt35.png"),
            arrayOf("晕", "pt36.png"),
            arrayOf("汗", "pt37.png"),
            arrayOf("泪", "pt38.png"),
            arrayOf("泪2", "pt39.png"),
            arrayOf("泪3", "pt40.png"),
            arrayOf("泪4", "pt41.png"),
            arrayOf("满足", "pt42.png"),
            arrayOf("满足2", "pt43.png"),
            arrayOf("火星", "pt44.png"),
            arrayOf("牙疼", "pt45.png"),
            arrayOf("电击", "pt46.png"),
            arrayOf("看戏", "pt47.png"),
            arrayOf("眼袋", "pt48.png"),
            arrayOf("眼镜", "pt49.png"),
            arrayOf("笑而不语", "pt50.png"),
            arrayOf("紧张", "pt51.png"),
            arrayOf("美味", "pt52.png"),
            arrayOf("背", "pt53.png"),
            arrayOf("脸红", "pt54.png"),
            arrayOf("脸红2", "pt55.png"),
            arrayOf("腐", "pt56.png"),
            arrayOf("星星眼", "pt57.png"),
            arrayOf("谢", "pt58.png"),
            arrayOf("醉", "pt59.png"),
            arrayOf("闷", "pt60.png"),
            arrayOf("闷2", "pt61.png"),
            arrayOf("音乐", "pt62.png"),
            arrayOf("黑脸", "pt63.png"),
            arrayOf("鼻血", "pt64.png"),
        ),
        // yixia dt 外域三人组
        arrayOf(
            arrayOf("ROLL", "dt01.png"),
            arrayOf("上", "dt02.png"),
            arrayOf("傲娇", "dt03.png"),
            arrayOf("叉出去", "dt04.png"),
            arrayOf("发光", "dt05.png"),
            arrayOf("呵欠", "dt06.png"),
            arrayOf("哭", "dt07.png"),
            arrayOf("啃古头", "dt08.png"),
            arrayOf("嘲笑", "dt09.png"),
            arrayOf("心", "dt10.png"),
            arrayOf("怒", "dt11.png"),
            arrayOf("怒2", "dt12.png"),
            arrayOf("怨", "dt13.png"),
            arrayOf("惊", "dt14.png"),
            arrayOf("惊2", "dt15.png"),
            arrayOf("无语", "dt16.png"),
            arrayOf("星星眼", "dt17.png"),
            arrayOf("星星眼2", "dt18.png"),
            arrayOf("晕", "dt19.png"),
            arrayOf("注意", "dt20.png"),
            arrayOf("注意2", "dt21.png"),
            arrayOf("泪", "dt22.png"),
            arrayOf("泪2", "dt23.png"),
            arrayOf("烧", "dt24.png"),
            arrayOf("笑", "dt25.png"),
            arrayOf("笑2", "dt26.png"),
            arrayOf("笑3", "dt27.png"),
            arrayOf("脸红", "dt28.png"),
            arrayOf("药", "dt29.png"),
            arrayOf("衰", "dt30.png"),
            arrayOf("鄙视", "dt31.png"),
            arrayOf("闲", "dt32.png"),
            arrayOf("黑脸", "dt33.png"),
        ),
    )

    /**
     * Resolves a BBCode category/name to its bundled asset path, or null if unknown.
     * Uses the built-in tuples, never the user's display-order indices or URL lookup.
     */
    fun resolveAssetPath(category: String?, name: String?): String? {
        if (category == null || name == null) return null
        for (c in EMOTICON_LABEL.indices) {
            val canonicalCategory = EMOTICON_LABEL[c][0]
            if (canonicalCategory.equals(category, ignoreCase = true)) {
                for (emoticon in EMOTICON_URL[c]) {
                    if (emoticon[0].equals(name, ignoreCase = true)) {
                        return "$canonicalCategory/${emoticon[1]}"
                    }
                }
                return null
            }
        }
        return null
    }

    fun getPathByURI(uri: String?): String? {
        for (category in EMOTICON_URL.indices) {
            for (index in EMOTICON_URL[category].indices) {
                if (EMOTICON_URL[category][index][0] == uri) {
                    return getFilePath(category, index)
                }
            }
        }
        return null
    }

    /**
     * 返回某个分类的图片文件名数组，即 `EMOTICON_URL[category]` 的第 1 列。
     *
     * 文件名在分类内唯一（见 `EmoticonUtilsContractTest`），因此被用作表情自定义
     * 顺序的稳定标识。注意不要参照 [getFilePath] 去读第 0 列——那里读的是表情名，
     * 是一处历史遗留问题。
     *
     * @return 分类下标越界时返回空数组
     */
    fun getFileNames(category: Int): Array<String> {
        if (category < 0 || category >= EMOTICON_URL.size) {
            return emptyArray()
        }
        val emoticons = EMOTICON_URL[category]
        return Array(emoticons.size) { i -> emoticons[i][1] }
    }

    private fun getFilePath(category: Int, position: Int): String {
        val httpUri = EMOTICON_URL[category][position][0]
        return "${EMOTICON_LABEL[category][0]}/${FilenameUtils.getName(httpUri)}"
    }
}
