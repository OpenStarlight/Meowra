package cn.starlight.meowra.ui.screen

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.ui.widget.SettingGroup
import cn.starlight.meowra.ui.widget.SettingRow
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.symbol.Symbol

private data class ProjectReference(val name: String, val author: String, val license: String, val url: String)

private val projectReferences = listOf(
    "依赖库" to listOf(
        ProjectReference("Miuix", "YuKongA and Miuix contributors", "Apache-2.0", "https://github.com/compose-miuix-ui/miuix"),
        ProjectReference("Jetpack Compose", "The Android Open Source Project", "Apache-2.0", "https://developer.android.com/jetpack/compose"),
        ProjectReference("Compose Material 3", "The Android Open Source Project", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/compose-material3"),
        ProjectReference("AndroidX Activity", "The Android Open Source Project", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/activity"),
        ProjectReference("AndroidX Biometric", "The Android Open Source Project", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/biometric"),
        ProjectReference("AndroidX Collection", "The Android Open Source Project", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/collection"),
        ProjectReference("AndroidX Core", "The Android Open Source Project", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/core"),
        ProjectReference("AndroidX Lifecycle", "The Android Open Source Project", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/lifecycle"),
        ProjectReference("AndroidX Annotation", "The Android Open Source Project", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/annotation"),
        ProjectReference("AndroidX ExifInterface", "The Android Open Source Project", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/exifinterface"),
        ProjectReference("AndroidX WebKit", "The Android Open Source Project", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/webkit"),
        ProjectReference("Jackson Core", "FasterXML", "Apache-2.0", "https://github.com/FasterXML/jackson-core"),
        ProjectReference("OkHttp", "Square, Inc.", "Apache-2.0", "https://github.com/lysine-dev/okhttp"),
        ProjectReference("Okio", "Square, Inc.", "Apache-2.0", "https://github.com/lysine-dev/okio"),
        ProjectReference("Kotlin", "JetBrains and Kotlin contributors", "Apache-2.0", "https://github.com/JetBrains/kotlin"),
        ProjectReference("kotlinx.coroutines", "JetBrains Team and contributors", "Apache-2.0", "https://github.com/Kotlin/kotlinx.coroutines"),
        ProjectReference("libjpeg-turbo", "The libjpeg-turbo Project", "IJG · BSD-3-Clause", "https://github.com/libjpeg-turbo/libjpeg-turbo"),
        ProjectReference("MaterialKolor", "Jordon de Hoog", "MIT", "https://github.com/jordond/materialkolor"),
        ProjectReference("Material Color Utilities", "Google", "Apache-2.0", "https://github.com/material-foundation/material-color-utilities"),
        ProjectReference("libxposed API", "libxposed", "Apache-2.0", "https://github.com/libxposed/api"),
        ProjectReference("libxposed Service", "libxposed", "Apache-2.0", "https://github.com/libxposed/service"),
    ),
    "素材与效果" to listOf(
        ProjectReference("Google Sans Flex", "The Google Sans Flex Authors", "OFL-1.1", "https://github.com/googlefonts/googlesans-flex"),
        ProjectReference("Material Design Icons", "Google", "Apache-2.0", "https://github.com/google/material-design-icons"),
        ProjectReference("AndroidLiquidGlass", "Kyant", "Apache-2.0", "https://github.com/Kyant0/AndroidLiquidGlass"),
    ),
)

@Composable
internal fun ReferencesContent() {
    val style = LocalMeowraStyle.current
    val uriHandler = LocalUriHandler.current
    projectReferences.forEach { (section, projects) ->
        val modifier = Modifier.padding(horizontal = 12.dp).semantics { heading() }
        if (style.appearance == Appearance.Material) {
            Text(section, modifier, color = style.secondaryText, style = style.caption)
        } else {
            MiuixText(section, modifier, color = style.secondaryText, style = style.caption)
        }
        SettingGroup {
            projects.forEachIndexed { index, project ->
                SettingRow(
                    project.name, index, projects.size, summary = "${project.author}\n${project.license}",
                    onClick = { uriHandler.openUri(project.url) },
                    trailing = { Symbol(MiuixIcons.Symbol.Link, null, Modifier.size(18.dp), tint = style.secondaryText) },
                )
            }
        }
    }
}
