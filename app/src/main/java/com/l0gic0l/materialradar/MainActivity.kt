package com.l0gic0l.materialradar

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.l0gic0l.materialradar.map.LibreMap
import com.l0gic0l.materialradar.ui.Opening
import com.l0gic0l.materialradar.ui.PhoneModel
import com.l0gic0l.materialradar.ui.Shell
import com.l0gic0l.materialradar.ui.motion.AnimationSpeed

class MainActivity : ComponentActivity() {
    private val model by viewModels<PhoneModel> { viewModelFactory { initializer { RadarApp.of(this@MainActivity).run { PhoneModel(web, weather, locator, gadgets) } } } }
    private val opening = mutableStateOf<Opening?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AnimationSpeed.refresh(this)
        // After the phone was turned or the app was put away, it goes on where it was.
        if (savedInstanceState == null) opening.value = openingOf(intent)
        // The same recomposer setContent would make, except that animations run at the app's own speed.
        val recomposer = window.decorView.createLifecycleAwareWindowRecomposer(AnimationSpeed, lifecycle)
        setContent(parent = recomposer) { Shell(model, remember { LibreMap(this) }, opening) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openingOf(intent)?.let { opening.value = it }
    }

    override fun onStart() {
        super.onStart()
        AnimationSpeed.refresh(this)
    }

    companion object {
        private const val SCREEN = "screen"
        private const val PLACE = "place"

        /** Opens the app on its radar, its search or the weather, at the place with that id. */
        fun intent(context: Context, screen: String = "weather", place: String? = null): Intent =
            Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra(SCREEN, screen).putExtra(PLACE, place).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

        internal fun openingOf(intent: Intent?): Opening? {
            val screen = intent?.getStringExtra(SCREEN) ?: return null
            return Opening(radar = screen == "radar", place = intent.getStringExtra(PLACE), search = screen == "search")
        }
    }
}
