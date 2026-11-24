package dev.victorc.sunup.feature.friends.presentation

import androidx.compose.runtime.Composable

/** Opens the phone's share sheet with a text (Android: the share chooser; iPhone: the share sheet). */
@Composable
expect fun rememberShareText(): (String) -> Unit
