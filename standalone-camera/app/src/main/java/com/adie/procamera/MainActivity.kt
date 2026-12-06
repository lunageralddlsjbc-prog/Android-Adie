package com.adie.procamera

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import com.adie.procamera.ui.ProCameraRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFFFACC15),
                    background = Color.Black,
                    surface = Color(0xFF141620),
                    onBackground = Color.White,
                    onSurface = Color.White
                )
            ) {
                ProCameraRoot()
            }
        }
    }
}
