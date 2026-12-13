package com.fuwanime.desktop

import java.awt.FileDialog
import java.awt.Frame
import java.io.File

/** The system's own open/save window; null when the user cancels. */
fun chooseFile(save: Boolean, suggestedName: String = ""): File? {
    val dialog = FileDialog(null as Frame?, "FuwaStream", if (save) FileDialog.SAVE else FileDialog.LOAD)
    if (suggestedName.isNotEmpty()) dialog.file = suggestedName
    dialog.isVisible = true
    val name = dialog.file ?: return null
    return File(dialog.directory, name)
}
