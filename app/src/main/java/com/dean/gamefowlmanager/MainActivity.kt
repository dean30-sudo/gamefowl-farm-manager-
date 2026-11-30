package com.dean.gamefowlmanager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.dean.gamefowlmanager.ui.GfmApp
import com.dean.gamefowlmanager.ui.theme.GfmTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GfmTheme {
                GfmApp()
            }
        }
    }
}
