package com.l0gic0l.materialradar.wear.ui

import android.Manifest
import android.app.Activity
import android.app.RemoteInput
import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.wear.input.RemoteInputIntentHelper
import com.l0gic0l.materialradar.ui.AppModel

/** Finds the watch, after asking whether it may. */
@Composable
internal fun rememberLocate(app: AppModel): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        if (answers.values.any { it }) app.locate() else app.say("The app may not see your location. The watch's settings can change that.")
    }
    return { if (app.mayLocate) app.locate() else launcher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)) }
}

private const val NAME = "name"

/** Asks for the name of a place, on the watch's own page for typing and speaking, and does [then] with it. */
@Composable
internal fun rememberFind(then: (String) -> Unit): () -> Unit {
    val done by rememberUpdatedState(then)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val name = r.data?.takeIf { r.resultCode == Activity.RESULT_OK }?.let(RemoteInput::getResultsFromIntent)?.getCharSequence(NAME)?.toString()?.trim()
        if (!name.isNullOrEmpty()) done(name)
    }
    return {
        val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
        RemoteInputIntentHelper.putRemoteInputsExtra(intent, listOf(RemoteInput.Builder(NAME).setLabel("City or ZIP code").build()))
        try { launcher.launch(intent) } catch (e: ActivityNotFoundException) { /* A watch without a way to write has no page for it either. */ }
    }
}
