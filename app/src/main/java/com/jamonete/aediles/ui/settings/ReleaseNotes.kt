package com.jamonete.aediles.ui.settings

import androidx.annotation.StringRes
import com.jamonete.aediles.R
import java.time.LocalDate

/** Una versión publicada y sus novedades (texto traducible en `build-aux/strings.py`). */
data class Release(val version: String, val date: LocalDate, @StringRes val notes: Int)

/**
 * Historial completo de versiones, la más reciente primero. Al publicar una versión se añade
 * aquí su entrada con un texto `release_notes_X_Y_Z` nuevo (ver Android/README.md).
 */
val RELEASES = listOf(
    Release("0.19.3", LocalDate.of(2027, 1, 2), R.string.release_notes_0_19_3),
    Release("0.19.2", LocalDate.of(2027, 1, 2), R.string.release_notes_0_19_2),
    Release("0.19.1", LocalDate.of(2027, 1, 1), R.string.release_notes_0_19_1),
    Release("0.19.0", LocalDate.of(2026, 12, 31), R.string.release_notes_0_19_0),
    Release("0.18.1", LocalDate.of(2026, 12, 27), R.string.release_notes_0_18_1),
    Release("0.18.0", LocalDate.of(2026, 12, 27), R.string.release_notes_0_18_0),
    Release("0.17.2", LocalDate.of(2026, 12, 27), R.string.release_notes_0_17_2),
    Release("0.17.1", LocalDate.of(2026, 12, 26), R.string.release_notes_0_17_1),
    Release("0.17.0", LocalDate.of(2026, 12, 25), R.string.release_notes_0_17_0),
    Release("0.16.1", LocalDate.of(2026, 12, 25), R.string.release_notes_0_16_1),
    Release("0.16.0", LocalDate.of(2026, 12, 25), R.string.release_notes_0_16_0),
    Release("0.15.1", LocalDate.of(2026, 12, 24), R.string.release_notes_0_15_1),
    Release("0.15.0", LocalDate.of(2026, 12, 24), R.string.release_notes_0_15_0),
    Release("0.14.0", LocalDate.of(2026, 12, 22), R.string.release_notes_0_14_0),
    Release("0.13.0", LocalDate.of(2026, 12, 22), R.string.release_notes_0_13_0),
    Release("0.12.0", LocalDate.of(2026, 12, 20), R.string.release_notes_0_12_0),
    Release("0.11.0", LocalDate.of(2026, 12, 19), R.string.release_notes_0_11_0),
    Release("0.10.1", LocalDate.of(2026, 12, 18), R.string.release_notes_0_10_1),
    Release("0.10.0", LocalDate.of(2026, 12, 18), R.string.release_notes_0_10_0),
    Release("0.9.0", LocalDate.of(2026, 12, 18), R.string.release_notes_0_9_0),
    Release("0.8.0", LocalDate.of(2026, 12, 18), R.string.release_notes_0_8_0),
    Release("0.7.0", LocalDate.of(2026, 12, 17), R.string.release_notes_0_7_0),
    Release("0.6.1", LocalDate.of(2026, 12, 17), R.string.release_notes_0_6_1),
    Release("0.6.0", LocalDate.of(2026, 12, 17), R.string.release_notes_0_6_0),
    Release("0.5.0", LocalDate.of(2026, 12, 17), R.string.release_notes_0_5_0),
    Release("0.4.0", LocalDate.of(2026, 12, 16), R.string.release_notes_0_4_0),
    Release("0.3.0", LocalDate.of(2026, 12, 16), R.string.release_notes_0_3_0),
    Release("0.2.0", LocalDate.of(2026, 12, 16), R.string.release_notes_0_2_0),
    Release("0.1.0", LocalDate.of(2026, 12, 5), R.string.release_notes_0_1_0),
)
