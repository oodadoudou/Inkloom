package app.inkloom.document

import app.inkloom.document.VectorBrushFixtures.line
import app.inkloom.document.VectorBrushFixtures.pencil
import app.inkloom.document.VectorBrushFixtures.spray
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Test

class VectorBrushBackupTest {
    @Test fun vectorLinesKeepTheirBrushThroughALibraryBackup() {
        val source = Files.createTempDirectory("vector-brush-backup-source").toFile()
        val target = Files.createTempDirectory("vector-brush-backup-target").toFile()
        try {
            val content = VectorLayerContent(listOf(
                line(.3f, VectorStrokeBrush.of(pencil(), seed = 17L)),
                line(.5f, VectorStrokeBrush.of(spray(), seed = 18L, subColorArgb = 0xFF336699.toInt())),
                line(.7f),
            ))
            val page = InkPage(layers = listOf(InkLayer(id = "vector", name = "Vector", vector = content)))
            val document = InkDocument(id = "inked", title = "Inked", pages = listOf(page))
            val bytes = ByteArrayOutputStream().also { LibraryBackupService(source).export(listOf(document), emptyList(), emptyList(), it) }.toByteArray()
            val restored = LibraryBackupService(target).restore(ByteArrayInputStream(bytes)).documents.single()
            val lines = restored.pages.single().layers.first { it.vector != null }.vector!!.strokes
            assertEquals(content.strokes.map { it.brush }, lines.map { it.brush })
            assertEquals(pencil(), lines[0].brush?.preset)
            assertEquals(spray(), lines[1].brush?.preset)
        } finally { source.deleteRecursively(); target.deleteRecursively() }
    }
}
