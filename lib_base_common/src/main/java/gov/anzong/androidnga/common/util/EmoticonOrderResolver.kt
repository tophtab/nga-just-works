package gov.anzong.androidnga.common.util

/**
 * 表情自定义顺序的纯逻辑层。
 *
 * 自定义顺序以「对内置表情列表的下标排列」表示：`order[i] == j` 表示面板第 i 格
 * 显示内置列表中的第 j 项。[EmoticonUtils.EMOTICON_URL] 始终保持只读，用户偏好
 * 不写回该静态常量。
 *
 * 本类不依赖任何 Android 类，可在 host JVM 上直接单元测试。请勿在此引用
 * `PreferenceUtils`——它的静态初始化需要 Application Context。
 */
object EmoticonOrderResolver {

    /**
     * 把持久化的文件名顺序解析为对 [defaultFileNames] 的下标排列。
     *
     * 合并规则（应对应用升级导致的表情增删）：
     * - 已保存但内置列表中不存在的表情（官方已移除）：忽略；
     * - 内置列表中存在但未保存的表情（官方新增）：追加到末尾，彼此保持内置相对顺序；
     * - 保存的顺序中出现重复项：只保留首次出现的位置。
     *
     * @return 恒为 `0..n-1` 的完整排列，长度等于 `defaultFileNames.size`
     */
    @JvmStatic
    fun resolve(defaultFileNames: Array<String>?, savedFileNames: List<String?>?): IntArray {
        if (defaultFileNames == null) {
            return IntArray(0)
        }
        val size = defaultFileNames.size
        val result = IntArray(size)
        val used = BooleanArray(size)
        var cursor = 0

        if (!savedFileNames.isNullOrEmpty()) {
            val indexOfFileName = HashMap<String, Int>(size)
            for (i in 0 until size) {
                // 内置列表内文件名唯一，见 EmoticonUtilsContractTest。
                indexOfFileName[defaultFileNames[i]] = i
            }
            for (fileName in savedFileNames) {
                val index = indexOfFileName[fileName]
                if (index == null || used[index]) {
                    // 已被官方移除，或保存数据里的重复项。
                    continue
                }
                used[index] = true
                result[cursor++] = index
            }
        }

        // 官方新增的表情追加到末尾，并保持内置列表中的相对顺序。
        var i = 0
        while (i < size && cursor < size) {
            if (!used[i]) {
                result[cursor++] = i
            }
            i++
        }
        return result
    }

    /**
     * 把下标排列还原为文件名列表，用于持久化。
     *
     * 越界下标会被跳过，保证本方法不会因损坏数据抛异常。
     */
    @JvmStatic
    fun toFileNames(defaultFileNames: Array<String>?, order: IntArray?): MutableList<String> {
        val fileNames = ArrayList<String>()
        if (defaultFileNames == null || order == null) {
            return fileNames
        }
        for (index in order) {
            if (index >= 0 && index < defaultFileNames.size) {
                fileNames.add(defaultFileNames[index])
            }
        }
        return fileNames
    }

    /**
     * 拖拽移动：把 [from] 处的元素取出后插入到 [to] 处。
     *
     * 语义与 `ItemTouchHelper.Callback#onMove` 一致，是「移除再插入」而非「交换」，
     * 只有这样连续拖过多个位置时中间元素的让位动画才正确。
     *
     * @return 新数组；入参非法时返回原数组的副本
     */
    @JvmStatic
    fun move(order: IntArray?, from: Int, to: Int): IntArray {
        if (order == null) {
            return IntArray(0)
        }
        val result = order.clone()
        if (from == to || from < 0 || to < 0 || from >= result.size || to >= result.size) {
            return result
        }
        val moved = result[from]
        if (from < to) {
            System.arraycopy(result, from + 1, result, from, to - from)
        } else {
            System.arraycopy(result, to, result, to + 1, from - to)
        }
        result[to] = moved
        return result
    }

    /**
     * 判断下标排列是否等于内置顺序。
     *
     * 用于「未自定义就不落盘」：等于内置顺序时删除偏好项而不是写入一份冗余数据。
     */
    @JvmStatic
    fun isDefaultOrder(order: IntArray?): Boolean {
        if (order == null) {
            return true
        }
        for (i in order.indices) {
            if (order[i] != i) {
                return false
            }
        }
        return true
    }
}
