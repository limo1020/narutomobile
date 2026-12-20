package com.aliothmoon.maafw.domain

enum class RemoteBackend(val display: String) {
    SHIZUKU(display = "Shizuku"),
    ROOT(display = "Root"),
    DIRECT(display = "栗刻 Direct");

    companion object {
        fun choices(directSupported: Boolean): List<RemoteBackend> =
            if (directSupported) listOf(DIRECT, SHIZUKU, ROOT) else listOf(SHIZUKU, ROOT)
    }
}
