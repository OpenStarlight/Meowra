package cn.starlight.meowra.hook

import android.content.SharedPreferences
import android.util.Log
import cn.starlight.meowra.hook.pixiv.PixivHook
import cn.starlight.meowra.hook.pixiv.PixivPackage
import io.github.libxposed.api.XposedInterface.HookHandle
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam

class MeowraHook : XposedModule(), SharedPreferences.OnSharedPreferenceChangeListener {
    private var processName: String? = null
    private lateinit var loader: ClassLoader
    private var pixiv: HookHandle? = null

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        processName = param.processName
    }

    override fun onPackageReady(param: PackageReadyParam) {
        if (!param.isFirstPackage || param.packageName != processName || param.packageName != PixivPackage) return
        runCatching {
            loader = param.classLoader
            val settings = getRemotePreferences("hooks")
            settings.registerOnSharedPreferenceChangeListener(this)
            onSharedPreferenceChanged(settings, PixivPackage)
        }.onFailure { log(Log.WARN, "Meowra", "Could not read hook configuration", it) }
    }

    @Synchronized
    override fun onSharedPreferenceChanged(settings: SharedPreferences, key: String?) {
        if (key != null && key != PixivPackage) return
        runCatching {
            if (!settings.getBoolean(PixivPackage, false)) {
                pixiv?.unhook()
                pixiv = null
            } else if (pixiv == null) {
                pixiv = PixivHook.install(this, loader, settings)
            }
        }.onFailure { log(Log.WARN, "Meowra", "Could not hook into Pixiv", it) }
    }
}
