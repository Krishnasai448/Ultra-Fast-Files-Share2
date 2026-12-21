package com.ultrafast.filesshare

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ultrafast.filesshare.navigation.AppRoot

/**
 * Single-activity Compose host. All screens are composables under [AppRoot];
 * long-running work (connections, transfers) lives in process-wide managers
 * owned by [UltrafastApplication], so it survives navigation and rotation.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as UltrafastApplication).container
        setContent {
            AppRoot(container = container)
        }
    }
}
