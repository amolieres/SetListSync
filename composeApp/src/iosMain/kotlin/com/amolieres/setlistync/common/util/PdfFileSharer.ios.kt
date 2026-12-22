@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.amolieres.setlistync.common.util

import com.amolieres.setlistync.core.export.PdfFileSharer
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.writeToFile
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UIKit.popoverPresentationController

/** Writes the PDF to the temp directory and presents the system share sheet. */
class IosPdfFileSharer : PdfFileSharer {

    override suspend fun share(fileName: String, bytes: ByteArray) {
        withContext(Dispatchers.Main) {
            val path = NSTemporaryDirectory() + fileName
            val data = bytes.usePinned {
                NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong())
            }
            if (!data.writeToFile(path, atomically = true)) return@withContext

            val controller = UIActivityViewController(
                activityItems = listOf(NSURL.fileURLWithPath(path)),
                applicationActivities = null
            )
            val presenter = topViewController() ?: return@withContext
            // iPad requires an anchor for the popover.
            controller.popoverPresentationController?.apply {
                sourceView = presenter.view
                sourceRect = CGRectMake(
                    presenter.view.bounds.useContents { size.width / 2 },
                    presenter.view.bounds.useContents { size.height / 2 },
                    0.0, 0.0
                )
            }
            presenter.presentViewController(controller, animated = true, completion = null)
        }
    }

    private fun topViewController(): UIViewController? {
        val window = UIApplication.sharedApplication.connectedScenes
            .filterIsInstance<UIWindowScene>()
            .flatMap { it.windows.filterIsInstance<UIWindow>() }
            .firstOrNull { it.isKeyWindow() }
        var top = window?.rootViewController
        while (top?.presentedViewController != null) top = top.presentedViewController
        return top
    }
}
