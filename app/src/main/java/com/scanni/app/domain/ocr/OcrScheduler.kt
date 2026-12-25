package com.scanni.app.domain.ocr

import com.scanni.app.domain.model.OcrScript

/** Schedules background text recognition for a saved document. */
interface OcrScheduler {
    /** @param script overrides the language chosen in settings, for this pass only */
    fun scheduleDocument(documentId: String, script: OcrScript? = null)

    /** Cancels any pending or running recognition for [documentId] (e.g. on delete). */
    fun cancelDocument(documentId: String)
}
