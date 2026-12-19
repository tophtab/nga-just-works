package gov.anzong.androidnga.common.util

object ReflectUtils {

    @JvmStatic
    fun invokeMethod(
        clz: Class<*>,
        obj: Any?,
        methodName: String,
        parameterTypes: Array<Class<*>>?,
        params: Array<Any?>?
    ): Any? {
        try {
            val method = if (parameterTypes != null) {
                clz.getDeclaredMethod(methodName, *parameterTypes)
            } else {
                clz.getDeclaredMethod(methodName)
            }
            method.isAccessible = true
            return if (params != null) {
                method.invoke(obj, *params)
            } else {
                method.invoke(obj)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }

    @JvmStatic
    fun invokeMethod(clz: Class<*>, obj: Any?, methodName: String): Any? {
        return invokeMethod(clz, obj, methodName, null, null)
    }

    @JvmStatic
    fun invokeMethod(clz: Class<*>, methodName: String): Any? {
        return invokeMethod(clz, null, methodName, null, null)
    }
}
