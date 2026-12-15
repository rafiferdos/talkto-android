package app.talkto.ui

import androidx.compose.runtime.staticCompositionLocalOf
import app.talkto.model.FileStore

/** Provided once by MainActivity; cards and the editor resolve relative picture paths through it. */
val LocalFileStore = staticCompositionLocalOf<FileStore> { error("LocalFileStore not provided") }
