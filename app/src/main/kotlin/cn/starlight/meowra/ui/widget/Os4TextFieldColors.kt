package cn.starlight.meowra.ui.widget

import androidx.compose.runtime.Composable
import top.yukonga.miuix.kmp.basic.TextFieldColors
import top.yukonga.miuix.kmp.glass.GlassTextFieldDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun os4TextFieldColors(): TextFieldColors =
    GlassTextFieldDefaults.textFieldColors(backgroundColor = MiuixTheme.colorScheme.secondaryContainer)
