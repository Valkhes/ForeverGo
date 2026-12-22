package app.gamenative.wow.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** A saved change the game only reads when it starts. Shown as a pill in Settings. */
// ponytail: memory only, so the pill is gone after an app restart; the setting itself is saved.
internal object NextPlay { var pending by mutableStateOf(false) }
