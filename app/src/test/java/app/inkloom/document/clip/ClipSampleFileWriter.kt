package app.inkloom.document.clip

import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Writes [ClipSamplePage] to a file for checking in real Clip Studio Paint. Skipped unless the
 * `clip.sample.out` system property names a target directory; the build forwards it from the
 * `clipSampleOut` Gradle property:
 *
 * ./gradlew --offline :app:testDebugUnitTest --rerun --tests 'app.inkloom.document.clip.ClipSampleFileWriter' -PclipSampleOut=/path/to/dir
 *
 * Writes `inkloom_sample.clip` (paper shown), `inkloom_sample_nopaper.clip` (paper hidden) and
 * `inkloom_adjust.clip` (the sample plus one correction layer of every kind) and `inkloom_text.clip`
 * (the sample plus [ClipSamplePage.texts]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ClipSampleFileWriter {
    @Test fun writeSampleFiles() {
        val target = System.getProperty("clip.sample.out")?.takeIf { it.isNotBlank() }
        assumeTrue("Set -PclipSampleOut=<directory> to write sample .clip files", target != null)
        val directory = File(requireNotNull(target)).apply { mkdirs() }
        val scratch = File(System.getProperty("java.io.tmpdir"))
        val shown = File(directory, "inkloom_sample.clip")
        val hidden = File(directory, "inkloom_sample_nopaper.clip")
        ClipSamplePage.write(ClipSamplePage.template, scratch, shown)
        ClipSamplePage.write(ClipSamplePage.template, scratch, hidden, includeBackground = false)
        ClipSamplePage.writeAdjusted(ClipSamplePage.template, scratch, File(directory, "inkloom_adjust.clip"))
        ClipSamplePage.writeText(ClipSamplePage.template, scratch, File(directory, "inkloom_text.clip"))
        println("Wrote ${shown.absolutePath} and ${hidden.absolutePath}")
    }
}
