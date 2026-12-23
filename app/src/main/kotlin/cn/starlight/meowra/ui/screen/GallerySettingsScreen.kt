package cn.starlight.meowra.ui.screen

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.icu.text.ListFormatter
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.GalleryProtectionScope
import cn.starlight.meowra.ui.GallerySettings
import cn.starlight.meowra.ui.GalleryStorageLocation
import cn.starlight.meowra.ui.GalleryStore
import cn.starlight.meowra.ui.LocalGallerySettings
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.ui.PrivateAlbumAuthTimeout
import cn.starlight.meowra.ui.widget.MeowraActionDialog
import cn.starlight.meowra.ui.widget.SettingCombo
import cn.starlight.meowra.ui.widget.SettingGroup
import cn.starlight.meowra.ui.widget.SettingRow
import cn.starlight.meowra.util.SystemUtil
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AppData
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.MoveFile
import top.yukonga.miuix.kmp.icon.symbol.Next
import top.yukonga.miuix.kmp.icon.symbol.PrivacySecurity
import top.yukonga.miuix.kmp.icon.symbol.Prohibit
import top.yukonga.miuix.kmp.icon.symbol.RecentTasks
import top.yukonga.miuix.kmp.icon.symbol.ScreenCapture
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.symbol.Symbol

private enum class GalleryStorageAction(val location: GalleryStorageLocation, val isTransfer: Boolean) {
    UseApp(GalleryStorageLocation.App, false),
    UseStorage(GalleryStorageLocation.Storage, false),
    TransferFromApp(GalleryStorageLocation.App, true),
    TransferFromStorage(GalleryStorageLocation.Storage, true),
}

@Composable
internal fun GallerySettingsContent(
    gallery: GalleryStore,
    glassBackdrop: Backdrop?,
    scope: CoroutineScope,
    hiddenStorage: Boolean,
    storageBusy: Boolean,
    privateAlbumAuthTimeout: PrivateAlbumAuthTimeout,
    onOpenContentProtection: () -> Unit,
    onPrivateAlbumAuthTimeoutChange: (PrivateAlbumAuthTimeout) -> Unit,
    onSettingsChange: (GallerySettings) -> Unit,
) {
    val context = LocalContext.current
    val settings = LocalGallerySettings.current
    var pendingAction by rememberSaveable { mutableStateOf<GalleryStorageAction?>(null) }
    val hasStoragePermission = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager()
        else context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
            context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }
    val runStorageAction: (GalleryStorageAction) -> Unit = { action ->
        scope.launch {
            if (action.isTransfer) {
                val result = gallery.transfer(action.location)
                val message = when {
                    result == null -> context.getString(R.string.gallery_transfer_failed)
                    result.transferred == 0 && result.skipped == 0 -> context.getString(R.string.gallery_transfer_empty)
                    else -> context.getString(R.string.gallery_transfer_result, result.transferred, result.skipped)
                }
                Toast.makeText(context.applicationContext, message, Toast.LENGTH_LONG).show()
            } else if (!gallery.migrateTo(action.location)) {
                Toast.makeText(context.applicationContext, R.string.gallery_move_failed, Toast.LENGTH_LONG).show()
            }
        }
    }
    val permissionResult: () -> Unit = {
        pendingAction?.let { action ->
            pendingAction = null
            if (hiddenStorage || storageBusy || gallery.migrating) return@let
            if (hasStoragePermission()) runStorageAction(action)
            else Toast.makeText(context, R.string.gallery_storage_permission_required, Toast.LENGTH_LONG).show()
        }
    }
    val requestAllFiles = rememberLauncherForActivityResult(StartActivityForResult()) { permissionResult() }
    val requestLegacyStorage = rememberLauncherForActivityResult(RequestMultiplePermissions()) { permissionResult() }
    val requestStorageAction: (GalleryStorageAction) -> Unit = request@{ action ->
        if (hiddenStorage || storageBusy || gallery.migrating || pendingAction != null) return@request
        val usesStorage = action.isTransfer || action.location == GalleryStorageLocation.Storage ||
            gallery.storageLocation == GalleryStorageLocation.Storage
        if (!usesStorage || hasStoragePermission()) {
            runStorageAction(action)
        } else {
            pendingAction = action
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    try {
                        requestAllFiles.launch(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.fromParts("package", context.packageName, null)))
                    } catch (_: ActivityNotFoundException) {
                        requestAllFiles.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    }
                } else {
                    requestLegacyStorage.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
                }
            }.onFailure { permissionResult() }
        }
    }
    val storageActionsEnabled = !hiddenStorage && !storageBusy && !gallery.migrating && pendingAction == null

    SettingGroup {
        SettingRow(
            R.string.gallery_settings_mask_sensitive, 0, 3,
            icon = MiuixIcons.Symbol.Prohibit,
            summary = stringResource(R.string.gallery_settings_mask_sensitive_summary),
            checked = settings.maskSensitiveContent,
            onCheckedChange = { onSettingsChange(settings.copy(maskSensitiveContent = it)) },
        )
        SettingCombo(
            R.string.gallery_storage_position,
            if (hiddenStorage) listOf(stringResource(R.string.gallery_hidden_storage_location))
            else listOf(stringResource(R.string.gallery_storage_app), stringResource(R.string.gallery_storage_shared)),
            selected = if (!hiddenStorage && gallery.storageLocation == GalleryStorageLocation.Storage) 1 else 0,
            index = 1, count = 3, glassBackdrop = glassBackdrop,
            icon = MiuixIcons.Symbol.AppData,
            enabled = storageActionsEnabled,
            summary = stringResource(when {
                storageBusy || gallery.migrating -> R.string.gallery_moving
                hiddenStorage -> R.string.gallery_hidden_storage_summary
                else -> R.string.gallery_storage_summary
            }),
        ) { index ->
            requestStorageAction(if (index == GalleryStorageLocation.App.ordinal) GalleryStorageAction.UseApp else GalleryStorageAction.UseStorage)
        }
        SettingRow(
            R.string.gallery_content_protection, 2, 3,
            icon = MiuixIcons.Symbol.PrivacySecurity,
            summary = stringResource(R.string.gallery_content_protection_summary),
            onClick = onOpenContentProtection,
            trailing = {
                val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                Symbol(
                    MiuixIcons.Symbol.Next, null, Modifier.size(16.dp).graphicsLayer { if (isRtl) scaleX = -1f },
                    tint = LocalMeowraStyle.current.secondaryText,
                )
            },
        )
    }
    SettingGroup {
        SettingRow(
            R.string.gallery_transfer_to_storage, 0, 2,
            icon = MiuixIcons.Symbol.MoveFile,
            summary = stringResource(R.string.gallery_transfer_from_app_summary),
            enabled = storageActionsEnabled,
            onClick = { requestStorageAction(GalleryStorageAction.TransferFromApp) },
        )
        SettingRow(
            R.string.gallery_transfer_to_app, 1, 2,
            icon = MiuixIcons.Symbol.Import,
            summary = stringResource(R.string.gallery_transfer_from_storage_summary),
            enabled = storageActionsEnabled,
            onClick = { requestStorageAction(GalleryStorageAction.TransferFromStorage) },
        )
    }
    SettingGroup {
        SettingCombo(
            R.string.gallery_private_album_auth_timeout,
            PrivateAlbumAuthTimeout.entries.map { stringResource(it.label) },
            privateAlbumAuthTimeout.ordinal, 0, 1, glassBackdrop,
            icon = MiuixIcons.Symbol.Timer,
            summary = stringResource(R.string.gallery_private_album_auth_timeout_summary),
        ) { index ->
            onPrivateAlbumAuthTimeoutChange(PrivateAlbumAuthTimeout.entries[index])
        }
    }
}

@Composable
internal fun GalleryContentProtectionSettings(onSettingsChange: (GallerySettings) -> Unit) {
    val settings = LocalGallerySettings.current
    val style = LocalMeowraStyle.current
    val context = LocalContext.current
    val blurSettings by produceState<Intent?>(null, context) {
        value = withContext(Dispatchers.IO) {
            Intent("com.android.settings.action.PRIVACY_THUMBNAIL_BLUR_SETTING").setPackage("com.android.settings")
                .takeIf { it.resolveActivityInfo(context.packageManager, 0)?.exported == true && SystemUtil.isMiuiOrHyperOs }
        }
    }
    val next: @Composable () -> Unit = {
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        Symbol(MiuixIcons.Symbol.Next, null, Modifier.size(16.dp).graphicsLayer { if (isRtl) scaleX = -1f }, tint = style.secondaryText)
    }
    var pendingScope by rememberSaveable { mutableStateOf<Set<GalleryProtectionScope>?>(null) }
    val selected = GalleryProtectionScope.entries.filter { it in settings.protectionScope }.map { stringResource(it.label) }
    SettingGroup {
        SettingRow(
            R.string.gallery_protection_scope, 0, 1,
            icon = MiuixIcons.Symbol.Layers,
            summary = if (selected.isEmpty()) stringResource(R.string.gallery_protection_none)
            else ListFormatter.getInstance(LocalConfiguration.current.locales[0] ?: Locale.getDefault()).format(selected),
            onClick = { pendingScope = settings.protectionScope },
            trailing = next,
        )
    }
    pendingScope?.let { selection ->
        MeowraActionDialog(
            title = stringResource(R.string.gallery_protection_scope),
            onDismiss = { pendingScope = null },
            confirmLabel = stringResource(android.R.string.ok),
            onConfirm = {
                onSettingsChange(settings.copy(protectionScope = selection))
                pendingScope = null
            },
        ) {
            Column(Modifier.heightIn(max = 248.dp).verticalScroll(rememberScrollState())) {
                GalleryProtectionScope.entries.forEach { type ->
                    val checked = type in selection
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(checked, role = Role.Checkbox) {
                            pendingScope = if (it) selection + type else selection - type
                        }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val label = stringResource(type.label)
                        if (style.appearance == Appearance.Material) Text(label, Modifier.weight(1f), style = style.body)
                        else MiuixText(label, Modifier.weight(1f), color = style.text, style = style.body)
                        GallerySelectionMark(checked)
                    }
                }
            }
        }
    }
    SettingGroup {
        SettingRow(
            R.string.gallery_block_screen_capture, 0, 2,
            icon = MiuixIcons.Symbol.ScreenCapture,
            summary = stringResource(R.string.gallery_block_screen_capture_summary),
            checked = settings.blockScreenCapture,
            onCheckedChange = { onSettingsChange(settings.copy(blockScreenCapture = it)) },
        )
        SettingRow(
            R.string.gallery_hide_recents_preview, 1, 2,
            icon = MiuixIcons.Symbol.RecentTasks,
            summary = stringResource(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) R.string.gallery_hide_recents_preview_summary
                else R.string.gallery_hide_recents_preview_legacy,
            ),
            checked = settings.hideRecentsPreview,
            onCheckedChange = { onSettingsChange(settings.copy(hideRecentsPreview = it)) },
        )
    }
    SettingGroup {
        SettingRow(
            R.string.gallery_blur_recents_preview, 0, 1,
            icon = MiuixIcons.Symbol.Hide,
            summary = stringResource(
                if (blurSettings != null) R.string.gallery_blur_recents_preview_summary
                else R.string.gallery_blur_recents_preview_unavailable,
            ),
            enabled = blurSettings != null,
            onClick = {
                blurSettings?.let { intent ->
                    runCatching { context.startActivity(intent) }.onFailure {
                        Toast.makeText(context, R.string.gallery_blur_recents_preview_failed, Toast.LENGTH_SHORT).show()
                    }
                }
            },
            trailing = if (blurSettings != null) next else null,
        )
    }
}
