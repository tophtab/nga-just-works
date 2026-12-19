package com.justwen.androidnga.base.router

import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight explicit service registry replacing ARouter IProvider reflective lookup.
 * Zero reflection, zero annotation processing, R8-safe.
 */
object ServiceRegistry {

    private val services = ConcurrentHashMap<Class<*>, Any>()

    @JvmStatic
    fun <T : Any> register(serviceClass: Class<T>, implementation: T) {
        services[serviceClass] = implementation
    }

    inline fun <reified T : Any> register(implementation: T) {
        register(T::class.java, implementation)
    }

    @JvmStatic
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> getOrNull(serviceClass: Class<T>): T? = services[serviceClass] as? T

    @JvmStatic
    fun <T : Any> get(serviceClass: Class<T>): T =
        getOrNull(serviceClass)
            ?: error("Service not registered: ${serviceClass.name}")

    inline fun <reified T : Any> getOrNull(): T? = getOrNull(T::class.java)

    inline fun <reified T : Any> get(): T = get(T::class.java)
}
