package com.assahtout.tv

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.assahtout.tv.core.NativeBridge
import com.assahtout.tv.ui.AppRoot
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Pure cinema black (#000000) matches frame 0 of SplashScreen with zero grey flash.
        window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        WindowCompat.setDecorFitsSystemWindows(window, false)
        super.onCreate(savedInstanceState)
        hideSystemBars()
        setContent {
            AppRoot()
        }
        handleIntent(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (super.dispatchKeyEvent(event)) {
            return true
        }
        // Treat gamepad B (common on Android TV controllers) identically to remote Back.
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_B &&
            event.action == KeyEvent.ACTION_UP &&
            !event.isCanceled
        ) {
            onBackPressedDispatcher.onBackPressed()
            return true
        }
        return false
    }

    private fun hideSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun handleIntent(intent: Intent?) {
        val data = intent?.dataString ?: return
        lifecycleScope.launch {
            NativeBridge.resolveUrl(data).onSuccess { resolved ->
                AssahtoutApp.instance.emitRoute(resolved)
            }
        }
    }
}
