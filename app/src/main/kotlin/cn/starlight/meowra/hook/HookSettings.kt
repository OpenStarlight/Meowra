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
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper

internal object HookSettings : XposedServiceHelper.OnServiceListener {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var settings: SharedPreferences
    private lateinit var pixivAction: String
    private var service: XposedService? = null
    var pixivEnabled by mutableStateOf(false)
        private set
    var pixivInScope by mutableStateOf(false)
        private set

    fun connect(context: Context) {
        pixivAction = context.getString(R.string.hook_pixiv_save)
        if (!::settings.isInitialized) {
            settings = context.getSharedPreferences("hooks", Context.MODE_PRIVATE)
            pixivEnabled = settings.getBoolean(PixivPackage, false)
            XposedServiceHelper.registerListener(this)
        }
        sync()
    }

    fun togglePixiv(enabled: Boolean) {
        pixivEnabled = enabled
        settings.edit { putBoolean(PixivPackage, enabled) }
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
                pixivInScope = false
            }
        }
    }

    private fun sync() {
        val connected = service ?: return
        pixivInScope = runCatching {
            val scoped = PixivPackage in connected.scope
            val enabled = pixivEnabled && scoped
            val remote = connected.getRemotePreferences("hooks")
            if (remote.getBoolean(PixivPackage, false) != enabled || remote.getString("pixiv_action", null) != pixivAction) {
                remote.edit {
                    putBoolean(PixivPackage, enabled)
                    putString("pixiv_action", pixivAction)
                }
            }
            scoped
        }.getOrDefault(false)
    }
}
