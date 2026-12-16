package com.nook.chat

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.nook.chat.ui.NookRoot
import com.nook.chat.ui.theme.NookTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as NookApp).container
        setContent {
            NookTheme {
                NookRoot(container)
            }
        }
    }
}
