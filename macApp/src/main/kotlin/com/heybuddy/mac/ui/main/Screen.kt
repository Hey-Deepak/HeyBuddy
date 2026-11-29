package com.heybuddy.mac.ui.main

sealed class Screen(val route: String) {
    data object Setup : Screen("setup")
    data object Pair : Screen("pair")
}
