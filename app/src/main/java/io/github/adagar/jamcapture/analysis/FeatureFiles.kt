package io.github.adagar.jamcapture.analysis

import java.io.File

/**
 * A session's features live next to its audio, named after it: `session-<startedAt>.features`, or
 * `import-<startedAt>.features` in the imported folder.
 */
fun featuresFileFor(audioPath: String): File {
    val audio = File(audioPath)
    return File(audio.parentFile, "${audio.nameWithoutExtension}.features")
}
