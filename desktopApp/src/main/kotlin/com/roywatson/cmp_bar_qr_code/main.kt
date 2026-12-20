package com.roywatson.cmp_bar_qr_code

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "cmp_bar_qr_code",
    ) {
        App()
    }
}