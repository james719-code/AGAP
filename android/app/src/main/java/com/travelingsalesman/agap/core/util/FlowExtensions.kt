package com.travelingsalesman.agap.core.util

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

/**
 * Collects [upstream] only while a screen is collecting this UI state. Screens use
 * collectAsStateWithLifecycle, so work such as GPS stops when the app is in the background.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun <T> MutableStateFlow<*>.whileObserved(upstream: Flow<T>): Flow<T> =
    subscriptionCount
        .map { it > 0 }
        .distinctUntilChanged()
        .flatMapLatest { observed -> if (observed) upstream else emptyFlow() }
