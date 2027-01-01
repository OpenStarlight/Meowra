package cn.starlight.meowra

import android.app.Application
import android.content.Context
import cn.starlight.meowra.gallery.storage.RootAccess

class MeowraApplication : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        // 加载失败不捕获异常，我们需要原生库才能继续运行
        System.loadLibrary("meowra")
        RootAccess.initialize(base.applicationInfo.nativeLibraryDir)
    }
}
