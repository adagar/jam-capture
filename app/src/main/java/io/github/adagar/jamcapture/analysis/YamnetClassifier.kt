package io.github.adagar.jamcapture.analysis

import android.content.Context
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.Closeable
import java.io.FileInputStream
import java.io.IOException
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/**
 * Runs the bundled YAMNet model on 0.975 s windows of 16 kHz mono audio.
 * Not thread-safe: use one instance from one coroutine at a time.
 */
class YamnetClassifier(context: Context) : Closeable {

    companion object {
        private const val MODEL_ASSET = "yamnet.tflite"

        private fun loadModel(context: Context): MappedByteBuffer =
            context.assets.openFd(MODEL_ASSET).use { fd ->
                FileInputStream(fd.fileDescriptor).use { stream ->
                    // The mapping stays valid after the stream and descriptor are closed.
                    stream.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
                }
            }
    }

    private val interpreter: Interpreter

    /** Output buffer for a [1, NUM_CLASSES] tensor, reused by every [classify] call. */
    private val output = Array(1) { FloatArray(YamnetClasses.NUM_CLASSES) }

    init {
        val model = try {
            loadModel(context)
        } catch (e: Exception) {
            throw IOException("Couldn't load $MODEL_ASSET: ${e.message}", e)
        }
        val options = Interpreter.Options()
        options.setNumThreads(2)
        val created = Interpreter(model, options)
        try {
            checkTensors(created)
        } catch (e: Exception) {
            created.close()
            throw e
        }
        interpreter = created
    }

    private fun checkTensors(interpreter: Interpreter) {
        val input = interpreter.getInputTensor(0)
        val inputShape = input.shape()
        if (input.dataType() != DataType.FLOAT32 ||
            !inputShape.contentEquals(intArrayOf(AnalysisConstants.MODEL_WINDOW_SAMPLES))
        ) {
            throw IOException(
                "Unexpected YAMNet input: ${input.dataType()} ${inputShape.contentToString()}, " +
                    "expected FLOAT32 [${AnalysisConstants.MODEL_WINDOW_SAMPLES}]",
            )
        }
        val out = interpreter.getOutputTensor(0)
        val outputShape = out.shape()
        if (out.dataType() != DataType.FLOAT32 ||
            !outputShape.contentEquals(intArrayOf(1, YamnetClasses.NUM_CLASSES))
        ) {
            throw IOException(
                "Unexpected YAMNet output: ${out.dataType()} ${outputShape.contentToString()}, " +
                    "expected FLOAT32 [1, ${YamnetClasses.NUM_CLASSES}]",
            )
        }
    }

    /**
     * Classifies one window of [AnalysisConstants.MODEL_WINDOW_SAMPLES] samples in -1..1.
     *
     * Returns [YamnetClasses.NUM_CLASSES] independent 0..1 scores. The returned array is
     * reused and overwritten by the next call; copy it if you need to keep it.
     */
    fun classify(window: FloatArray): FloatArray {
        require(window.size == AnalysisConstants.MODEL_WINDOW_SAMPLES) {
            "Expected ${AnalysisConstants.MODEL_WINDOW_SAMPLES} samples, got ${window.size}"
        }
        interpreter.run(window, output)
        return output[0]
    }

    override fun close() {
        interpreter.close()
    }
}
