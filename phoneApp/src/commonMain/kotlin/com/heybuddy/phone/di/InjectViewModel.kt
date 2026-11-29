package com.heybuddy.phone.di

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import org.koin.compose.getKoin

// Koin 4.0.2's koinViewModel() was built against an older lifecycle and hits IrLinkageError on iOS.
@Composable
inline fun <reified T : ViewModel> injectViewModel(): T {
    val koin = getKoin()
    return viewModel { koin.get<T>() }
}
