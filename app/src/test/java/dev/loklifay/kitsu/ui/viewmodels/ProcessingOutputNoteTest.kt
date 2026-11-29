package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.model.OutputPolicy
import dev.loklifay.kitsu.domain.model.ProcessingOutput
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The settings card names one output; the note appears only when the playing output processes into another. */
class ProcessingOutputNoteTest {

    private fun output(policy: OutputPolicy) = ActiveOutput(policy = policy)

    @Test
    fun `an output that follows the settings needs no note`() {
        assertNull(output(OutputPolicy()).processingOutputNote(ProcessingOutput.FLOAT))
    }

    @Test
    fun `an output that asks for the same as the settings needs no note`() {
        val policy = OutputPolicy(processingOutput = ProcessingOutput.FLOAT)

        assertNull(output(policy).processingOutputNote(ProcessingOutput.FLOAT))
    }

    @Test
    fun `an output with its own processing output names it`() {
        val policy = OutputPolicy(processingOutput = ProcessingOutput.DITHERED_16)

        assertEquals(ProcessingOutput.DITHERED_16, output(policy).processingOutputNote(ProcessingOutput.FLOAT))
    }

    /** Pure processes nothing, so what the processing would output is beside the point. */
    @Test
    fun `the pure mode says nothing about the processing output`() {
        val policy = OutputPolicy(mode = OutputMode.PURE, processingOutput = ProcessingOutput.DITHERED_16)

        assertNull(output(policy).processingOutputNote(ProcessingOutput.FLOAT))
    }
}
