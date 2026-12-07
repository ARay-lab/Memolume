package com.araylab.memolume

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.araylab.memolume.ui.MemolumeScreen
import com.araylab.memolume.ui.MemolumeTheme
import com.araylab.memolume.ui.MemolumeViewModel

class MainActivity : ComponentActivity() {
    private val viewModel by viewModels<MemolumeViewModel>()

    override fun onStop() {
        viewModel.flushDraft()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            MemolumeTheme {
                MemolumeScreen(viewModel.state.collectAsStateWithLifecycle().value, viewModel)
            }
        }
    }
}
