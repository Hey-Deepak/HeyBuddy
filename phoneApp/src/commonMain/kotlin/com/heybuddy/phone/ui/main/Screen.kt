package com.heybuddy.phone.ui.main

import androidx.navigation.NavController
import com.heybuddy.shared.api.DevicePlatform
import io.ktor.http.encodeURLParameter
import io.ktor.http.encodeURLPathPart

sealed class Screen(val route: String) {
    data object TailscaleCheck : Screen("tailscaleCheck")
    data object Link : Screen("link")
    data object Connecting : Screen("connecting")
    data object Terminals : Screen("terminals")
    data object LinkLost : Screen("linkLost")

    data object Terminal : Screen("terminal/{$ARG_ID}?$ARG_FOLDER={$ARG_FOLDER}") {
        fun route(id: String, folder: String): String {
            return "terminal/${id.encodeURLPathPart()}?$ARG_FOLDER=${folder.encodeURLParameter()}"
        }
    }

    companion object {
        const val ARG_ID = "id"
        const val ARG_FOLDER = "folder"

        /** Session replay records only these: every other screen shows a Mac or folder name. */
        val REPLAY_ROUTES = setOf(TailscaleCheck.route, Link.route)

        /** Android checks Tailscale first; iOS can't see other apps, so it goes straight to linking. */
        fun unlinkedStart(platform: DevicePlatform): Screen {
            return if (platform == DevicePlatform.Android) TailscaleCheck else Link
        }
    }
}

/** Opens [screen] as the only screen, so Back leaves the app instead of returning to a finished step. */
fun NavController.navigateClearing(screen: Screen) {
    navigate(screen.route) {
        popUpTo(graph.id) {
            inclusive = true
        }
    }
}
