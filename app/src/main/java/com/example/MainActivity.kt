package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.fragment.app.FragmentActivity
import com.niamo.nmanager.performance.PerformanceMonitor
import com.niamo.nmanager.ui.NManagerRoot

class MainActivity : FragmentActivity() {
    private val pendingShortcutTool = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingShortcutTool.value = intent?.getStringExtra(EXTRA_SHORTCUT_TOOL)
        setContent {
            NManagerRoot(
                showStartupSplash = pendingShortcutTool.value == null,
                initialShortcutToolId = pendingShortcutTool.value,
                onShortcutConsumed = { pendingShortcutTool.value = null }
            )
        }
        window.decorView.post {
            PerformanceMonitor.markFirstFrameRendered()
        }
    }

    override fun onResume() {
        super.onResume()
        PerformanceMonitor.attach(this, window)
    }

    override fun onPause() {
        PerformanceMonitor.detach()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_SHORTCUT_TOOL)?.let {
            pendingShortcutTool.value = it
        }
    }

    companion object {
        const val EXTRA_SHORTCUT_TOOL = "nmanager_shortcut_tool"
    }
}
