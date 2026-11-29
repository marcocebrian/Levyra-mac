package com.luc4n3x.levyra.desktop.app

import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

internal object MacDeepLinks {
    private val pending = AtomicReference<String?>(null)
    private val requestFlow = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val requests: SharedFlow<String> = requestFlow.asSharedFlow()

    fun install() {
        if (!DesktopPlatform.isMac) return
        runCatching {
            val applicationClass = Class.forName("com.apple.eawt.Application")
            val application = applicationClass.getMethod("getApplication").invoke(null)
            val handlerClass = Class.forName("java.awt.desktop.OpenURIHandler")
            val eventClass = Class.forName("java.awt.desktop.OpenURIEvent")
            val getUri = eventClass.getMethod("getURI")
            val handler = Proxy.newProxyInstance(
                handlerClass.classLoader,
                arrayOf(handlerClass)
            ) { _, method, arguments ->
                if (method.name == "openURI") {
                    val url = getUri.invoke(arguments?.firstOrNull()).toString()
                    dispatch(url)
                }
                null
            }
            applicationClass.getMethod("setOpenURIHandler", handlerClass).invoke(application, handler)
        }.onFailure {
            System.getLogger("Levyra.macOS").log(System.Logger.Level.DEBUG, "macOS URI handler unavailable", it)
        }
    }

    fun dispatch(raw: String) {
        if (raw.isBlank()) return
        pending.set(raw)
        requestFlow.tryEmit(raw)
    }

    fun consumePending(): String? = pending.getAndSet(null)
}
