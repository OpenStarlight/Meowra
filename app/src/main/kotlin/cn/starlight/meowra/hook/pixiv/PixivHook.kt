package cn.starlight.meowra.hook.pixiv

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.content.DialogInterface
import android.content.Intent
import android.content.SharedPreferences
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.ListView
import android.widget.TextView
import androidx.core.view.allViews
import io.github.libxposed.api.XposedInterface.HookHandle
import io.github.libxposed.api.XposedModule

internal const val PixivPackage = "jp.pxv.android"

private val saveLabels = setOf("Save image", "画像を保存", "保存画像", "儲存圖片", "이미지를 저장", "บันทึกรูปภาพ", "Simpan gambar")

internal fun pixivSaveIndex(titles: List<String>, localTitle: String?): Int? =
    titles.indices.singleOrNull { titles[it] == localTitle || titles[it] in saveLabels }

internal object PixivHook {
    fun install(module: XposedModule, loader: ClassLoader, settings: SharedPreferences): HookHandle =
        module.hook(Dialog::class.java.getMethod("show")).intercept { chain ->
            val result = chain.proceed()
            runCatching {
                val dialog = chain.thisObject as Dialog
                if (settings.getBoolean(PixivPackage, false) && dialog.isShowing) {
                    addSaveAction(dialog, module, loader, settings)
                }
            }.onFailure { module.log(Log.WARN, "Meowra", "无法添加图库菜单项", it) }
            result
        }

    private fun addSaveAction(dialog: Dialog, module: XposedModule, loader: ClassLoader, settings: SharedPreferences) {
        val activity = dialog.ownerActivity ?: generateSequence<Context>(dialog.context) { (it as? ContextWrapper)?.baseContext }
            .take(10).filterIsInstance<Activity>().firstOrNull() ?: return
        if (activity.packageName != PixivPackage) return
        val list = dialog.window?.decorView?.allViews?.filterIsInstance<ListView>()?.singleOrNull() ?: return
        val items = list.adapter ?: return
        val click = list.onItemClickListener ?: return
        if (list.choiceMode != AbsListView.CHOICE_MODE_NONE || items.count !in 1..16 ||
            items.viewTypeCount != 1 || !items.areAllItemsEnabled()
        ) return
        val label = settings.getString("pixiv_action", null) ?: return
        val titles = List(items.count) { (items.getItem(it) as? CharSequence)?.toString() ?: return }
        if (label in titles) return
        val saveId = activity.resources.getIdentifier("feature_content_illust_save", "string", PixivPackage)
        val save = pixivSaveIndex(titles, if (saveId != 0) activity.getString(saveId) else null) ?: return

        // AppCompat 会将原始点击回调放在列表监听器或其弹窗参数中
        val captures = click.pixivFields(loader)
        val callbacks = (captures + captures.flatMap { it.pixivFields(loader) })
            .filterIsInstance<DialogInterface.OnClickListener>().ifEmpty { listOf(click) }
        val work = callbacks.mapNotNull { pixivArtwork(it, loader) }.distinct().singleOrNull() ?: return
        if (items.getView(save, null, list) !is TextView) return

        val inserted = save + 1
        fun originalIndex(index: Int) = if (index >= inserted) index - 1 else index
        list.adapter = object : BaseAdapter() {
            override fun getCount() = items.count + 1
            override fun getItem(position: Int) = if (position == inserted) label else items.getItem(originalIndex(position))
            override fun getItemId(position: Int) = if (position == inserted) -1L else items.getItemId(originalIndex(position))
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = items.getView(originalIndex(position), convertView, parent)
                if (position == inserted && row is TextView) row.text = label
                return row
            }
        }
        list.setOnItemClickListener { parent, view, position, id ->
            if (position != inserted) {
                click.onItemClick(parent, view, originalIndex(position), id)
            } else {
                dialog.dismiss()
                if (!settings.getBoolean(PixivPackage, false) || activity.isFinishing || activity.isDestroyed) return@setOnItemClickListener
                val intent = Intent().setClassName(module.moduleApplicationInfo.packageName, "cn.starlight.meowra.hook.pixiv.PixivSaveActivity")
                    .putExtra("pid", work.pid).putExtra("page", work.page).putExtra("original", work.original)
                runCatching { activity.startActivityForResult(intent, 0x4D52) }.onFailure {
                    module.log(Log.WARN, "Meowra", "无法打开图库", it)
                }
            }
        }
    }
}
