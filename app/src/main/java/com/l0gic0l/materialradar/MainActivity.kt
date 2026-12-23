package com.l0gic0l.materialradar

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Text
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import com.l0gic0l.materialradar.ui.motion.AnimationSpeed
import com.l0gic0l.materialradar.ui.theme.RadarTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AnimationSpeed.refresh(this)
        // The same recomposer setContent would make, except that animations run at the app's own speed.
        val recomposer = window.decorView.createLifecycleAwareWindowRecomposer(AnimationSpeed, lifecycle)
        setContent(parent = recomposer) { RadarTheme { Text("Material Radar") } }
    }

    override fun onStart() {
        super.onStart()
        AnimationSpeed.refresh(this)
    }
}
