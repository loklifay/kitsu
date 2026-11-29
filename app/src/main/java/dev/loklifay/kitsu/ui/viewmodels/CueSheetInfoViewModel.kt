package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.scanner.cue.CueEncoding
import dev.loklifay.kitsu.data.scanner.cue.readCueSheetEncoding
import dev.loklifay.kitsu.di.IoDispatcher
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/** What "File info" shows about a cue track's sheet beyond the row: how the `.cue` file is encoded. */
@HiltViewModel
class CueSheetInfoViewModel @Inject constructor(@param:IoDispatcher private val ioDispatcher: CoroutineDispatcher) :
    ViewModel() {

    /** Null while reading and for a sheet that cannot be read. */
    fun encodingOf(sheetPath: String): Flow<CueEncoding?> =
        flow { emit(readCueSheetEncoding(File(sheetPath))) }.flowOn(ioDispatcher)
}
