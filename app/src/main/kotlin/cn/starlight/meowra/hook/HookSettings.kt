package cn.starlight.meowra.hook

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import cn.starlight.meowra.R
import cn.starlight.meowra.hook.pixiv.PixivPackage
import cn.starlight.meowra.hook.quark.QuarkPackage
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper

internal object HookSettings : XposedServiceHelper.OnServiceListener {
    enum class Target(val packageName: String, val title: Int, val summary: Int, val actionKey: String, val action: Int) {
        Pixiv(PixivPackage, R.string.hook_pixiv, R.string.hook_pixiv_summary, "pixiv_action", R.string.hook_pixiv_save),
        Quark(QuarkPackage, R.string.hook_quark, R.string.hook_quark_summary, "quark_action", R.string.hook_quark_parse);

        var enabled by mutableStateOf(false)
        var inScope by mutableStateOf(false)
        lateinit var label: String
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var settings: SharedPreferences
    private var service: XposedService? = null
    val pixivEnabled get() = Target.Pixiv.enabled

    fun connect(context: Context) {
        for (target in Target.entries) target.label = context.getString(target.action)
        if (!::settings.isInitialized) {
            settings = context.getSharedPreferences("hooks", Context.MODE_PRIVATE)
            for (target in Target.entries) target.enabled = settings.getBoolean(target.packageName, false)
            XposedServiceHelper.registerListener(this)
        }
        sync()
    }

    fun toggle(target: Target, enabled: Boolean) {
        if (!target.inScope) return
        target.enabled = enabled
        settings.edit { putBoolean(target.packageName, enabled) }
        sync()
    }

    override fun onServiceBind(service: XposedService) {
        main.post {
            this.service = service
            sync()
        }
    }

    override fun onServiceDied(service: XposedService) {
        main.post {
            if (this.service === service) {
                this.service = null
                for (target in Target.entries) target.inScope = false
            }
        }
    }

    private fun sync() {
        val connected = service ?: return
        runCatching {
            val scope = connected.scope
            val remote = connected.getRemotePreferences("hooks")
            for (target in Target.entries) {
                target.inScope = target.packageName in scope
                val enabled = target.enabled && target.inScope
                if (remote.getBoolean(target.packageName, false) != enabled || remote.getString(target.actionKey, null) != target.label) {
                    remote.edit {
                        putBoolean(target.packageName, enabled)
                        putString(target.actionKey, target.label)
                    }
                }
            }
        }.onFailure {
            for (target in Target.entries) target.inScope = false
        }
    }
}
