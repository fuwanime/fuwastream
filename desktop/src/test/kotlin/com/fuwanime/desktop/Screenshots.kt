package com.fuwanime.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import java.io.File
import org.jetbrains.skia.EncodedImageFormat

/**
 * Renders [content] off screen and saves `<name>-<w>x<h>.png` for review (CI uploads the folder).
 * A few frames are drawn first so fonts and strings, which load asynchronously, are in the picture.
 */
fun screenshot(name: String, width: Int, height: Int, content: @Composable () -> Unit): File {
    val scene = ImageComposeScene(width, height, Density(1f)) { content() }
    try {
        repeat(5) { scene.render(it * 100_000_000L); Thread.sleep(150) }
        val image = scene.render(600_000_000L)
        val dir = File(System.getProperty("fuwa.screenshots") ?: "build/screenshots").apply { mkdirs() }
        return File(dir, "$name-${width}x$height.png").apply { writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    } finally {
        scene.close()
    }
}
