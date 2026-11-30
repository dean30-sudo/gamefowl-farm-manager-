package com.gfm.app
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.gfm.app.ui.shell.GfmAppShell
import com.gfm.app.ui.theme.GfmTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GfmTheme { GfmAppShell() } }
    }
}
