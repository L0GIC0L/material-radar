package com.l0gic0l.materialradar.wear

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.l0gic0l.materialradar.map.LibreMap
import com.l0gic0l.materialradar.ui.AppModel
import com.l0gic0l.materialradar.wear.glance.Refresh
import com.l0gic0l.materialradar.wear.ui.Opening
import com.l0gic0l.materialradar.wear.ui.WatchShell

class MainActivity : ComponentActivity() {
    private val model by viewModels<AppModel> { viewModelFactory { initializer { WatchApp.of(this@MainActivity).run { AppModel(web, weather, locator) } } } }
    private val opening = mutableStateOf<Opening?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) opening.value = openingOf(intent)
        // Before a place is chosen here, there is nothing to fetch for a tile.
        Refresh.stayReady(this)
        setContent { WatchShell(model, remember { LibreMap(this, keeps = true) }, opening) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openingOf(intent)?.let { opening.value = it }
    }

    companion object {
        private const val RADAR = "radar"
        private const val PLACE = "place"

        /** Opens the app on its radar or the weather, at the place with that id. */
        fun intent(context: Context, radar: Boolean = false, place: String? = null): Intent =
            Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra(RADAR, radar).putExtra(PLACE, place)

        internal fun openingOf(intent: Intent?): Opening? = if (intent?.hasExtra(RADAR) != true) null else Opening(intent.getBooleanExtra(RADAR, false), intent.getStringExtra(PLACE))
    }
}
