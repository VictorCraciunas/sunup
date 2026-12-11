package dev.victorc.sunup.feature.friends.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController

@Composable
actual fun rememberShareText(): (String) -> Unit = remember {
    { text ->
        topController()?.let { top ->
            val sheet = UIActivityViewController(activityItems = listOf(text), applicationActivities = null)
            // iPad shows the sheet as a popover, which needs somewhere to point.
            sheet.popoverPresentationController?.sourceView = top.view
            top.presentViewController(sheet, animated = true, completion = null)
        }
    }
}

/** The controller on top: the app's root, or whatever it is showing over itself. */
@Suppress("DEPRECATION")
private fun topController(): UIViewController? {
    var top = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return null
    while (true) top = top.presentedViewController ?: return top
}
