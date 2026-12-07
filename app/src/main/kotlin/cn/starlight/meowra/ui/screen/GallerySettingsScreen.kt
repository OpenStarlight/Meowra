package cn.starlight.meowra.ui.screen

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.GallerySettings
import cn.starlight.meowra.ui.GalleryStorageLocation
import cn.starlight.meowra.ui.GalleryStore
import cn.starlight.meowra.ui.LocalGallerySettings
import cn.starlight.meowra.ui.PrivateAlbumAuthTimeout
import cn.starlight.meowra.ui.widget.SettingCombo
import cn.starlight.meowra.ui.widget.SettingGroup
import cn.starlight.meowra.ui.widget.SettingRow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AppData
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.icon.symbol.MoveFile
import top.yukonga.miuix.kmp.icon.symbol.Prohibit
import top.yukonga.miuix.kmp.icon.symbol.Timer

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
            R.string.gallery_settings_mask_sensitive, 0, 2,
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
            index = 1, count = 2, glassBackdrop = glassBackdrop,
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
