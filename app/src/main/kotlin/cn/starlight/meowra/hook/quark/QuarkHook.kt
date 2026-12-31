package cn.starlight.meowra.hook.quark

import android.app.Dialog
import android.content.Intent
import android.content.SharedPreferences
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.allViews
import androidx.core.view.children
import cn.starlight.meowra.activity.PixivShareActivity
import cn.starlight.meowra.browser.network.pixivArtworkPidFromUrl
import io.github.libxposed.api.XposedInterface.HookHandle
import io.github.libxposed.api.XposedModule

internal const val QuarkPackage = "com.quark.browser"

internal object QuarkHook {
    fun install(module: XposedModule, settings: SharedPreferences): HookHandle =
        module.hook(Dialog::class.java.getMethod("show")).intercept { chain ->
            val result = chain.proceed()
            runCatching {
                val dialog = chain.thisObject as Dialog
                if (settings.getBoolean(QuarkPackage, false) && dialog.isShowing) {
                    addParseAction(dialog, module, settings)
                }
            }.onFailure { module.log(Log.WARN, "Meowra", "无法添加解析链接按钮", it) }
            result
        }

    private fun addParseAction(dialog: Dialog, module: XposedModule, settings: SharedPreferences) {
        val context = dialog.context
        if (context.packageName != QuarkPackage) return
        val root = dialog.window?.decorView ?: return
        val (title, pid) = root.allViews.filterIsInstance<TextView>().mapNotNull { view ->
            if (view.visibility != View.VISIBLE || !view.text.startsWith("http", true)) return@mapNotNull null
            pixivArtworkPidFromUrl(view.text.toString())?.let { view to it }
        }.singleOrNull() ?: return
        val menu = title.parent as? LinearLayout ?: return
        if (menu.orientation != LinearLayout.VERTICAL) return
        val copyId = context.resources.getIdentifier("context_menu_webview_copy_link", "string", QuarkPackage)
        val copy = if (copyId != 0) context.getString(copyId) else "复制链接"
        val sample = menu.children.filterIsInstance<ViewGroup>().flatMap { it.children }
            .filterIsInstance<ViewGroup>().singleOrNull { item ->
                item.visibility == View.VISIBLE && item.children.any { it is TextView && it.text.toString() == copy }
            } ?: return
        val grid = sample.parent as? ViewGroup ?: return
        val params = grid.layoutParams as? LinearLayout.LayoutParams ?: return
        val icon = sample.children.filterIsInstance<ImageView>().singleOrNull() ?: return
        val caption = sample.children.filterIsInstance<TextView>().singleOrNull() ?: return
        if (grid.measuredWidth <= 0 || sample.measuredWidth <= 0 || sample.measuredHeight <= 0) return
        val label = settings.getString("quark_action", null) ?: return
        val app = module.moduleApplicationInfo
        val button = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = sample.background?.constantState?.newDrawable(resources)
            addView(ImageView(context).apply {
                setImageDrawable(context.packageManager.getApplicationIcon(app))
            }, icon.measuredWidth, icon.measuredHeight)
            addView(TextView(context).apply {
                text = label
                maxLines = 1
                typeface = caption.typeface
                setTextColor(caption.textColors)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, caption.textSize)
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                topMargin = (caption.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0
            })
            setOnClickListener {
                if (!settings.getBoolean(QuarkPackage, false) || pixivArtworkPidFromUrl(title.text.toString()) != pid) return@setOnClickListener
                val intent = Intent(PixivShareActivity.ACTION_LOOKUP)
                    .setClassName(app.packageName, "cn.starlight.meowra.activity.MainActivity")
                    .putExtra(PixivShareActivity.EXTRA_PID, pid)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                runCatching {
                    context.startActivity(intent)
                    dialog.dismiss()
                }.onFailure { module.log(Log.WARN, "Meowra", "无法打开 Pixiv 查询", it) }
            }
        }

        // 夸克的网格最多五列，在原网格右侧留出一格，保留原按钮和点击回调
        val width = grid.measuredWidth + sample.measuredWidth
        val row = FrameLayout(context)
        row.addView(button, FrameLayout.LayoutParams(sample.measuredWidth, sample.measuredHeight, Gravity.RIGHT).apply {
            rightMargin = grid.paddingRight
        })
        val holder = FrameLayout(context).apply {
            addView(row, width, WRAP_CONTENT)
            addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ ->
                row.pivotX = 0f
                row.scaleX = minOf(1f, (right - left).toFloat() / width)
                row.scaleY = row.scaleX
            }
        }
        val index = menu.indexOfChild(grid)
        menu.removeViewAt(index)
        row.addView(grid, 0, FrameLayout.LayoutParams(grid.measuredWidth, params.height))
        menu.addView(holder, index, LinearLayout.LayoutParams(params).apply { this.width = WRAP_CONTENT })
    }
}
