package com.heybuddy.phone.feature.linkLost

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.heybuddy.base.ui.theme.HeyColors
import com.heybuddy.phone.platform.DeviceInfo
import com.heybuddy.phone.ui.comp.PrimaryButton
import com.heybuddy.phone.ui.main.Screen
import com.heybuddy.phone.ui.main.navigateClearing
import org.koin.compose.koinInject

@Composable
fun LinkLostScreen(
    navController: NavController,
    viewModel: LinkLostViewModel
) {
    val deviceInfo = koinInject<DeviceInfo>()

    LaunchedEffect(Unit) {
        viewModel.start()
    }

    LaunchedEffect(viewModel.cleared) {
        if (viewModel.cleared) navController.navigateClearing(Screen.unlinkedStart(deviceInfo.platform))
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = HeyColors.Background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Spacer(modifier = Modifier.weight(1f))

            // What happened
            Icon(
                modifier = Modifier.size(40.dp),
                imageVector = Icons.Filled.LinkOff,
                contentDescription = null,
                tint = HeyColors.Red
            )
            Text(
                text = "This phone was removed from ${viewModel.macName}",
                style = MaterialTheme.typography.headlineSmall,
                color = HeyColors.Text
            )
            Text(
                text = "The Mac no longer accepts this phone's key. Open Hey Buddy on the Mac and link again with its code.",
                style = MaterialTheme.typography.bodyLarge,
                color = HeyColors.TextMid
            )

            Spacer(modifier = Modifier.weight(1f))

            // Fix
            PrimaryButton(
                text = "Link again",
                onClick = viewModel::linkAgain
            )
        }
    }
}
