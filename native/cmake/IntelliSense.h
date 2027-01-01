#pragma once

#ifdef __INTELLISENSE__
// VS 的 Android 模式沿用了 Windows 的 size_t，且缺少 NDK 的 long 上限
#undef __SIZE_TYPE__
#define __SIZE_TYPE__ decltype(sizeof(0))
#ifndef __LONG_MAX__
#define __LONG_MAX__ 0x7FFFFFFFFFFFFFFFL
#endif
#define _LIBCPP_REMOVE_TRANSITIVE_INCLUDES
#endif
