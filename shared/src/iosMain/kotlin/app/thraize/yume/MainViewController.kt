package app.thraize.yume

import androidx.compose.ui.window.ComposeUIViewController
import app.thraize.yume.core.util.startLifecycleBridge

@Suppress("FunctionName")
fun MainViewController() = ComposeUIViewController(
    configure = {
        YumeIos.start()
        startLifecycleBridge()
    },
) { App() }
