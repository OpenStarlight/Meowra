package cn.starlight.meowra.hook

import android.content.SharedPreferences
import android.util.Log
import cn.starlight.meowra.hook.pixiv.PixivHook
import cn.starlight.meowra.hook.pixiv.PixivPackage
import cn.starlight.meowra.hook.quark.QuarkHook
import cn.starlight.meowra.hook.quark.QuarkPackage
import io.github.libxposed.api.XposedInterface.HookHandle
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam

class MeowraHook : XposedModule(), SharedPreferences.OnSharedPreferenceChangeListener {
    private var processName: String? = null
    private lateinit var loader: ClassLoader
    private var handle: HookHandle? = null

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        processName = param.processName
    }

    override fun onPackageReady(param: PackageReadyParam) {
        if (!param.isFirstPackage || param.packageName != processName) return
        if (param.packageName != PixivPackage && param.packageName != QuarkPackage) return
        runCatching {
            loader = param.classLoader
            val settings = getRemotePreferences("hooks")
            settings.registerOnSharedPreferenceChangeListener(this)
            onSharedPreferenceChanged(settings, param.packageName)
        }.onFailure { log(Log.WARN, "Meowra", "Could not read hook configuration", it) }
    }

    @Synchronized
    override fun onSharedPreferenceChanged(settings: SharedPreferences, key: String?) {
        val target = processName ?: return
        if (key != null && key != target) return
        runCatching {
            if (!settings.getBoolean(target, false)) {
                handle?.unhook()
                handle = null
            } else if (handle == null) {
                handle = when (target) {
                    PixivPackage -> PixivHook.install(this, loader, settings)
                    QuarkPackage -> QuarkHook.install(this, settings)
                    else -> return
                }
            }
        }.onFailure { log(Log.WARN, "Meowra", "Could not enable hook for $target", it) }
    }
}
