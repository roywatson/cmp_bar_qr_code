package com.roywatson.cmp_bar_qr_code

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi

/**
 * Shows content that [recreate] can save, dispose and compose again from the saved
 * state, as Android does when the phone rotates: `rememberSaveable` state survives,
 * `remember` state doesn't. Compose's own StateRestorationTester does the same, but its
 * desktop version isn't implemented yet (CMP-7992).
 */
@OptIn(ExperimentalTestApi::class)
internal class Recreation(private val test: ComposeUiTest) {
    private var registry by mutableStateOf(SaveableStateRegistry(restoredValues = null) { true })
    private var shown by mutableStateOf(true)

    fun setContent(content: @Composable () -> Unit) {
        test.setContent {
            if (shown) {
                CompositionLocalProvider(LocalSaveableStateRegistry provides registry, content = content)
            }
        }
    }

    fun recreate() {
        val saved = test.runOnIdle { registry.performSave() }
        shown = false
        test.waitForIdle()
        registry = SaveableStateRegistry(saved) { true }
        shown = true
        test.waitForIdle()
    }
}
