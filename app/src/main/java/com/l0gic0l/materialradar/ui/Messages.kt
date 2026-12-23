package com.l0gic0l.materialradar.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult

/** Shows [text] for a while, in place of the message that may be there, and says whether its [action] was touched. */
internal suspend fun SnackbarHostState.tell(text: String, action: String? = null): Boolean {
    currentSnackbarData?.dismiss()
    return showSnackbar(text, action, duration = if (action == null) SnackbarDuration.Short else SnackbarDuration.Long) == SnackbarResult.ActionPerformed
}
