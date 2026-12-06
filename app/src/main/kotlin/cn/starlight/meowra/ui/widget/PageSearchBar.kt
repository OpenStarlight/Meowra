package cn.starlight.meowra.ui.widget

import android.os.Build
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.LocalMeowraStyle
import top.yukonga.miuix.kmp.basic.SearchClearButton
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.Symbol

@Composable
internal fun PageSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val style = LocalMeowraStyle.current
    val material = style.appearance == Appearance.Material
    val keyboard = LocalSoftwareKeyboardController.current
    val state = rememberTextFieldState(initialText = query, onTextChanged = { onQueryChange(it.toString()) })
    val keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
    val onKeyboardAction = KeyboardActionHandler { keyboard?.hide() }
    val searchIcon: @Composable () -> Unit = {
        if (material) {
            Icon(painterResource(R.drawable.ic_material_search), null, Modifier.size(20.dp))
        } else {
            Symbol(
                MiuixIcons.Symbol.Search, null,
                Modifier.padding(start = 16.dp, end = 10.dp).size(20.dp),
                tint = style.secondaryText,
            )
        }
    }
    val clearIcon: (@Composable () -> Unit)? = if (state.text.isNotEmpty()) {
        {
            val clear = stringResource(R.string.gallery_search_clear)
            if (material) {
                IconButton(
                    onClick = { state.clearText() },
                    shapes = IconButtonDefaults.shapes(shape = CircleShape, pressedShape = CircleShape),
                ) {
                    Icon(painterResource(R.drawable.ic_material_close), clear, Modifier.size(20.dp))
                }
            } else {
                SearchClearButton(onClick = { state.clearText() }, modifier = Modifier.size(44.dp), contentDescription = clear)
            }
        }
    } else null
    when {
        material -> OutlinedTextField(
            state = state,
            modifier = modifier.fillMaxWidth(),
            placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = searchIcon,
            trailingIcon = clearIcon,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            lineLimits = TextFieldLineLimits.SingleLine,
        )
        style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> GlassTextField(
            state = state,
            modifier = modifier.fillMaxWidth(),
            colors = os4TextFieldColors(),
            label = placeholder,
            useLabelAsPlaceholder = true,
            leadingIcon = searchIcon,
            trailingIcon = clearIcon,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            lineLimits = TextFieldLineLimits.SingleLine,
        )
        else -> MiuixTextField(
            state = state,
            modifier = modifier.fillMaxWidth(),
            label = placeholder,
            useLabelAsPlaceholder = true,
            leadingIcon = searchIcon,
            trailingIcon = clearIcon,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            lineLimits = TextFieldLineLimits.SingleLine,
        )
    }
}
