package cn.starlight.meowra

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import cn.starlight.meowra.browser.extractPixivPid
import java.net.URI

class PixivShareActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val pid = when (intent.action) {
                Intent.ACTION_SEND -> runCatching {
                    intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.let(::extractPixivPid)
                        ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.let(::extractPixivPid)
                }.getOrNull()
                Intent.ACTION_VIEW -> intent.dataString?.let { address ->
                    runCatching { URI(address) }.getOrNull()?.takeIf { uri ->
                        (uri.scheme.equals("https", true) || uri.scheme.equals("http", true)) &&
                            (uri.host.equals("pixiv.net", true) || uri.host.equals("www.pixiv.net", true)) &&
                            uri.rawUserInfo == null
                    }?.rawPath?.takeIf(artworkPath::matches)?.let(::extractPixivPid)
                }
                else -> null
            }
            if (pid != null) {
                startActivity(
                    Intent(this, MainActivity::class.java).setAction(ACTION_LOOKUP).putExtra(EXTRA_PID, pid)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                )
            } else {
                Toast.makeText(this, R.string.pixiv_lookup_share_no_match, Toast.LENGTH_SHORT).show()
            }
        } finally {
            finish()
        }
    }

    companion object {
        const val ACTION_LOOKUP = "cn.starlight.meowra.action.PIXIV_LOOKUP"
        const val EXTRA_PID = "cn.starlight.meowra.extra.PIXIV_PID"

        private val artworkPath = Regex("""/(?:[a-z]{2}(?:-[a-z]{2})?/)?artworks/[0-9]+/?""", RegexOption.IGNORE_CASE)
    }
}
