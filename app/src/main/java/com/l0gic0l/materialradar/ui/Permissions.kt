package com.l0gic0l.materialradar.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.l0gic0l.materialradar.data.Place
import kotlinx.coroutines.launch

/*
 * Each permission is asked for at the moment it is needed and not before. Android asks only twice; after that the
 * message leads to the phone's settings.
 */

private suspend fun refused(context: Context, messages: SnackbarHostState, text: String) {
    if (messages.tell(text, "Settings")) {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Runs what it is given once any of [permissions] is there, after asking for them if need be; [no] is said if they are refused. */
@Composable
private fun rememberAsk(permissions: List<String>, messages: SnackbarHostState, no: String, granted: () -> Boolean): (() -> Unit) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var next by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        val then = next
        next = null
        if (answers.values.any { it }) then?.invoke() else scope.launch { refused(context, messages, no) }
    }
    return { then -> if (granted()) then() else { next = then; launcher.launch(permissions.toTypedArray()) } }
}

/** Finds the phone, and then does what it is given with the place. */
@Composable
internal fun rememberLocate(app: AppModel, messages: SnackbarHostState): ((Place) -> Unit) -> Unit {
    val ask = rememberAsk(listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION), messages, "The app may not see your location") { app.mayLocate }
    return { then -> ask { app.locate(then) } }
}

/** Switches something on that sends notifications. */
@Composable
internal fun rememberNotify(messages: SnackbarHostState): (() -> Unit) -> Unit {
    val context = LocalContext.current
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return { it() }
    return rememberAsk(listOf(Manifest.permission.POST_NOTIFICATIONS), messages, "The app may not send notifications") {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
}

/** Lets the app look up the phone's place while it is closed. Android wants the ordinary permission first, and this one by itself. */
@Composable
internal fun rememberFollow(app: AppModel, messages: SnackbarHostState): (() -> Unit) -> Unit {
    val no = "The app may see your location only while it is open"
    val first = rememberAsk(listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION), messages, no) { app.mayLocate }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return first
    val second = rememberAsk(listOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), messages, no) { app.mayFollow }
    return { then -> first { second(then) } }
}
