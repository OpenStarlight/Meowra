package cn.starlight.meowra.util.gallery

import cn.starlight.meowra.R

internal enum class PrivateAlbumAuthTimeout(val label: Int, val timeoutMillis: Long?) {
    Immediately(R.string.gallery_private_album_auth_timeout_immediately, 0L),
    FiveMinutes(R.string.gallery_private_album_auth_timeout_five_minutes, 5 * 60_000L),
    FifteenMinutes(R.string.gallery_private_album_auth_timeout_fifteen_minutes, 15 * 60_000L),
    ThirtyMinutes(R.string.gallery_private_album_auth_timeout_thirty_minutes, 30 * 60_000L),
    OneHour(R.string.gallery_private_album_auth_timeout_one_hour, 60 * 60_000L),
    Never(R.string.gallery_private_album_auth_timeout_never, null),
}
