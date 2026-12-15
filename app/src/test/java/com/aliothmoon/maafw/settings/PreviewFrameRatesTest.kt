package com.aliothmoon.maafw.settings

import com.aliothmoon.maafw.constant.PreviewFrameRates
import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewFrameRatesTest {
    @Test
    fun missingOrInvalidSavedValuesKeepTheExistingThirtyFpsDefault() {
        for (value in listOf(null, "", "invalid", "0", "-1", "75", "2147483648")) {
            assertEquals(30, PreviewFrameRates.parse(value))
        }
    }

    @Test
    fun allSelectableRatesSurvivePersistenceParsing() {
        for (value in listOf(30, 60, 90, 120)) {
            assertEquals(value, PreviewFrameRates.parse(value.toString()))
        }
    }

    @Test
    fun powerSavingCapsAnyPreferenceAndRestoresTheExactSupportedValue() {
        for (requested in -250..250) {
            val saved = PreviewFrameRates.parse(requested.toString())
            assertEquals(20, PreviewFrameRates.target(saved, true))
            assertEquals(saved, PreviewFrameRates.target(saved, false))
            assertEquals(saved, PreviewFrameRates.normalize(saved))
            assertEquals(saved, PreviewFrameRates.parse(saved.toString()))
        }
    }
}
