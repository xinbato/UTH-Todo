package com.example.uthtodo.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import com.example.uthtodo.R

/**
 * Idiomatic extensions to resolve localized display strings for Task attributes.
 */
@Composable
@ReadOnlyComposable
fun String.asLocalizedCategory(): String = when (this) {
    "Học tập" -> stringResource(R.string.task_list_filter_study)
    "Cuộc sống" -> stringResource(R.string.task_list_filter_life)
    else -> this
}

@Composable
@ReadOnlyComposable
fun String.asLocalizedTime(): String = when (this) {
    "Hôm nay" -> stringResource(R.string.time_today)
    "Đã xong" -> stringResource(R.string.time_done)
    else -> this
}

@Composable
@ReadOnlyComposable
fun String.asLocalizedPriority(): String = when (this) {
    "Cao" -> stringResource(R.string.priority_high)
    "Vừa" -> stringResource(R.string.priority_medium)
    "Thấp" -> stringResource(R.string.priority_low)
    else -> this
}
