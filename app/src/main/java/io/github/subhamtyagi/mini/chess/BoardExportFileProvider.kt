package io.github.subhamtyagi.mini.chess

import androidx.core.content.FileProvider

/**
 * Dedicated [FileProvider] subclass for sharing exported chessboard images without colliding
 * with `:positionOCR`'s `FileProvider` manifest entry.
 */
class BoardExportFileProvider : FileProvider(R.xml.export_file_paths)
